package com.interbus.ondaplayer

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.View
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.function.Consumer

/** Folders taken out of the library from Configurações, so they can be restored later. Grants are kept by LibraryEngine. */
internal object ExcludedFolders {
    private fun prefs(context: Context) = context.getSharedPreferences("onda_excluded_folders", Context.MODE_PRIVATE)
    fun list(context: Context): List<Pair<String, String>> = runCatching {
        val a = JSONArray(prefs(context).getString("items", "[]")); (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { it.optString("uri") to it.optString("name") }.filter { it.first.isNotBlank() }
    }.getOrDefault(emptyList())
    fun add(context: Context, uri: String, name: String) = save(context, list(context).filter { it.first != uri } + (uri to name.ifBlank { "Pasta de músicas" }))
    fun forget(context: Context, uri: String) = save(context, list(context).filter { it.first != uri })
    private fun save(context: Context, items: List<Pair<String, String>>) =
        prefs(context).edit().putString("items", JSONArray(items.takeLast(64).map { JSONObject().put("uri", it.first).put("name", it.second) }).toString()).apply()
    fun readable(context: Context, uri: String) = context.contentResolver.persistedUriPermissions.any { it.isReadPermission && it.uri.toString() == uri }
}

/**
 * Configurações 2.0 in Compose, in the area the WebView settings screen used (the hotbar stays visible below).
 * The WebView settings remain the source of truth for the older options; this screen writes them back through
 * android-compose-settings.js, so every existing preference keeps its storage and its behavior.
 */
class ComposeSettingsHost internal constructor(private val activity: ComponentActivity, private val root: FrameLayout, private val web: WebView, private val dispatch: Consumer<String>) {
    private val state = SettingsUiState(PlaylistColors(emptyList()), true)
    private var bottomInset by mutableStateOf(24)
    private val compose = ComposeView(activity).apply { id = R.id.onda_compose_settings; visibility = View.GONE; setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var active = false
    private var lastRect = ""

    private val actions = object : SettingsActions {
        override fun set(name: String, value: Any) {
            if (!OndaSettings.set(activity, name, value)) return
            if (name == OndaSettings.HOTBAR) state.hotbar = OndaSettings.hotbar(activity) else state.v2[name] = value
            when (name) {
                OndaSettings.PAUSE_ON_DISCONNECT.name -> dispatch.accept(JSONObject().put("action", "settings").toString())
                OndaSettings.APP_ICON.name -> { AppIcons.apply(activity, value as String); message(text("Ícone trocado. A tela inicial atualiza em instantes.", "Icon changed. The home screen updates in a moment.", "Icono cambiado. La pantalla de inicio se actualiza en un momento.")) }
                OndaSettings.EQUALIZER.name -> equalizer(value as String)
                // Onda Resumido puts the player in the hotbar when there is room (the miniplayer goes away).
                OndaSettings.HOME_STYLE.name -> if (value == "resumido" && "player" !in state.hotbar && state.hotbar.size < OndaSettings.HOTBAR_MAX) {
                    OndaSettings.setHotbar(activity, state.hotbar.filter { it != "settings" } + "player"); state.hotbar = OndaSettings.hotbar(activity)
                }
                OndaSettings.DECODER.name -> message(text("Vale na próxima vez que o Onda abrir.", "Applies the next time Onda opens.", "Se aplica la próxima vez que Onda se abra."))
                OndaSettings.WIDGET_ADAPTIVE.name, OndaSettings.WIDGET_ALPHA.name, OndaSettings.WIDGET_THEME.name -> OndaWidgets.updateAll(activity)
            }
            if (name in listOf(OndaSettings.HOTBAR, OndaSettings.HOME_STYLE.name, OndaSettings.SUA_ONDA_HOME.name, OndaSettings.SWIPE_LABS.name))
                js("window.__ondaSettingsChanged&&window.__ondaSettingsChanged(" + OndaSettings.snapshot(activity) + ")")
        }
        override fun web(key: String, value: Any) {
            val values = state.web.optJSONObject("values") ?: JSONObject()
            state.web = JSONObject(state.web.toString()).put("values", JSONObject(values.toString()).put(key, value))
            js("window.__ondaSettingsNative&&window.__ondaSettingsNative.set(" + JSONObject.quote(key) + "," + JSONObject.wrap(value).let { if (it is String) JSONObject.quote(it) else it.toString() } + ")")
        }
        override fun click(id: String) = js("window.__ondaSettingsNative&&window.__ondaSettingsNative.click(" + JSONObject.quote(id) + ")")
        override fun open(target: String) = this@ComposeSettingsHost.open(target)
        override fun copyDiagnostics() {
            (activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)?.setPrimaryClip(ClipData.newPlainText("Diagnóstico do Onda", diagnostics()))
            state.copied = true
        }
        override fun clearCache() {
            scope.launch(Dispatchers.IO) {
                activity.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
                withContext(Dispatchers.Main) { message(text("Cache limpo.", "Cache cleared.", "Caché borrada.")) }
                measure()
            }
        }
        override fun reset() {
            OndaSettings.reset(activity)
            AppIcons.apply(activity, "original")
            // Audio preferences go back to their defaults through the usual commands (the service saves them).
            for (command in listOf(JSONObject().put("action", "fade").put("enabled", false), JSONObject().put("action", "speed").put("value", 1.0),
                JSONObject().put("action", "boost").put("value", 1.0), JSONObject().put("action", "settings"))) dispatch.accept(command.toString())
            js("window.__ondaSettingsNative&&window.__ondaSettingsNative.reset();window.__ondaSettingsChanged&&window.__ondaSettingsChanged(" + OndaSettings.snapshot(activity) + ")")
            OndaWidgets.updateAll(activity)
            reload()
            message(text("Configurações restauradas. Suas músicas continuam aqui.", "Settings reset. Your music is still here.", "Ajustes restaurados. Tu música sigue aquí."))
        }
        override fun removeFolder(uri: String) {
            val folders = state.web.optJSONObject("library")?.optJSONArray("folders") ?: JSONArray()
            val name = (0 until folders.length()).mapNotNull { folders.optJSONObject(it) }.firstOrNull { it.optString("uri") == uri }?.optString("name").orEmpty()
            ExcludedFolders.add(activity, uri, name)
            state.removedFolders = ExcludedFolders.list(activity)
            js("window.__ondaSettingsNative&&window.__ondaSettingsNative.removeFolder(" + JSONObject.quote(uri) + ")")
        }
        override fun restoreFolder(uri: String) {
            val targets = if (uri == "*") ExcludedFolders.list(activity).map { it.first } else listOf(uri)
            val lost = targets.filterNot { ExcludedFolders.readable(activity, it) }
            targets.forEach { ExcludedFolders.forget(activity, it) }
            state.removedFolders = ExcludedFolders.list(activity)
            val ready = targets - lost.toSet()
            if (ready.isNotEmpty()) js("window.__ondaSettingsNative&&window.__ondaSettingsNative.restoreFolders(" + JSONArray(ready) + ")")
            if (lost.isNotEmpty()) message(text("O Android não guarda mais o acesso a ${lost.size} pasta(s). Use Adicionar pasta para autorizar de novo.", "Android no longer has access to ${lost.size} folder(s). Use Add folder to authorize again.", "Android ya no tiene acceso a ${lost.size} carpeta(s). Usa Añadir carpeta para autorizar de nuevo."))
        }
        override fun pinWidget(kind: String) {
            val manager = AppWidgetManager.getInstance(activity)
            val provider = when (kind) { "pequeno" -> OndaSmallWidgetProvider::class.java; "medio" -> OndaCompactWidgetProvider::class.java; "avancado" -> OndaQueueWidgetProvider::class.java; "playlists" -> OndaShelfWidgetProvider::class.java; else -> OndaWidgetProvider::class.java }
            val ok = manager.isRequestPinAppWidgetSupported && runCatching { manager.requestPinAppWidget(ComponentName(activity, provider), null, null) }.getOrDefault(false)
            if (!ok) message(text("Este Android não deixa o app colocar widgets. Toque e segure na tela inicial › Widgets › Onda.", "This Android doesn't let apps place widgets. Long-press the home screen › Widgets › Onda.", "Este Android no permite que la app ponga widgets. Mantén pulsada la pantalla de inicio › Widgets › Onda."))
        }
    }

    init {
        root.addView(compose, FrameLayout.LayoutParams(-1, -1))
        compose.setContent {
            val inset = with(LocalDensity.current) { bottomInset.toDp() }
            SettingsScreen(state, actions, inset)
        }
        reload()
    }

    private fun text(pt: String, en: String, es: String) = SettingsText(state.lang)(pt, en, es)
    private fun message(value: String) = Toast.makeText(activity, value, Toast.LENGTH_SHORT).show()
    private fun js(code: String) = activity.runOnUiThread { web.evaluateJavascript(code, null) }

    private fun reload() {
        state.v2.clear(); state.load(OndaSettings.snapshot(activity))
        state.removedFolders = ExcludedFolders.list(activity)
        runCatching { activity.packageManager.getPackageInfo(activity.packageName, 0) }.getOrNull()?.let { info ->
            state.version = info.versionName.orEmpty()
            state.build = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
        }
        state.permission = runCatching { NativeMusicFiles.permitted(activity) }.getOrDefault(true)
        state.speedLabel = LabMath.speedLabel(AudioPreferences.speed(activity).toDouble())
        measure()
    }

    /** {active, entered, rect, scale, bottomInset, colors, motion, values, library, vault}. */
    fun update(raw: String) {
        if (raw.length > 262144) return
        activity.runOnUiThread {
            runCatching {
                val v = JSONObject(raw)
                if (!v.optBoolean("active")) { hide(); return@runCatching }
                v.optJSONArray("colors")?.let { a -> if (a.length() > 0) state.colors = PlaylistColors((0 until a.length()).map { playlistColor(a.optString(it)) }) }
                state.motion = v.optBoolean("motion", true)
                state.web = v
                if (v.optBoolean("entered")) { state.page = "hub"; state.query = ""; state.copied = false; reload() }
                position(v)
                if (!active) { active = true; compose.visibility = View.VISIBLE; compose.bringToFront() }
            }.onFailure { hide() }
        }
    }

    private fun position(v: JSONObject) {
        val scale = v.optDouble("scale", 1.0)
        val r = v.optJSONObject("rect") ?: return
        val key = r.toString() + scale
        bottomInset = (v.optDouble("bottomInset", 24.0) * scale).toInt()
        if (key == lastRect) return
        lastRect = key
        val params = FrameLayout.LayoutParams((r.optDouble("width") * scale).toInt(), (r.optDouble("height") * scale).toInt())
        params.leftMargin = (r.optDouble("x") * scale).toInt(); params.topMargin = (r.optDouble("y") * scale).toInt()
        compose.layoutParams = params
    }

    private fun hide() { if (!active) return; active = false; compose.visibility = View.GONE; lastRect = "" }

    /** Back inside the screen: closes the sheet, then goes up a page. At the hub the WebView handles it. */
    fun back(): Boolean {
        if (!active) return false
        if (state.confirmReset) { state.confirmReset = false; return true }
        if (state.query.isNotEmpty()) { state.query = ""; return true }
        if (state.page != "hub") { state.page = SettingsPages.SUBPAGES[state.page] ?: "hub"; return true }
        return false
    }
    val showing get() = active

    fun resume() { if (active) reload() }
    fun destroy() { scope.cancel(); compose.disposeComposition() }

    private fun theme() = when (state.webValue("theme", "dark")) { "light" -> "light"; "classic" -> "classic"; else -> "dark" }

    private fun open(target: String) {
        when (target) {
            "labs" -> js("window.OndaLabs&&window.OndaLabs.open()")
            "pro" -> js("window.OndaLabs&&window.OndaLabs.open('audio-lab-pro')")
            "diagnostics" -> if (!OndaPlaybackDiagnosticsActivity.open(activity, theme())) message(text("Não foi possível abrir o diagnóstico.", "Couldn't open diagnostics.", "No se pudo abrir el diagnóstico."))
            "device-info" -> DeviceInfoNavigator.open(activity, theme(), state.web.optInt("trackCount"), DeviceInfoSnapshot.read(activity))
            "app-settings" -> start(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", activity.packageName, null)))
            "system-eq" -> start(Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).putExtra(AudioEffect.EXTRA_AUDIO_SESSION, PlaybackService.audioSessionId())
                .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, activity.packageName).putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC),
                text("Este aparelho não tem um equalizador do sistema.", "This device has no system equalizer.", "Este dispositivo no tiene ecualizador del sistema."))
            "output" -> state.output = output()
            "feedback" -> start(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, "Feedback do Onda Player " + state.version), text("Enviar feedback", "Send feedback", "Enviar comentarios")))
            "report" -> start(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, "Problema no Onda Player " + state.version)
                .putExtra(Intent.EXTRA_TEXT, text("O que aconteceu:\n\n\nDiagnóstico:\n", "What happened:\n\n\nDiagnostics:\n", "Qué pasó:\n\n\nDiagnóstico:\n") + diagnostics()), text("Relatar um problema", "Report a problem", "Informar un problema")))
        }
    }
    private fun start(intent: Intent, missing: String = text("Nenhum app para abrir isso.", "No app can open this.", "Ninguna app puede abrir esto.")) {
        try { activity.startActivity(intent) } catch (_: ActivityNotFoundException) { message(missing) }
    }

    /** "Desligado" turns the Audio Lab off; "Android" also opens the system panel; "Onda AudioLab" turns it on. */
    private fun equalizer(choice: String) {
        val snapshot = runCatching { JSONObject(PlaybackService.audioLabSnapshot(activity)) }.getOrDefault(JSONObject())
        val config = if (snapshot.optBoolean("pro")) LabConfig.pro(snapshot) else LabConfig.basic(snapshot)
        val enabled = choice == "lab"
        if (config.enabled != enabled) dispatch.accept(JSONObject().put("action", "audioLab").put("settings", config.copy(enabled = enabled).json()).toString())
        if (choice == "android") open("system-eq")
    }

    private fun output(): List<Pair<String, String>> {
        val audio = activity.getSystemService(AudioManager::class.java)
        val devices = runCatching { audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList() }.getOrDefault(emptyList())
        val device = devices.firstOrNull { HeadsetPolicy.kind(it.type) == HeadsetPolicy.Kind.BLUETOOTH } ?: devices.firstOrNull { HeadsetPolicy.kind(it.type) == HeadsetPolicy.Kind.WIRED }
            ?: devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
        val name = when { device == null -> "—"; device.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> text("Alto-falante do aparelho", "Device speaker", "Altavoz del dispositivo"); else -> device.productName?.toString().orEmpty().ifBlank { text("Fone", "Headphones", "Auriculares") } }
        val diag = runCatching { JSONObject(PlaybackService.playbackDiagnostics(activity)) }.getOrDefault(JSONObject())
        val rate = audio?.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)
        val rows = mutableListOf(text("Dispositivo", "Device", "Dispositivo") to name)
        if (!rate.isNullOrBlank()) rows += text("Taxa do sistema", "System rate", "Frecuencia del sistema") to "${rate.toInt() / 1000.0} kHz".replace(".0 ", " ").let { if (state.lang == "en") it else it.replace('.', ',') }
        rows += text("Motor", "Engine", "Motor") to if (state.flavor == "labs" && state.choice(OndaSettings.DECODER) == "pulse") "Onda Pulse Engine" else "Media3"
        diag.optString("path").takeIf { it.isNotBlank() }?.let { rows += text("Caminho", "Path", "Ruta") to it }
        return rows
    }

    private fun diagnostics(): String = buildString {
        append("Onda Player ").append(state.version).append(" (build ").append(state.build).append(", ").append(state.flavor).append(")\n")
        append("Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(") · ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n')
        append("Motor: ").append(if (state.flavor == "labs" && state.choice(OndaSettings.DECODER) == "pulse") "Onda Pulse Engine" else "Media3").append('\n')
        append("Configurações: ").append(OndaSettings.snapshot(activity)).append('\n')
        append("Reprodução: ").append(runCatching { PlaybackService.playbackDiagnostics(activity) }.getOrDefault("{}"))
    }

    private fun measure() {
        scope.launch(Dispatchers.IO) {
            fun size(f: File?): Long = if (f == null || !f.exists()) 0 else if (f.isFile) f.length() else f.listFiles()?.sumOf { size(it) } ?: 0
            val cache = size(activity.cacheDir) + size(activity.codeCacheDir)
            val files = activity.filesDir
            val lyrics = size(File(files, "lyrics")); val vault = size(OndaVault.directory(activity)); val legacy = size(File(files, "music"))
            val all = size(activity.dataDir)
            val data = (all - cache - lyrics - vault - legacy).coerceAtLeast(0)
            withContext(Dispatchers.Main) { state.storage = SettingsStorage(cache, lyrics, vault, legacy, data) }
        }
    }
}
