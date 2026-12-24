package com.jonatas.lume.playback

import android.content.Context
import android.content.Intent
import com.jonatas.lume.data.LumeSettings

/**
 * Um arquivo que outro app mandou abrir, tocando no lugar da fila. A fila de antes fica guardada
 * inteira e volta quando a janelinha fecha. Tudo na thread principal, como o [LumePlayer] pede.
 */
object Guest {
    var active = false
        private set
    private var kept: LumePlayer.Snapshot? = null
    private val added = ArrayList<LumePlayer.Item>()

    /** O título do que estava tocando antes e volta depois; nulo se não havia nada tocando. */
    val waiting: String? get() = kept?.takeIf { it.playing }?.let { it.items.getOrNull(it.index)?.title }

    /** A faixa parada na fila guardada. */
    val waitingKey: String? get() = kept?.let { it.items.getOrNull(it.index)?.key }

    fun begin(context: Context, item: LumePlayer.Item) {
        val app = context.applicationContext
        LumePlayer.init(app)
        // Outro arquivo com a janelinha já aberta: a fila guardada continua a primeira.
        if (!active) {
            val now = LumePlayer.snapshot()
            kept = now
            added.clear()
            LumePlayer.pause()
            if (now.items.isNotEmpty()) ResumeStore.save(app, now.items.take(2000).map { it.id }, now.index, now.positionMs, now.shuffle)
            active = true
        }
        LumePlayer.setShuffle(false)
        LumePlayer.setRepeat(LumePlayer.REPEAT_OFF)
        LumePlayer.setItems(listOf(item), 0, 0L)
        LumePlayer.play()
    }

    /** No fim da fila guardada; ela já vai para o disco, caso o app feche antes de a janelinha fechar. */
    fun addToQueue(context: Context, item: LumePlayer.Item) {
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
        LumePlayer.pause()
        active = false
        kept = null
        added.clear()
        LumePlayer.restore(before)
        when {
            before.items.isNotEmpty() -> {
                LumePlayer.insertItems(LumePlayer.items.size, more, nextInOrder = false)
                if (resume && before.playing) LumePlayer.play()
                then?.invoke()
            }
            // O app ainda não tinha a fila na memória: ela está no disco, já com o que foi somado aqui.
            LumeSettings.playback.value.resume && (Playback.ready || then != null) -> Playback.resumeFromDisk(app, play = false, then)
            else -> {
                if (!LumeSettings.playback.value.resume && more.isNotEmpty()) LumePlayer.setItems(more, 0, 0L)
                then?.invoke()
            }
        }
        if (LumePlayer.items.isEmpty()) app.stopService(Intent(app, PlaybackService::class.java))
    }
}
