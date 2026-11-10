package com.interbus.ondaplayer.online

import com.interbus.ondaplayer.data.OndaAccount
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Lê as respostas das operações de conta. Nada aqui guarda ou devolve cookies. */
internal object AccountParser {
    private val json = Json { ignoreUnknownKeys = true }

    /** account_menu → nome, @ e foto da conta ativa. */
    fun account(text: String): OndaAccount? {
        val root = runCatching { json.parseToJsonElement(text) }.getOrNull() ?: return null
        val header = root.find("activeAccountHeaderRenderer") ?: return null
        val name = header.obj("accountName")?.displayText()?.trim().orEmpty()
        if (name.isEmpty()) return null
        val handle = (header.obj("channelHandle") ?: header.obj("email"))?.displayText()?.trim()?.ifBlank { null }
        val photo = (header.obj("accountPhoto")?.get("thumbnails") as? JsonArray)?.lastOrNull()
            ?.let { (it as? JsonObject)?.text("url") }
        return OndaAccount(name, handle, photo)
    }

    /** playlist/create → o id da playlist criada. */
    fun createdPlaylistId(text: String): String? {
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
        return root.text("playlistId")?.takeIf { it.isNotBlank() }
    }

    /** browse/edit_playlist → a edição foi aceita. */
    fun succeeded(text: String): Boolean {
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return false
        return root.text("status") == "STATUS_SUCCEEDED"
    }

    private fun JsonElement.find(key: String): JsonObject? = when (this) {
        is JsonObject -> (this[key] as? JsonObject) ?: values.firstNotNullOfOrNull { it.find(key) }
        is JsonArray -> firstNotNullOfOrNull { it.find(key) }
        else -> null
    }

    private fun JsonObject.obj(key: String) = this[key] as? JsonObject
    private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.displayText(): String = (this["runs"] as? JsonArray)
        ?.mapNotNull { (it as? JsonObject)?.text("text") }?.joinToString("") ?: text("simpleText").orEmpty()
}
