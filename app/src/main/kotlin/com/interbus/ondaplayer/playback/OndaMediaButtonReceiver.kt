package com.interbus.ondaplayer.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

/** Botões de mídia (fone, carro, widget) com o app fechado: acorda o serviço, que retoma a fila. */
class OndaMediaButtonReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MEDIA_BUTTON) return
        val key = intent.getParcelableExtra<android.view.KeyEvent>(Intent.EXTRA_KEY_EVENT) ?: return
        if (key.action != android.view.KeyEvent.ACTION_DOWN) return
        runCatching {
            ContextCompat.startForegroundService(
                context,
                Intent(context, PlaybackService::class.java)
                    .setAction(PlaybackService.ACTION_KEY)
                    .putExtra(PlaybackService.EXTRA_KEYCODE, key.keyCode),
            )
        }
    }
}
