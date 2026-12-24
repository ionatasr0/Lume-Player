package com.interbus.ondaplayer.playback

import kotlin.reflect.KProperty

/**
 * No Lume estas variáveis são estado do Compose. Aqui a tela é do Flutter e quem avisa que algo
 * mudou é a PlayerBridge, então basta guardar o valor. Com isto o Playback.kt fica igual ao original.
 */
internal class Estado<T>(@Volatile private var value: T) {
    operator fun getValue(owner: Any?, property: KProperty<*>): T = value
    operator fun setValue(owner: Any?, property: KProperty<*>, next: T) { value = next }
}

internal fun <T> mutableStateOf(value: T) = Estado(value)
