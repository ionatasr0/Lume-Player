package com.interbus.ondaplayer.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Metadata
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.id3.InternalFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import com.interbus.ondaplayer.data.NormalizeMode
import kotlin.math.pow

/**
 * Normalização de volume pelas tags ReplayGain que já estão nos arquivos.
 * Lê FLAC/OGG (Vorbis comment), MP3 (ID3 TXXX), M4A (iTunes "----") e Opus (R128).
 * Só abaixa o volume: ganho positivo vira 0 dB, então nunca estoura.
 * Música sem tag toca como está.
 */
@OptIn(UnstableApi::class)
object ReplayGain {

    fun factor(tracks: Tracks, mode: NormalizeMode): Float {
        if (mode == NormalizeMode.Off) return 1f
        val db = gainDb(tracks, mode) ?: return 1f
        return 10f.pow(db.coerceAtMost(0f) / 20f).coerceIn(0.05f, 1f)
    }

    fun originalFactor(metadata: List<Metadata>, mode: NormalizeMode): Float {
        if (mode == NormalizeMode.Off) return 1f
        val tags = HashMap<String, String>()
        metadata.forEach { collect(it, tags) }
        val db = gainFromTags(tags, mode) ?: return 1f
        return 10f.pow(db.coerceAtMost(0f) / 20f).coerceIn(0.05f, 1f)
    }

    private fun gainDb(tracks: Tracks, mode: NormalizeMode): Float? {
        val tags = HashMap<String, String>()
        for (group in tracks.groups) {
            if (group.type != C.TRACK_TYPE_AUDIO) continue
            for (i in 0 until group.length) {
                group.getTrackFormat(i).metadata?.let { collect(it, tags) }
            }
        }
        return gainFromTags(tags, mode)
    }

    private fun gainFromTags(tags: Map<String, String>, mode: NormalizeMode): Float? {
        if (tags.isEmpty()) return null
        val album = mode == NormalizeMode.Album
        val primary = if (album) "REPLAYGAIN_ALBUM_GAIN" else "REPLAYGAIN_TRACK_GAIN"
        val fallback = if (album) "REPLAYGAIN_TRACK_GAIN" else "REPLAYGAIN_ALBUM_GAIN"
        parseDb(tags[primary])?.let { return it }
        // Opus: R128 em 1/256 dB, referência −23 LUFS (o ReplayGain usa −18: soma 5 dB).
        val r128 = if (album) "R128_ALBUM_GAIN" else "R128_TRACK_GAIN"
        tags[r128]?.trim()?.toIntOrNull()?.let { return it / 256f + 5f }
        return parseDb(tags[fallback])
    }

    private fun collect(md: Metadata, out: MutableMap<String, String>) {
        for (i in 0 until md.length()) {
            when (val e = md.get(i)) {
                is VorbisComment -> out.putIfAbsent(e.key.uppercase(), e.value)
                is TextInformationFrame -> if (e.id == "TXXX") {
                    val desc = e.description ?: continue
                    e.values.firstOrNull()?.let { out.putIfAbsent(desc.uppercase(), it) }
                }
                is InternalFrame -> out.putIfAbsent(e.description.uppercase(), e.text)
            }
        }
    }

    /** "-7.32 dB", "+1,5 dB", "-3.2" → dB. */
    private fun parseDb(raw: String?): Float? {
        val s = raw?.trim()?.replace(',', '.') ?: return null
        val number = Regex("^[+-]?\\d+(\\.\\d+)?").find(s)?.value ?: return null
        return number.toFloatOrNull()?.takeIf { it in -60f..60f }
    }
}
