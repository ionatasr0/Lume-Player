package com.interbus.ondaplayer.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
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
    fun <T> soft() = spring<T>(dampingRatio = 0.92f, stiffness = 230f)
    fun <T> snappy() = spring<T>(dampingRatio = 0.92f, stiffness = 520f)
}

/**
 * Sinal da abertura do app: vira `true` quando o ícone do splash começa a sumir (ver [playLaunchExit]).
 * Até lá, os itens que entram em cascata esperam escondidos; depois, entram junto com a onda do ícone.
 * Ao recriar a tela (girar, restaurar) já nasce `true`: nada se repete.
 */
object OndaEntrance {
    var go by mutableStateOf(false)

    /** A primeira tela com a biblioteca já foi montada: a saída do splash não disputa a thread com ela. */
    @Volatile var composed = false
}

/**
 * Entrada suave: sobe um pouco e aparece. [index] escalona a entrada em cascata
 * (só os primeiros itens esperam; o resto entra junto).
 */
@Composable
fun Modifier.enter(index: Int = 0, key: Any? = Unit, distance: Int = 28): Modifier {
    // Ajustes › Aparência › Animação de entrada (e o modo leve) desligam a cascata.
    if (!OndaLook.animations) return this
    // Itens lazy salvam este estado pela chave do item quando saem da área visível.
    var entered by rememberSaveable(key) { mutableStateOf(false) }
    val animateOnAttach = remember(key) { !entered }
    var finished by remember(key) { mutableStateOf(false) }
    if (!animateOnAttach || finished) return this
    val progress = remember(key) { Animatable(0f) }
    val px = with(LocalDensity.current) { distance.dp.toPx() }
    LaunchedEffect(key, OndaEntrance.go) {
        // Na abertura do app, espera o splash do sistema terminar de sair.
        if (!OndaEntrance.go) return@LaunchedEffect
        entered = true
        delay(index.coerceIn(0, 10) * 46L)
        progress.animateTo(1f, OndaMotion.soft())
        finished = true
    }
    return this.graphicsLayer {
        val p = progress.value
        // O fade termina antes do deslize: o item aparece primeiro e só então assenta no lugar.
        alpha = (p * 1.35f).coerceIn(0f, 1f)
        translationY = (1f - p) * px
    }
}

/**
 * A base do app (abas e miniplayer) sobe de baixo, com uma mola, na abertura do app.
 * Só roda uma vez: depois da entrada, o modificador deixa de existir.
 */
@Composable
fun Modifier.enterFromBottom(delayMs: Long = 0L): Modifier {
    val animate = remember { OndaLook.animations && !OndaEntrance.go }
    if (!animate) return this
    var finished by remember { mutableStateOf(false) }
    if (finished) return this
    val progress = remember { Animatable(0f) }
    LaunchedEffect(OndaEntrance.go) {
        if (!OndaEntrance.go) return@LaunchedEffect
        delay(delayMs)
        progress.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = 260f))
        finished = true
    }
    return this.graphicsLayer {
        // Escondida até o sinal: sem isso ela piscaria no lugar antes de descer.
        translationY = (1f - progress.value) * size.height * 1.4f
        alpha = if (progress.value > 0f || OndaEntrance.go) 1f else 0f
    }
}

/** Ícone da barra que "estoura" (cresce passando um pouco do ponto e assenta) na abertura do app. */
@Composable
fun rememberEntrancePop(index: Int, baseDelayMs: Long): State<Float> {
    val animate = remember { OndaLook.animations && !OndaEntrance.go }
    val pop = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(OndaEntrance.go) {
        if (!animate || !OndaEntrance.go) return@LaunchedEffect
        delay(baseDelayMs + index * 50L)
        pop.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 420f))
    }
    return pop.asState()
}

/** Afunda um pouco ao tocar — resposta tátil para botões e cartões. */
@Composable
fun Modifier.pressScale(source: MutableInteractionSource, pressed: Float = 0.94f): Modifier {
    val isPressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (isPressed) pressed else 1f, spring(dampingRatio = 0.72f, stiffness = 650f), label = "press")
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
