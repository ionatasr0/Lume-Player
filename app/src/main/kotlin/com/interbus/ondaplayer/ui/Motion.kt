package com.interbus.ondaplayer.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay

/** Molas do Onda: suaves, sem quique exagerado. */
object OndaMotion {
    fun <T> soft() = spring<T>(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)
    fun <T> snappy() = spring<T>(dampingRatio = 0.9f, stiffness = Spring.StiffnessMedium)
    fun <T> gentle() = spring<T>(dampingRatio = 0.92f, stiffness = Spring.StiffnessLow)
}

/**
 * Entrada suave: sobe um pouco e aparece. [index] escalona a entrada em cascata
 * (só os primeiros itens esperam; o resto entra junto).
 */
@Composable
fun Modifier.enter(index: Int = 0, key: Any? = Unit, distance: Int = 22): Modifier {
    // Ajustes › Aparência › Animação de entrada (e o modo leve) desligam a cascata.
    if (!OndaLook.animations) return this
    // Itens lazy salvam este estado pela chave do item quando saem da área visível.
    var entered by rememberSaveable(key) { mutableStateOf(false) }
    val animateOnAttach = remember(key) { !entered }
    var finished by remember(key) { mutableStateOf(false) }
    if (!animateOnAttach || finished) return this
    val progress = remember(key) { Animatable(0f) }
    val px = with(LocalDensity.current) { distance.dp.toPx() }
    LaunchedEffect(key) {
        entered = true
        delay(index.coerceIn(0, 10) * 38L)
        progress.animateTo(1f, OndaMotion.soft())
        finished = true
    }
    return this.graphicsLayer {
        val p = progress.value
        alpha = p.coerceIn(0f, 1f)
        translationY = (1f - p) * px
    }
}

/** Afunda um pouco ao tocar — resposta tátil para botões e cartões. */
@Composable
fun Modifier.pressScale(source: MutableInteractionSource, pressed: Float = 0.94f): Modifier {
    val isPressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (isPressed) pressed else 1f, spring(dampingRatio = 0.6f, stiffness = 700f), label = "press")
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** Para consultas e relógios da interface enquanto a Activity está fora da tela. */
@Composable
internal fun LaunchedWhileStarted(vararg keys: Any?, block: suspend CoroutineScope.() -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, *keys) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED, block)
    }
}
