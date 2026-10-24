package com.interbus.ondaplayer

/** Decisions shared by both widget sizes, without starting or owning any player. Migrado de Java (Objetivo 2). */
internal object WidgetPlaybackPolicy {
    const val UPDATE_INTERVAL_MS = 15000L

    @JvmStatic fun updateDue(force: Boolean, now: Long, last: Long): Boolean = force || last < 0 || now - last >= UPDATE_INTERVAL_MS

    @JvmStatic fun action(requested: String?, playing: Boolean, buffering: Boolean, available: Boolean): String {
        if (!available) return "open"
        if ("toggle" == requested) return if (playing || buffering) "pause" else "play"
        if ("next" == requested) return "next"
        if ("previous" == requested) return "previous"
        return "open"
    }

    @JvmStatic fun progress(position: Long, duration: Long): Int =
        if (duration <= 0) 0 else Math.max(0.0, Math.min(1000.0, position.toDouble() / duration * 1000)).toInt()

    @JvmStatic fun resumePosition(position: Long, duration: Long): Long {
        if (position < 0) return 0
        if (duration > 0 && position >= duration - 500) return 0
        return position
    }

    @JvmStatic fun compact(compactProvider: Boolean, height: Int): Boolean = compactProvider || height > 0 && height < 120
}
