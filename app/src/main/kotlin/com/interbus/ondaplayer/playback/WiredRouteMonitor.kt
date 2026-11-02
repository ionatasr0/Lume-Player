package com.interbus.ondaplayer.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat

/** Initial enumeration is ignored; actual P2/USB additions/removals drive safe recovery. */
internal class WiredRouteMonitor(private val context:Context,private val changed:(RouteChange)->Unit) {
    private var closed=false
    private val manager=context.getSystemService(AudioManager::class.java)
    private fun wired(device:AudioDeviceInfo)=device.isSink && device.type in setOf(AudioDeviceInfo.TYPE_WIRED_HEADSET,AudioDeviceInfo.TYPE_WIRED_HEADPHONES,AudioDeviceInfo.TYPE_LINE_ANALOG,AudioDeviceInfo.TYPE_USB_HEADSET,AudioDeviceInfo.TYPE_USB_DEVICE)
    private val known=manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).filter(::wired).map{it.id}.toMutableSet()
    fun present()=manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any(::wired)
    private val callback=object:AudioDeviceCallback() {
        override fun onAudioDevicesAdded(devices:Array<out AudioDeviceInfo>) {
            if(closed)return
            var added=false
            devices.filter(::wired).forEach{if(known.add(it.id))added=true}
            if(added)changed(RouteChange.CONNECTED)
        }
        override fun onAudioDevicesRemoved(devices:Array<out AudioDeviceInfo>) {
            if(closed)return
            var removed=false
            devices.filter(::wired).forEach{if(known.remove(it.id))removed=true}
            if(removed)changed(RouteChange.REMOVED)
        }
    }
    private val noisy=object:BroadcastReceiver(){override fun onReceive(context:Context,intent:Intent){if(!closed && intent.action==AudioManager.ACTION_AUDIO_BECOMING_NOISY)changed(RouteChange.REMOVED)}}
    init {
        manager.registerAudioDeviceCallback(callback,Handler(Looper.getMainLooper()))
        ContextCompat.registerReceiver(context,noisy,IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),ContextCompat.RECEIVER_NOT_EXPORTED)
    }
    fun close(){if(closed)return;closed=true;manager.unregisterAudioDeviceCallback(callback);context.unregisterReceiver(noisy)}
}
