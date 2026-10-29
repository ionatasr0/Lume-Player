package com.interbus.ondaplayer

import android.content.Context

internal object OndaRendererFactory {
    fun create(context: Context, loudness: OndaLoudness, lab: AudioLabBackend): OndaAudioController.LoudnessRenderers =
        OndaAudioController.LoudnessRenderers(context, loudness, lab)
}
