package com.interbus.ondaplayer

import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import org.json.JSONArray
import org.json.JSONObject

/**
 * Configurações 2.0: the new options, in their own file ("onda_settings"). Nothing here touches the older files
 * (onda_audio, the WebView settings, the library, playlists, favorites, Vault), so an update keeps every existing
 * preference. "Restaurar configurações" clears only this file and the audio preferences.
 */
internal object OndaSettings {
    const val FILE = "onda_settings"

    /** Every key with its default and the values it accepts. Unknown values fall back to the default. */
    internal sealed class Key(val name: String) {
        class Flag(name: String, val default: Boolean) : Key(name)
        class Choice(name: String, val default: String, val options: List<String>) : Key(name)
        class Number(name: String, val default: Int, val min: Int, val max: Int, val step: Int = 1) : Key(name)
    }

    val PAUSE_FADE = Key.Flag("pauseFade", false)
    val PAUSE_FADE_MS = Key.Number("pauseFadeMs", 400, 100, 2000, 100)
    val EQUALIZER = Key.Choice("equalizer", "lab", listOf("off", "android", "lab"))
    val DECODER = Key.Choice("decoder", "pulse", listOf("media3", "pulse"))
    val HOLD_MODE = Key.Choice("holdMode", "speed", listOf("speed", "seek"))
    val HOLD_SECONDS = Key.Number("holdSeconds", 10, 5, 30, 5)

    val PAUSE_ON_DISCONNECT = Key.Flag("pauseOnDisconnect", true)
    val RESUME_BLUETOOTH = Key.Flag("resumeBluetooth", false)
    val RESUME_WIRED = Key.Flag("resumeWired", false)
    val NO_SPEAKER = Key.Flag("noSpeaker", true)
    val ONLY_IF_CAUSED = Key.Flag("onlyIfCaused", true)

    val HOME_STYLE = Key.Choice("homeStyle", "pastas", listOf("pastas", "classico", "resumido"))
    val APP_ICON = Key.Choice("appIcon", "original", AppIcons.IDS)
    val SUA_ONDA_HOME = Key.Flag("suaOndaHome", true)
    val SWIPE_LABS = Key.Flag("swipeLabs", false)

    val WIDGET_ADAPTIVE = Key.Flag("widgetAdaptive", false)
    val WIDGET_ALPHA = Key.Number("widgetAlpha", 0, 0, 80, 5)
    val WIDGET_THEME = Key.Choice("widgetTheme", "app", listOf("app", "claro", "escuro"))

    val AUTOPLAY = Key.Flag("autoplay", false)
    val RESUME_LAST = Key.Flag("resumeLast", true)
    val STOP_ON_RECENTS = Key.Flag("stopOnRecents", false)
    val KEEP_LOCKED = Key.Flag("keepLocked", true)
    val BACKGROUND = Key.Flag("background", true)

    val LANGUAGE = Key.Choice("language", "system", listOf("system", "pt", "en", "es"))
    val HOTBAR = "hotbar"

    val KEYS: List<Key> = listOf(PAUSE_FADE, PAUSE_FADE_MS, EQUALIZER, DECODER, HOLD_MODE, HOLD_SECONDS,
        PAUSE_ON_DISCONNECT, RESUME_BLUETOOTH, RESUME_WIRED, NO_SPEAKER, ONLY_IF_CAUSED,
        HOME_STYLE, APP_ICON, SUA_ONDA_HOME, SWIPE_LABS, WIDGET_ADAPTIVE, WIDGET_ALPHA, WIDGET_THEME,
        AUTOPLAY, RESUME_LAST, STOP_ON_RECENTS, KEEP_LOCKED, BACKGROUND, LANGUAGE)

    private fun prefs(context: Context): SharedPreferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun flag(context: Context, key: Key.Flag): Boolean = prefs(context).getBoolean(key.name, key.default)
    fun choice(context: Context, key: Key.Choice): String = clean(key, prefs(context).getString(key.name, key.default))
    fun number(context: Context, key: Key.Number): Int = clean(key, prefs(context).getInt(key.name, key.default))
    fun clean(key: Key.Choice, value: String?): String = if (value in key.options) value!! else key.default
    fun clean(key: Key.Number, value: Int): Int = (Math.round(value.coerceIn(key.min, key.max) / key.step.toFloat()) * key.step).coerceIn(key.min, key.max)

    /** Writes one value from the settings screen. Returns false for unknown keys or values of the wrong kind. */
    fun set(context: Context, name: String, value: Any?): Boolean {
        if (name == HOTBAR) { setHotbar(context, (value as? JSONArray)?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: return false); return true }
        val key = KEYS.firstOrNull { it.name == name } ?: return false
        val edit = prefs(context).edit()
        when (key) {
            is Key.Flag -> edit.putBoolean(name, value as? Boolean ?: return false)
            is Key.Choice -> edit.putString(name, (value as? String)?.takeIf { it in key.options } ?: return false)
            is Key.Number -> edit.putInt(name, clean(key, (value as? Number)?.toInt() ?: return false))
        }
        edit.apply()
        return true
    }

    fun snapshot(context: Context): JSONObject {
        val out = JSONObject()
        for (key in KEYS) when (key) {
            is Key.Flag -> out.put(key.name, flag(context, key))
            is Key.Choice -> out.put(key.name, choice(context, key))
            is Key.Number -> out.put(key.name, number(context, key))
        }
        return out.put(HOTBAR, JSONArray(hotbar(context)))
    }

    /** Clears the 2.0 options only. Library, playlists, favorites, lyrics and the Vault live elsewhere. */
    fun reset(context: Context) { prefs(context).edit().clear().apply() }

    // ── Hotbar ──
    val HOTBAR_ITEMS = listOf("sua", "home", "pastas", "files", "player", "labs", "settings")
    val HOTBAR_DEFAULT = listOf("sua", "home", "files", "settings")
    const val HOTBAR_MAX = 5
    /** Settings always stays (the only way back to this screen), no duplicates, at most five. */
    fun cleanHotbar(items: List<String>): List<String> {
        val unique = items.filter { it in HOTBAR_ITEMS }.distinct().filter { it != "settings" }.take(HOTBAR_MAX - 1)
        return if (unique.isEmpty() && items.isEmpty()) HOTBAR_DEFAULT else unique + "settings"
    }
    fun hotbar(context: Context): List<String> = prefs(context).getString(HOTBAR, null)
        ?.let { raw -> runCatching { JSONArray(raw).let { a -> (0 until a.length()).map { a.optString(it) } } }.getOrNull() }
        ?.let(::cleanHotbar) ?: HOTBAR_DEFAULT
    fun setHotbar(context: Context, items: List<String>) { prefs(context).edit().putString(HOTBAR, JSONArray(cleanHotbar(items)).toString()).apply() }
}

/** Headphone rules (pure, tested on the JVM). The service only feeds device events and asks. */
internal object HeadsetPolicy {
    enum class Kind { BLUETOOTH, WIRED, OTHER }
    fun kind(type: Int): Kind = when (type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, 26 /* BLE_HEADSET */, 27 /* BLE_SPEAKER */, 30 /* BLE_BROADCAST */ -> Kind.BLUETOOTH
        AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_LINE_ANALOG -> Kind.WIRED
        else -> Kind.OTHER
    }
    data class Rules(val resumeBluetooth: Boolean, val resumeWired: Boolean, val onlyIfCaused: Boolean)
    /** Resume when this kind of device connects? Never if already playing or nothing is loaded. */
    fun shouldResume(rules: Rules, kind: Kind, playing: Boolean, hasTrack: Boolean, pausedByDisconnect: Boolean): Boolean {
        if (playing || !hasTrack) return false
        val wanted = when (kind) { Kind.BLUETOOTH -> rules.resumeBluetooth; Kind.WIRED -> rules.resumeWired; Kind.OTHER -> false }
        return wanted && (!rules.onlyIfCaused || pausedByDisconnect)
    }
    /** Window after a disconnection in which "play" from the system (car, headset, Bluetooth stack) is ignored. */
    const val SPEAKER_GUARD_MS = 4_000L
    fun blockSystemPlay(noSpeaker: Boolean, pausedByDisconnect: Boolean, sinceDisconnectMs: Long, headsetConnected: Boolean): Boolean =
        noSpeaker && pausedByDisconnect && !headsetConnected && sinceDisconnectMs in 0 until SPEAKER_GUARD_MS
}

/** Fade on pause and resume: the gain at a point of the ramp (equal-power curve, like the end-of-track fade). */
internal object PauseFadePolicy {
    fun gain(elapsedMs: Long, durationMs: Int, fadingIn: Boolean): Float {
        val x = if (durationMs <= 0) 1f else (elapsedMs.toFloat() / durationMs).coerceIn(0f, 1f)
        return if (fadingIn) FadePolicy.curve(x) else FadePolicy.curve(1f - x)
    }
}

/** Long press on next/previous. Next: 2× while held, or jump ahead. Previous: always jumps back. */
internal object HoldPolicy {
    const val FAST_SPEED = 2f
    fun seekTarget(positionMs: Long, durationMs: Long, seconds: Int, forward: Boolean): Long {
        val target = positionMs + (if (forward) 1 else -1) * seconds * 1000L
        val end = if (durationMs > 0) durationMs - 1000 else Long.MAX_VALUE
        return target.coerceIn(0L, maxOf(0L, end))
    }
}

/** Launcher icons: one activity-alias each, exactly one enabled. */
internal object AppIcons {
    val IDS = listOf("original", "smile", "flow")
    fun alias(id: String) = when (id) { "smile" -> ".LauncherSmile"; "flow" -> ".LauncherFlow"; else -> ".LauncherOriginal" }
    fun preview(id: String) = when (id) { "smile" -> R.drawable.app_icon_smile; "flow" -> R.drawable.app_icon_flow; else -> R.drawable.app_icon_original }
    fun apply(context: Context, id: String) {
        val pm = context.packageManager
        val chosen = if (id in IDS) id else "original"
        // Enable the new one first so the app never has zero launcher entries.
        for (other in listOf(chosen) + IDS.filter { it != chosen }) {
            val state = if (other == chosen) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            val component = ComponentName(context.packageName, MainActivity::class.java.name.substringBeforeLast('.') + alias(other))
            runCatching { if (pm.getComponentEnabledSetting(component) != state) pm.setComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP) }
        }
    }
}

/** Watches headphones coming and going for the service. Ignores the first callback (devices already connected). */
internal class HeadsetWatcher(context: Context, handler: android.os.Handler, private val connected: (HeadsetPolicy.Kind) -> Unit) : AutoCloseable {
    private val audio = context.getSystemService(android.media.AudioManager::class.java)
    private var primed = false
    private val callback = object : android.media.AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
            if (!primed) { primed = true; return }
            added.filter { it.isSink }.map { HeadsetPolicy.kind(it.type) }.firstOrNull { it != HeadsetPolicy.Kind.OTHER }?.let(connected)
        }
    }
    init { runCatching { audio?.registerAudioDeviceCallback(callback, handler) } }
    fun headsetConnected(): Boolean = runCatching {
        audio?.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)?.any { HeadsetPolicy.kind(it.type) != HeadsetPolicy.Kind.OTHER } == true
    }.getOrDefault(false)
    override fun close() { runCatching { audio?.unregisterAudioDeviceCallback(callback) } }
}
