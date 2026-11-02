package com.interbus.ondaplayer.playback

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive

internal data class RouteSnapshot(val key:String,val positionMs:Long,val wasPlaying:Boolean)
internal enum class RouteChange { CONNECTED, REMOVED, DISCONNECTED }
internal interface RoutePlayer {
    fun snapshot():RouteSnapshot?
    fun suspendOutput()
    fun matches(snapshot:RouteSnapshot):Boolean
    fun prepareRoute(snapshot:RouteSnapshot,resume:Boolean)
}

/** Main-thread control only: never runs in an audio callback, never owns another player. */
internal class RouteRecovery(
    private val scope:CoroutineScope,
    private val player:RoutePlayer,
    private val wiredPresent:()->Boolean,
    private val resumeEnabled:()->Boolean,
    private val debounceMs:Long=250,
    private val nowMs:()->Long={System.nanoTime()/1_000_000},
) {
    private var job:Job?=null
    private var saved:RouteSnapshot?=null
    private var lastChange=RouteChange.DISCONNECTED
    private var generation=0
    private var retries=0
    private var deferred:Pair<RouteSnapshot,Long>?=null
    val pending get()=saved!=null
    fun request(change:RouteChange):Boolean {
        if(!scope.isActive)return false
        val current=player.snapshot() ?: return false
        if(change!=RouteChange.DISCONNECTED)retries=0
        else if(saved==null && ++retries>2)return false
        if(change==RouteChange.REMOVED)deferred=null
        val previous=deferred?.takeIf{it.first.key==current.key && nowMs()-it.second<2000}?.first
        if(saved?.key!=current.key){saved=previous ?: current;lastChange=change}
        else if(change!=RouteChange.DISCONNECTED)lastChange=change
        val snapshot=saved ?: current
        saved=snapshot
        player.suspendOutput()
        job?.cancel()
        val ticket=++generation
        job=scope.launch {
            delay(debounceMs)
            if(ticket!=generation || !player.matches(snapshot)){saved=null;return@launch}
            val wired=wiredPresent()
            val resume=snapshot.wasPlaying && lastChange!=RouteChange.REMOVED && wired && resumeEnabled()
            deferred=if(!wired && snapshot.wasPlaying && lastChange==RouteChange.DISCONNECTED && resumeEnabled())snapshot to nowMs() else null
            saved=null;job=null
            player.prepareRoute(snapshot,resume)
        }
        return true
    }
    /** Any explicit playback/seek/queue action wins over delayed route recovery. */
    fun cancel(){generation++;job?.cancel();job=null;saved=null;deferred=null;retries=0;lastChange=RouteChange.DISCONNECTED}
}
