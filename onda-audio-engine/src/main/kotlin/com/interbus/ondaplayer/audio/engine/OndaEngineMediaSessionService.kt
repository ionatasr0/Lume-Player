package com.interbus.ondaplayer.audio.engine

import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/**
 * Optional entry point for the new UI. Register this class in the NEW app manifest
 * once the old PlaybackService has been retired; do not start both owners.
 */
class OndaEngineMediaSessionService : MediaSessionService() {
    private var engine: OndaAudioEngineRuntime? = null
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val owner = OndaAudioEngineRuntime.create(this)
        engine = owner
        session = MediaSession.Builder(this, owner.media3Player).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        session?.release()
        session = null
        engine?.release()
        engine = null
        super.onDestroy()
    }
}
