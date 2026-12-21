package com.interbus.ondaplayer.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.Keyframe
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import androidx.core.splashscreen.SplashScreenViewProvider

/**
 * Saída do splash do sistema: o próprio ícone do app pulsa, encolhe até sumir e solta duas ondas.
 * Não existe um segundo ícone dentro do app: o que o usuário vê é uma abertura só.
 *
 * Linha do tempo (ms desde o início da saída):
 *   0–200   o ícone cresce um pouco
 *   200–550 o ícone encolhe até sumir
 *   110/250 as duas ondas saem do centro (cada uma dura 950)
 *   200     [onReveal]: os itens do app começam a entrar por baixo
 *   150–470 o fundo do splash some, para o app aparecer por trás das ondas
 */
fun playLaunchExit(provider: SplashScreenViewProvider, onReveal: () -> Unit) {
    val root = provider.view as? ViewGroup
    // No Android 12+ o sistema pode abrir o app com um splash sem ícone (por exemplo, pela notificação).
    // Nesse caso o iconView pode vir nulo e derrubar o app na abertura: sem ícone, entra direto.
    val icon = runCatching { provider.iconView }.getOrNull()
    if (root == null || icon == null) {
        onReveal()
        provider.remove()
        return
    }
    val density = root.resources.displayMetrics.density
    val animators = mutableListOf<Animator>()

    // O fundo vira transparente aos poucos: no tema claro e no retrô o app é claro, e um corte seco piscaria.
    val bg = root.background?.mutate() ?: ColorDrawable(0xFF0B0B0A.toInt()).also { root.background = it }
    animators += ObjectAnimator.ofInt(bg, "alpha", 255, 0).apply {
        startDelay = 150
        duration = 320
    }

    // Ondas: dois anéis atrás do ícone.
    val frame = root as? FrameLayout
    if (frame != null) {
        val ringSize = ((maxOf(icon.width, icon.height).takeIf { it > 0 } ?: (240 * density).toInt()) * 0.5f).toInt()
        val at = frame.indexOfChild(icon).coerceAtLeast(0)
        for (delayMs in longArrayOf(110, 250)) {
            val ring = View(frame.context).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.TRANSPARENT)
                    setStroke((1.5f * density).toInt().coerceAtLeast(1), 0xFF8B6CF0.toInt())
                }
                alpha = 0f
            }
            frame.addView(ring, at, FrameLayout.LayoutParams(ringSize, ringSize, Gravity.CENTER))
            animators += ObjectAnimator.ofPropertyValuesHolder(
                ring,
                PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 7f),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 7f),
                PropertyValuesHolder.ofKeyframe(
                    View.ALPHA,
                    Keyframe.ofFloat(0f, 0f),
                    Keyframe.ofFloat(0.12f, 0.6f),
                    Keyframe.ofFloat(1f, 0f),
                ),
            ).apply {
                startDelay = delayMs
                duration = 950
                interpolator = DecelerateInterpolator(1.6f)
            }
        }
    }

    // Ícone: cresce um pouco e encolhe até sumir.
    val grow = ObjectAnimator.ofPropertyValuesHolder(
        icon,
        PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.08f),
        PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.08f),
    ).apply {
        duration = 200
        interpolator = DecelerateInterpolator()
    }
    val collapse = ObjectAnimator.ofPropertyValuesHolder(
        icon,
        PropertyValuesHolder.ofFloat(View.SCALE_X, 1.08f, 0f),
        PropertyValuesHolder.ofFloat(View.SCALE_Y, 1.08f, 0f),
        PropertyValuesHolder.ofFloat(View.ALPHA, 1f, 0f),
    ).apply {
        duration = 350
        interpolator = AccelerateInterpolator(1.4f)
    }
    animators += AnimatorSet().apply { playSequentially(grow, collapse) }

    AnimatorSet().apply {
        playTogether(animators)
        addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                provider.remove()
            }
        })
        start()
    }
    root.postDelayed({ onReveal() }, 200)
}
