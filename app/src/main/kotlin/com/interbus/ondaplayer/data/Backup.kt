package com.interbus.ondaplayer.data

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

/**
 * Ajustes › Backup: configurações, favoritas, histórico e playlists num arquivo .json.
 * As letras salvas e os arquivos de letra escolhidos à mão ficam de fora (dependem do aparelho).
 */
object Backup {
    private const val FORMAT = "onda-backup"
    private const val VERSION = 1
    private val files = listOf(OndaSettings.PREFS, UserStore.PREFS, ListeningStats.PREFS)

    sealed interface Result {
        data class Ok(val entries: Int) : Result
        data class Failed(val reason: String) : Result
    }

    fun export(context: Context, uri: Uri): Result = runCatching {
        OndaSettings.flushLabs()
        UserStore.flush()
        ListeningStats.init(context)
        ListeningStats.flush()
        val root = JSONObject().put("format", FORMAT).put("version", VERSION).put("createdAt", System.currentTimeMillis())
        var count = 0
        val prefs = JSONObject()
        for (name in files) {
            val obj = JSONObject()
            context.getSharedPreferences(name, Context.MODE_PRIVATE).all.forEach { (key, value) ->
                val typed = when (value) {
                    is Boolean -> JSONObject().put("t", "b").put("v", value)
                    is Int -> JSONObject().put("t", "i").put("v", value)
                    is Long -> JSONObject().put("t", "l").put("v", value)
                    is Float -> JSONObject().put("t", "f").put("v", value.toDouble())
                    is String -> JSONObject().put("t", "s").put("v", value)
                    is Set<*> -> JSONObject().put("t", "set").put("v", JSONArray(value.map { it.toString() }))
                    else -> null
                }
                if (typed != null) {
                    obj.put(key, typed)
                    count++
                }
            }
            prefs.put(name, obj)
        }
        root.put("prefs", prefs)
        val out = context.contentResolver.openOutputStream(uri, "wt") ?: return Result.Failed("Não deu para criar o arquivo")
        out.use { it.write(root.toString(2).toByteArray(Charsets.UTF_8)) }
        Result.Ok(count)
    }.getOrElse { Result.Failed("Não deu para salvar o backup") }

    /** Substitui tudo pelo conteúdo do arquivo e recarrega o app. */
    fun import(context: Context, uri: Uri): Result {
        val root = runCatching {
            val text = context.contentResolver.openInputStream(uri)?.use { s ->
                val bytes = s.readBytes()
                if (bytes.size > 8 * 1024 * 1024) return Result.Failed("Arquivo grande demais para ser um backup do Lume")
                String(bytes, Charsets.UTF_8)
            } ?: return Result.Failed("Não deu para abrir o arquivo")
            JSONObject(text)
        }.getOrElse { return Result.Failed("Esse arquivo não é um backup do Lume") }
        if (root.optString("format") != FORMAT) return Result.Failed("Esse arquivo não é um backup do Lume")
        if (root.optInt("version") > VERSION) return Result.Failed("Backup de uma versão mais nova do Lume")
        val prefs = root.optJSONObject("prefs") ?: return Result.Failed("Backup vazio")
        OndaSettings.flushLabs()
        UserStore.flush()
        ListeningStats.init(context)
        ListeningStats.flush()
        var count = 0
        for (name in files) {
            val obj = prefs.optJSONObject(name) ?: continue
            val edit = context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear()
            obj.keys().forEach { key ->
                val typed = obj.optJSONObject(key) ?: return@forEach
                when (typed.optString("t")) {
                    "b" -> edit.putBoolean(key, typed.optBoolean("v"))
                    "i" -> edit.putInt(key, typed.optInt("v"))
                    "l" -> edit.putLong(key, typed.optLong("v"))
                    "f" -> edit.putFloat(key, typed.optDouble("v").toFloat())
                    "s" -> edit.putString(key, typed.optString("v"))
                    "set" -> {
                        val arr = typed.optJSONArray("v") ?: JSONArray()
                        edit.putStringSet(key, List(arr.length()) { arr.optString(it) }.toSet())
                    }
                    else -> return@forEach
                }
                count++
            }
            edit.commit()
        }
        OndaSettings.reload(context)
        UserStore.reload(context)
        ListeningStats.reload(context)
        LibraryRepository.refilter()
        return Result.Ok(count)
    }
}
