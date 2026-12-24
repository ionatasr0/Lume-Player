package com.interbus.ondaplayer.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Por onde o som está saindo agora (alto-falante, fone P2, USB ou Bluetooth) e, quando o modo
 * bit perfect está ligado, se o Android aceitou entregar o sinal sem mexer nele.
 */
object OutputRoute {
    enum class Kind { Speaker, Wired, Usb, Bluetooth }

    /** [name] já vem pronto para mostrar: "JBL GO 4", "Fone P2", "DAC USB"… */
    data class Route(val kind: Kind, val name: String)

    private val _route = MutableStateFlow(Route(Kind.Speaker, "Alto-falante do celular"))
    val route: StateFlow<Route> = _route

    /** Verdadeiro só quando o sistema confirmou o mixer bit perfect para este fluxo. */
    private val _bitPerfect = MutableStateFlow(false)
    val bitPerfectActive: StateFlow<Boolean> = _bitPerfect

    private var started = false
    private var preferred: Pair<AudioAttributes, AudioDeviceInfo>? = null

    private val musicAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    /** Pode ser chamado de qualquer lugar, quantas vezes quiser: só a primeira vale. */
    fun init(context: Context) {
        if (started) return
        started = true
        val audio = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        refresh(audio)
        audio.registerAudioDeviceCallback(object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) = refresh(audio)
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) = refresh(audio)
        }, Handler(Looper.getMainLooper()))
    }

    private fun refresh(audio: AudioManager) {
        val devices = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()
        _route.value = pick(devices)
    }

    /** O que o Android usa: USB e Bluetooth ganham do P2, que ganha do alto-falante. */
    private fun pick(devices: List<AudioDeviceInfo>): Route {
        devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_USB_HEADSET || it.type == AudioDeviceInfo.TYPE_USB_DEVICE }
            ?.let { return Route(Kind.Usb, nameOf(it, "DAC USB")) }
        devices.firstOrNull { isBluetooth(it.type) }
            ?.let { return Route(Kind.Bluetooth, nameOf(it, "Fone Bluetooth")) }
        if (devices.any { it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET || it.type == AudioDeviceInfo.TYPE_LINE_ANALOG }) {
            return Route(Kind.Wired, "Fone P2")
        }
        return Route(Kind.Speaker, "Alto-falante do celular")
    }

    private fun isBluetooth(type: Int): Boolean =
        type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            (Build.VERSION.SDK_INT >= 31 && (type == AudioDeviceInfo.TYPE_BLE_HEADSET || type == AudioDeviceInfo.TYPE_BLE_SPEAKER))

    private fun nameOf(device: AudioDeviceInfo, fallback: String): String {
        val name = device.productName?.toString()?.trim().orEmpty()
        return if (name.isEmpty() || name.equals(Build.MODEL, ignoreCase = true)) fallback else name
    }

    /**
     * Liga ou desliga o mixer bit perfect do Android (14 ou mais, só com DAC/fone USB).
     * Devolve verdadeiro só se o sistema aceitou um formato igual ao da faixa: mesma taxa e mesma
     * codificação (16 bits ou float). Se não aceitou, o som toca normal e o app mostra "Modo normal".
     */
    fun applyBitPerfect(context: Context, wanted: Boolean, sampleRate: Int, floatOutput: Boolean): Boolean {
        val audio = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val ok = if (Build.VERSION.SDK_INT >= 34) apply34(audio, wanted, sampleRate, floatOutput) else false
        _bitPerfect.value = ok
        return ok
    }

    @android.annotation.SuppressLint("NewApi")
    private fun apply34(audio: AudioManager, wanted: Boolean, sampleRate: Int, floatOutput: Boolean): Boolean {
        // Solta o pedido anterior antes de fazer outro (ou quando o modo foi desligado).
        preferred?.let { (attrs, dev) -> runCatching { audio.clearPreferredMixerAttributes(attrs, dev) } }
        preferred = null
        if (!wanted || sampleRate <= 0) return false
        val device = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .firstOrNull { it.type == AudioDeviceInfo.TYPE_USB_HEADSET || it.type == AudioDeviceInfo.TYPE_USB_DEVICE }
            ?: return false
        val encoding = if (floatOutput) AudioFormat.ENCODING_PCM_FLOAT else AudioFormat.ENCODING_PCM_16BIT
        val match = runCatching {
            audio.getSupportedMixerAttributes(device).firstOrNull {
                it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT &&
                    it.format.sampleRate == sampleRate && it.format.encoding == encoding
            }
        }.getOrNull() ?: return false
        val accepted = runCatching { audio.setPreferredMixerAttributes(musicAttributes, device, match) }.getOrDefault(false)
        if (accepted) preferred = musicAttributes to device
        return accepted
    }
}
