package com.interbus.ondaplayer

import org.json.JSONObject
import java.util.Locale

internal data class DeviceInfoRow(val label: String, val value: String)

/** Immutable snapshot of the existing native deviceInfo payload. No I/O or player state. */
internal data class DeviceInfoState(val rows: List<DeviceInfoRow>) {
    fun report(): String = "Onda — informações do aparelho\n" + rows.joinToString("\n") { "${it.label}: ${it.value}" }

    companion object {
        @JvmStatic
        fun fromJson(json: String?, trackCount: Int): DeviceInfoState {
            val info = try { JSONObject(json ?: "{}") } catch (_: org.json.JSONException) { JSONObject() }
            fun text(key: String) = if (info.isNull(key)) "" else info.optString(key, "").trim()
            val maker = text("manufacturer")
            val model = text("model")
            val device = if (model.lowercase(Locale.ROOT).startsWith(maker.lowercase(Locale.ROOT))) model
                else listOf(maker.take(1).uppercase(Locale.ROOT) + maker.drop(1), model).filter { it.isNotEmpty() }.joinToString(" ")
            val release = text("release")
            val sdk = info.optInt("sdk", 0)
            val name = text("versionName")
            val code = info.optLong("versionCode", 0)
            val missing = "Indisponível"
            return DeviceInfoState(listOf(
                DeviceInfoRow("Aparelho", device.ifEmpty { missing }),
                DeviceInfoRow("Android", if (release.isEmpty()) missing else release + if (sdk > 0) " · API $sdk" else ""),
                DeviceInfoRow("Versão do Onda", if (name.isEmpty()) missing else name + if (code > 0) " ($code)" else ""),
                DeviceInfoRow("Músicas na biblioteca", trackCount.coerceAtLeast(0).toString()),
                DeviceInfoRow("Saída de áudio", text("output").ifEmpty { missing })
            ))
        }
    }
}
