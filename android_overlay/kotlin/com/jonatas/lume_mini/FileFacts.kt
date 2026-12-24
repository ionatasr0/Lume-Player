package com.jonatas.lume_mini

import android.content.Context
import android.content.Intent
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Build
import com.interbus.ondaplayer.data.LabsConfig
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.data.PlaybackConfig
import com.interbus.ondaplayer.data.Track
import com.interbus.ondaplayer.data.UserStore
import com.interbus.ondaplayer.engine.WmaNative
import com.interbus.ondaplayer.playback.OutputRoute
import com.interbus.ondaplayer.playback.ReplayGain
import java.io.File
import java.nio.ByteBuffer

/** O que só o arquivo responde, para "Informações da música" e "Caminho do som". As contas são as do Lume. */
object FileFacts {
    private class Sound(val rate: Int, val bits: Int, val channels: Int)

    /** Ler fora da thread principal. */
    fun details(context: Context, track: Track): Map<String, Any> {
        val bytes = runCatching { context.contentResolver.openFileDescriptor(track.uri, "r")?.use { it.statSize } }.getOrNull()?.takeIf { it > 0 } ?: track.sizeBytes
        val sound = read(context, track, bytes)
        return mapOf(
            "bytes" to bytes, "file" to File(track.dataPath).name, "path" to track.dataPath, "folder" to track.folderPath, "mime" to track.mimeType,
            "rate" to sound.rate, "bits" to sound.bits, "channels" to sound.channels,
            "kbps" to if (track.durationMs > 0) (bytes * 8 / track.durationMs).toInt() else 0,
            "plays" to (UserStore.data.value.playCounts[track.id] ?: 0),
        )
    }

    private fun read(context: Context, track: Track, bytes: Long): Sound {
        if (track.format == "FLAC") flac(context, track)?.let { return it }
        if (track.format == "APE" || track.format == "WMA") {
            WmaNative.meta(context.contentResolver, track.uri, bytes)?.let { return Sound(it.sampleRate, it.bitsPerSample, it.channels) }
        }
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, track.uri, null)
            (0 until extractor.trackCount).map(extractor::getTrackFormat)
                .firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
                ?.let { Sound(it.getInteger(MediaFormat.KEY_SAMPLE_RATE), 0, it.getInteger(MediaFormat.KEY_CHANNEL_COUNT)) }
        } catch (_: Exception) {
            null
        } finally {
            extractor.release()
        } ?: Sound(0, 0, 0)
    }

    /** STREAMINFO: taxa (20 bits), canais menos um (3), precisão menos um (5). */
    private fun flac(context: Context, track: Track): Sound? = runCatching {
        context.contentResolver.openInputStream(track.uri)?.use { input ->
            val start = ByteArray(10)
            if (!input.fill(start)) return@use null
            // Uma tag ID3 pode vir antes.
            val skip = if (String(start, 0, 3, Charsets.ISO_8859_1) == "ID3") (6..9).fold(0) { all, i -> (all shl 7) or (start[i].toInt() and 0x7F) } else -10
            val head = ByteArray(42)
            if (skip < 0) {
                start.copyInto(head)
                if (!input.fill(head, 10)) return@use null
            } else {
                var left = skip.toLong()
                while (left > 0) left -= input.skip(left).takeIf { it > 0 } ?: return@use null
                if (!input.fill(head)) return@use null
            }
            if (String(head, 0, 4, Charsets.ISO_8859_1) != "fLaC") return@use null
            val packed = ByteBuffer.wrap(head).getInt(18)
            Sound(packed ushr 12, ((packed ushr 4) and 31) + 1, ((packed ushr 9) and 7) + 1)
        }
    }.getOrNull()

    private fun java.io.InputStream.fill(into: ByteArray, from: Int = 0): Boolean {
        var n = from
        while (n < into.size) n += read(into, n, into.size - n).takeIf { it > 0 } ?: return false
        return true
    }

    /** Com [deep], também abre o arquivo: quantos canais ele tem e quanto a normalização de volume abaixa. */
    fun path(context: Context, track: Track, deep: Boolean): Map<String, Any?> {
        val play = OndaSettings.playback.value
        val gain = if (deep) ReplayGain.factor(context, track.uri, play.normalize) else 1f
        return mapOf(
            "adjustments" to adjustments(OndaSettings.labs.value, play, gain, OutputRoute.bitPerfectActive.value),
            "bitPerfectWanted" to play.bitPerfect, "sdk" to Build.VERSION.SDK_INT,
            "channels" to if (deep) read(context, track, track.sizeBytes).channels else null,
        )
    }

    /** O que muda o som agora, na ordem do Lume. Com bit perfect, nada vale. */
    private fun adjustments(c: LabsConfig, play: PlaybackConfig, gain: Float, bitPerfect: Boolean): List<String> = buildList {
        if (bitPerfect) return@buildList
        if (c.proEq) add(if (c.hpMine.isNotBlank()) "Perfil do fone (32 bandas)" else "Equalizador de 32 bandas")
        else if (c.eqEnabled && c.gains.any { it != 0f }) add("Equalizador (${c.preset})")
        if (c.eqEnabled && c.bass > 0) add("Graves reforçados")
        if (c.toneBass != 0 || c.toneTreble != 0) add("Tom")
        // Nightcore manda na velocidade; senão vale o slowed.
        if (c.funMode == 1) add("Nightcore, 1,25×")
        else if (c.slowed && c.slowSpeed < 100) add("Slowed, ${"%.2f".format(c.slowSpeed.coerceAtLeast(50) / 100f).replace('.', ',')}×")
        when (c.funMode) { 2 -> add("Festa ao lado"); 3 -> add("Imersivo") }
        if (c.reverb > 0) add("Reverb")
        if (c.echo > 0) add("Eco")
        if (c.surround) add("Surround 8D")
        if (c.chorus > 0) add("Chorus")
        if (c.exciter > 0) add("Brilho")
        if (c.deEsser > 0) add("Menos \"S\"")
        when (c.vintage) { 1 -> add("Vinil"); 2 -> add("Fita cassete"); 3 -> add("Rádio AM") }
        if (c.crossfeed > 0) add("Crossfeed")
        if (c.width != 100) add(if (c.width == 0) "Mono" else "Largura do som")
        if (c.karaoke) add("Karaokê")
        if (c.night > 0) add("Volume noturno")
        if (gain < 0.999f) add("Normalização de volume")
        if (play.fadeIn) add("Fade de entrada")
        if (c.fadeOut) add("Fade de saída")
        if (c.skipSilence) add("Pular silêncios")
    }

    fun share(track: Track): Intent = Intent.createChooser(
        Intent(Intent.ACTION_SEND).setType(track.mimeType.ifEmpty { "audio/*" }).putExtra(Intent.EXTRA_STREAM, track.uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
        "Compartilhar música",
    )
}
