package com.interbus.ondaplayer

/** Main-thread readiness for the system splash. Layout can complete while drawing is held. */
class StartupGate {
    private var content = false
    private var home = false
    private var needsHome = true
    fun contentReady(needsHome: Boolean) { this.needsHome = needsHome; content = true }
    fun homeReady() { home = true }
    fun canReveal(): Boolean = content && (!needsHome || home)
}
