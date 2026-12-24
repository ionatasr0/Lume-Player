package com.interbus.ondaplayer.playback

import android.content.Context
import android.content.Intent
import com.interbus.ondaplayer.data.OndaSettings

/**
 * Um arquivo que outro app mandou abrir, tocando no lugar da fila. A fila de antes fica guardada
 * inteira e volta quando a janelinha fecha. Tudo na thread principal, como o [OndaPlayer] pede.
 */
object Guest {
    var active = false
        private set
    private var kept: OndaPlayer.Snapshot? = null
    private val added = ArrayList<OndaPlayer.Item>()

    /** O título do que estava tocando antes e volta depois; nulo se não havia nada tocando. */
    val waiting: String? get() = kept?.takeIf { it.playing }?.let { it.items.getOrNull(it.index)?.title }

    /** A faixa parada na fila guardada. */
    val waitingKey: String? get() = kept?.let { it.items.getOrNull(it.index)?.key }

    fun begin(context: Context, item: OndaPlayer.Item) {
        val app = context.applicationContext
        OndaPlayer.init(app)
        // Outro arquivo com a janelinha já aberta: a fila guardada continua a primeira.
        if (!active) {
            val now = OndaPlayer.snapshot()
            kept = now
            added.clear()
            OndaPlayer.pause()
            if (now.items.isNotEmpty()) ResumeStore.save(app, now.items.take(2000).map { it.id }, now.index, now.positionMs, now.shuffle)
            active = true
        }
        OndaPlayer.setShuffle(false)
        OndaPlayer.setRepeat(OndaPlayer.REPEAT_OFF)
        OndaPlayer.setItems(listOf(item), 0, 0L)
        OndaPlayer.play()
    }

    /** No fim da fila guardada; ela já vai para o disco, caso o app feche antes de a janelinha fechar. */
    fun addToQueue(context: Context, item: OndaPlayer.Item) {
        added += item
        ResumeStore.append(context.applicationContext, item.id)
    }

    /** Devolve a fila. [resume]: volta a tocar o que tocava. [then]: com a fila de antes já no lugar. */
    fun end(context: Context, resume: Boolean, then: (() -> Unit)? = null) {
        val before = kept
        if (!active || before == null) {
            then?.invoke()
            return
        }
        val app = context.applicationContext
        val more = added.toList()
        OndaPlayer.pause()
        active = false
        kept = null
        added.clear()
        OndaPlayer.restore(before)
        when {
            before.items.isNotEmpty() -> {
                OndaPlayer.insertItems(OndaPlayer.items.size, more, nextInOrder = false)
                if (resume && before.playing) OndaPlayer.play()
                then?.invoke()
            }
            // O app ainda não tinha a fila na memória: ela está no disco, já com o que foi somado aqui.
            OndaSettings.playback.value.resume && (Playback.ready || then != null) -> Playback.resumeFromDisk(app, play = false, then)
            else -> {
                if (!OndaSettings.playback.value.resume && more.isNotEmpty()) OndaPlayer.setItems(more, 0, 0L)
                then?.invoke()
            }
        }
        if (OndaPlayer.items.isEmpty()) app.stopService(Intent(app, PlaybackService::class.java))
    }
}
