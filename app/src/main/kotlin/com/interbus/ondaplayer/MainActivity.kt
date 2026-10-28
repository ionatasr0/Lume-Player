package com.interbus.ondaplayer

import android.Manifest
import android.app.PictureInPictureParams
import android.appwidget.AppWidgetManager
import android.content.*
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.AudioManager
import android.net.Uri
import android.os.*
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.provider.Settings
import android.util.Base64
import android.util.Rational
import android.view.*
import android.webkit.*
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import java.io.*
import java.lang.ref.WeakReference
import java.util.concurrent.Executors
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Migração de MainActivity.java: mantém a ponte OndaAndroid e os contratos Java. */
class MainActivity : ComponentActivity() {
    companion object {
        const val ORIGIN = "https://appassets.androidplatform.net/"
        private var active = WeakReference<MainActivity>(null)

        /** App na tela: só então o serviço envia a posição a cada 0,5 s. */
        @JvmField @Volatile var visible = false

        @JvmStatic
        fun hasPlayableTrack(context: Context, id: String?): Boolean {
            if (!validId(id) || id == null) return false
            return ExternalOpen.has(id) || NativeMusicFiles.uri(context, id) != null ||
                ((!NativeMusicFiles.referenced(context, id) || NativeMusicFiles.legacyFallback(context, id)) &&
                    musicFile(context, id).isFile) || OndaVault.has(context, id)
        }

        private fun mime(path: String): String {
            if (path.endsWith(".js")) return "application/javascript"
            if (path.endsWith(".css")) return "text/css"
            if (path.endsWith(".html")) return "text/html"
            if (path.endsWith(".svg")) return "image/svg+xml"
            if (path.endsWith(".webmanifest")) return "application/manifest+json"
            val extension = MimeTypeMap.getFileExtensionFromUrl(path)
            return MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: "application/octet-stream"
        }

        private fun blocked() = WebResourceResponse(
            "text/plain", "UTF-8", 403, "Forbidden", emptyMap(), ByteArrayInputStream(ByteArray(0))
        )

        @JvmStatic
        fun validId(id: String?): Boolean = id != null && id.matches(Regex("[A-Za-z0-9_-]{1,100}"))

        @JvmStatic
        fun musicFile(context: Context, id: String?): File = File(File(context.filesDir, "music"), "$id.media")

        @JvmStatic
        fun artFile(context: Context, id: String?): File = File(File(context.filesDir, "art"), "$id.jpg")

        @JvmStatic
        fun publishState(json: String?) {
            val a = active.get() ?: return
            if (json == null) return
            a.main.post { a.web?.evaluateJavascript("window.__ondaNativeState && window.__ondaNativeState(" + json + ")", null) }
        }

        @JvmStatic
        fun publishAudioLab(json: String?) {
            val a = active.get() ?: return
            if (json == null) return
            a.main.post { a.web?.evaluateJavascript("window.__ondaAudioLabState && window.__ondaAudioLabState(" + json + ")", null) }
        }

        @JvmStatic
        fun publishEqualizer(json: String?) {
            val a = active.get() ?: return
            if (json == null) return
            a.main.post { a.web?.evaluateJavascript("window.__ondaEqualizerState && window.__ondaEqualizerState(" + json + ")", null) }
        }

        @JvmStatic
        fun systemTheme(config: Configuration): String = WebViewPresentation.systemTheme(config)
    }

    private val main = Handler(Looper.getMainLooper())
    private var web: WebView? = null
    private var composeHome: ComposeHomeHost? = null
    private var nativeMini: NativeMiniHost? = null
    @Volatile private var nativePlayerOptions = "{}"
    @Volatile private var nativePlayerOrigin = "Onda Player"
    @Volatile private var nativePlayerOpen = false
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var fullscreenController: WebFullscreenController? = null
    private var root: FrameLayout? = null
    @Volatile private var openPlayerRequested = false
    // "Abrir com Onda": registro mantido até o app buscar.
    @Volatile private var pendingExternal: String? = null
    private val externalReader = Executors.newSingleThreadExecutor()
    private lateinit var musicDiscovery: AndroidMusicDiscovery
    private lateinit var libraryEngine: LibraryEngine
    private lateinit var explorer: NativeExplorer
    private lateinit var vault: OndaVault
    private var folderShortcuts: FolderShortcuts? = null
    private var pendingExplorerTree: String? = null
    private var pendingExplorerPermission: String? = null
    private var pendingLibraryFolder: String? = null
    private var pendingMusicRequest: String? = null
    private var pendingMusicFlac = false
    private var pendingFolderRequest: String? = null
    private var pendingFolderFlac = false
    private var pendingDocumentsRequest: String? = null
    private var pendingDocumentsFlac = false
    private var pendingDocumentsVideos = false
    private var pendingSubtitleRequest: String? = null
    @Volatile private var videoPipAuto = false
    @Volatile private var pipWidth = 16
    @Volatile private var pipHeight = 9

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        musicDiscovery = AndroidMusicDiscovery(this) { message ->
            main.post { web?.evaluateJavascript("window.__ondaMusicDiscovery && window.__ondaMusicDiscovery(" + message.toString() + ")", null) }
        }
        libraryEngine = LibraryEngine(this, musicDiscovery) { message ->
            main.post { web?.evaluateJavascript("window.__ondaLibraryEvent && window.__ondaLibraryEvent(" + message.toString() + ")", null) }
        }
        explorer = NativeExplorer(this, musicDiscovery) { message ->
            main.post { web?.evaluateJavascript("window.__ondaExplorerEvent && window.__ondaExplorerEvent(" + message.toString() + ")", null) }
        }
        vault = OndaVault(this) { message ->
            main.post { web?.evaluateJavascript("window.__ondaVaultEvent && window.__ondaVaultEvent(" + message.toString() + ")", null) }
        }
        OndaVault.cleanTemporary(this)
        folderShortcuts = FolderShortcuts(this, object : FolderShortcuts.Listener {
            override fun event(value: JSONObject) {
                main.post { web?.evaluateJavascript("window.__ondaExplorerEvent && window.__ondaExplorerEvent(" + value.toString() + ")", null) }
            }
            override fun navigationReady() {
                main.post { web?.evaluateJavascript("window.__ondaFolderShortcut && window.__ondaFolderShortcut()", null) }
            }
        })
        folderShortcuts?.open(intent)
        active = WeakReference(this)
        openPlayerRequested = intent.getBooleanExtra(OndaWidgets.EXTRA_OPEN_PLAYER, false)
        ExternalOpen.cleanOldArt(this)
        handleExternal(intent)
        volumeControlStream = AudioManager.STREAM_MUSIC
        val rootView = FrameLayout(this)
        root = rootView
        val launchTheme = NativeSessionStore.theme(this)
        val launchColor = OndaTheme.background(launchTheme)
        rootView.setBackgroundColor(launchColor)
        WebViewPresentation.installInsets(rootView)
        val webView = WebView(this)
        web = webView
        WebViewPresentation.configure(webView, launchColor)
        fullscreenController = WebFullscreenController(rootView, webView)
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
        webView.addJavascriptInterface(Bridge(), "OndaAndroid")
        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                val uri = request.url
                if (uri.scheme != "https" || uri.host != "appassets.androidplatform.net") return blocked()
                val path = uri.path
                if (path == null || !path.startsWith("/assets/") || path.contains("..") || path.indexOf('\u0000') >= 0) return blocked()
                try {
                    val name = path.substring(8)
                    if (name.startsWith("www/native-media/")) {
                        val id = name.substring("www/native-media/".length)
                        if (!validId(id)) return blocked()
                        return NativeMediaStream.open(this@MainActivity, id, request.requestHeaders)
                    }
                    if (name.startsWith("www/native-video-thumb/")) {
                        val id = name.substring("www/native-video-thumb/".length).replaceFirst(Regex("\\.jpg$"), "")
                        if (!DeviceVideos.validId(id)) return blocked()
                        return DeviceVideos.thumb(this@MainActivity, id)
                    }
                    if (name.startsWith("www/native-thumb/")) {
                        val id = name.substring("www/native-thumb/".length).replaceFirst(Regex("\\.jpg$"), "")
                        if (!validId(id)) return blocked()
                        return NativeThumbs.open(this@MainActivity, id)
                    }
                    if (name.startsWith("www/native-audio-thumb/")) {
                        // Pattern.split mantém a semântica de String.split do Java.
                        val parts = java.util.regex.Pattern.compile("/").split(
                            name.substring("www/native-audio-thumb/".length).replaceFirst(Regex("\\.jpg$"), "")
                        )
                        if (parts.size != 2) return blocked()
                        return AudioArt.listThumb(this@MainActivity, parts[0], parts[1], uri.getQueryParameter("v"))
                    }
                    if (name.startsWith("www/native-art/")) {
                        val id = name.substring("www/native-art/".length).replaceFirst(Regex("\\.jpg$"), "")
                        if (!validId(id)) return blocked()
                        return AudioArt.open(this@MainActivity, id, uri.getQueryParameter("size"), uri.getQueryParameter("v"))
                    }
                    val headers = hashMapOf(
                        "Cache-Control" to "no-store",
                        "X-Content-Type-Options" to "nosniff",
                        "Content-Security-Policy" to "default-src 'self' blob: data:; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' blob: data:; media-src 'self' blob:; connect-src 'self' blob:; frame-src 'none'; object-src 'none'"
                    )
                    return WebResourceResponse(mime(name), "UTF-8", 200, "OK", headers, assets.open(name))
                } catch (error: IOException) {
                    return WebResourceResponse("text/plain", "UTF-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
                } catch (error: RuntimeException) {
                    return WebResourceResponse("text/plain", "UTF-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
                }
            }
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                !request.url.toString().startsWith(ORIGIN + "assets/www/")

            override fun onPageFinished(view: WebView, url: String) { publishState(PlaybackService.snapshot) }
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                val accepts = params.acceptTypes
                if (accepts.isEmpty() || accepts[0]?.startsWith("image/") != true) {
                    callback.onReceiveValue(null)
                    main.post { web?.evaluateJavascript("window.__ondaChooseNativeFiles && window.__ondaChooseNativeFiles()", null) }
                    return true
                }
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
                val picker = Intent(Intent.ACTION_OPEN_DOCUMENT)
                picker.addCategory(Intent.CATEGORY_OPENABLE)
                picker.type = "*/*"
                val types = params.acceptTypes
                if (types.isNotEmpty() && types[0]?.startsWith("image/") == true) {
                    picker.putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*"))
                } else {
                    picker.putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("audio/*", "application/ogg", "application/octet-stream"))
                }
                picker.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, params.mode == FileChooserParams.MODE_OPEN_MULTIPLE)
                picker.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
                try { startActivityForResult(picker, 41) }
                catch (e: ActivityNotFoundException) { callback.onReceiveValue(null); fileCallback = null }
                return true
            }
            override fun onShowCustomView(view: View, callback: CustomViewCallback) { fullscreenController?.show(view, callback) }
            override fun onHideCustomView() { hideFullscreen() }
        }
        rootView.addView(webView, FrameLayout.LayoutParams(-1, -1))
        setContentView(rootView)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { handleBack() }
        })
        composeHome = ComposeHomeHost(this, rootView, webView)
        nativeMini = NativeMiniHost(this, rootView, webView)
        webView.loadUrl(ORIGIN + "assets/www/index.html")
    }

    fun openNativeMusicSurface(queue: Boolean) {
        try {
            val options = JSONObject(nativePlayerOptions).put("queue", queue)
            Bridge().launchNativePlayer(NativeSessionStore.theme(this), nativePlayerOrigin, options.toString())
        } catch (ignored: Exception) { }
    }

    override fun onConfigurationChanged(config: Configuration) {
        super.onConfigurationChanged(config)
        root?.requestApplyInsets()
        web?.let {
            it.requestLayout()
            it.invalidate()
            it.evaluateJavascript("window.__ondaSystemTheme && window.__ondaSystemTheme('" + systemTheme(config) + "')", null)
        }
    }

    private fun hideFullscreen() { fullscreenController?.hide() }

    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        if (request == 81) {
            nativePlayerOpen = false
            web?.evaluateJavascript("window.__ondaNativePlayerResume?.();window.__ondaNativeLibraryChanged?.()", null)
            if (result == RESULT_OK && data != null) {
                val navigation = data.getStringExtra("player_navigation")
                val fileResult = data.getStringExtra("file_result")
                if (navigation != null && navigation.length < 20000) {
                    try { web?.evaluateJavascript("window.__ondaPlayerNavigation?.(" + JSONObject(navigation).toString() + ")", null) }
                    catch (ignored: JSONException) { }
                }
                if (fileResult != null && fileResult.length < 200000) {
                    try { web?.evaluateJavascript("window.__ondaFileManager?.(" + JSONObject(fileResult).toString() + ")", null) }
                    catch (ignored: JSONException) { }
                }
            }
            return
        }
        if (request == OndaMusicFileActivity.REQUEST) {
            val json = data?.getStringExtra(OndaMusicFileActivity.EXTRA_RESULT)
            if (result == RESULT_OK && json != null && json.length < 200000) {
                try {
                    val safe = JSONObject(json).toString()
                    main.post { web?.evaluateJavascript("window.__ondaFileManager && window.__ondaFileManager(" + safe + ")", null) }
                } catch (ignored: JSONException) { }
            }
            return
        }
        if (request == 62) {
            val id = pendingSubtitleRequest
            pendingSubtitleRequest = null
            if (id != null) readSubtitle(id, if (result == RESULT_OK) data?.data else null)
            return
        }
        if (request == 49) {
            val id = pendingExplorerTree
            pendingExplorerTree = null
            if (id == null) return
            val tree = data?.data
            if (result != RESULT_OK || data == null || tree == null) {
                explorer.error(id, "Seleção cancelada. Suas pastas foram mantidas.")
                return
            }
            try {
                if (!NativeMusicFiles.validTree(tree) || (data.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) == 0) throw SecurityException()
                contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (!NativeMusicFiles.hasTreePermission(this, tree) || !NativeMusicFiles.rememberTree(this, tree)) throw IOException()
                explorer.selectedTree(id, tree)
            } catch (e: Exception) { explorer.error(id, "O Android não autorizou esta pasta. Selecione uma pasta local permitida.") }
            return
        }
        if (request == 46) {
            val id = pendingLibraryFolder
            pendingLibraryFolder = null
            if (id == null) return
            val tree = data?.data
            if (result != RESULT_OK || data == null || tree == null) {
                libraryEngine.error(id, "Seleção cancelada. As pastas existentes foram mantidas.")
                return
            }
            try {
                if (!NativeMusicFiles.validTree(tree)) throw SecurityException()
                val read = data.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION
                if (read == 0) throw SecurityException()
                contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (!NativeMusicFiles.hasTreePermission(this, tree) || !NativeMusicFiles.rememberTree(this, tree)) throw IOException()
                libraryEngine.addFolder(id, tree)
            } catch (e: Exception) {
                libraryEngine.error(id, "Não foi possível manter a leitura desta pasta. Selecione uma pasta permitida pelo Android e autorize o acesso.")
            }
            return
        }
        if (request == 45) {
            val id = pendingDocumentsRequest
            val flac = pendingDocumentsFlac
            val videos = pendingDocumentsVideos
            pendingDocumentsRequest = null
            if (id == null) return
            if (result != RESULT_OK || data == null) {
                musicDiscovery.error(id, "cancelled", "Seleção cancelada. Sua biblioteca foi preservada.")
                return
            }
            val selected = LinkedHashSet<Uri>()
            val clip = data.clipData
            val single = data.data
            if (clip != null) for (i in 0 until clip.itemCount) selected.add(clip.getItemAt(i).uri)
            else if (single != null) selected.add(single)
            val readable = ArrayList<Uri>()
            var unavailable = 0
            for (uri in selected) {
                try {
                    val read = data.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION
                    if (read == 0 || uri.scheme != "content") throw SecurityException()
                    contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    if (!NativeMusicFiles.rememberDocument(this, uri)) throw IOException()
                    readable.add(uri)
                } catch (e: Exception) { unavailable++ }
            }
            if (readable.isEmpty()) {
                musicDiscovery.error(id, "document_permission", "Não foi possível manter acesso aos originais. Escolha arquivos locais no seletor do Android e permita a leitura.")
                return
            }
            musicDiscovery.selectedFiles(id, flac, videos, readable, unavailable)
            return
        }
        if (request == 44) {
            val id = pendingFolderRequest
            val flac = pendingFolderFlac
            pendingFolderRequest = null
            if (id == null) return
            val tree = data?.data
            if (result != RESULT_OK || data == null || tree == null) {
                musicDiscovery.error(id, "cancelled", "Seleção de pasta cancelada. Sua biblioteca foi preservada.")
                return
            }
            if (!NativeMusicFiles.validTree(tree)) {
                musicDiscovery.error(id, "scope", "Escolha Music, Download ou uma subpasta delas no cartão SD. A raiz do cartão e outras pastas ficam fora da identificação.")
                return
            }
            try {
                val read = data.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION
                if (read == 0) throw SecurityException()
                contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (!NativeMusicFiles.rememberTree(this, tree)) throw IOException()
                musicDiscovery.scanFolder(id, flac, tree)
            } catch (e: Exception) {
                musicDiscovery.error(id, "folder_permission", "Não foi possível manter o acesso à pasta. Escolha a pasta novamente e toque em Usar esta pasta.")
            }
            return
        }
        if (request != 41 || fileCallback == null) return
        val uris = ArrayList<Uri>()
        if (result == RESULT_OK && data != null) {
            val clip = data.clipData
            val single = data.data
            if (clip != null) for (i in 0 until clip.itemCount) uris.add(clip.getItemAt(i).uri)
            else if (single != null) uris.add(single)
        }
        // Só imagens escolhidas pelo usuário passam pelo input da WebView.
        fileCallback?.onReceiveValue(if (uris.isEmpty()) null else uris.toTypedArray())
        fileCallback = null
    }

    override fun onRequestPermissionsResult(request: Int, permissions: Array<out String>, grants: IntArray) {
        super.onRequestPermissionsResult(request, permissions, grants)
        if (request == 51) { notifyVideoPermission(DeviceVideos.permitted(this)); return }
        if (request == 50) {
            if (NativeMusicFiles.permitted(this)) libraryEngine.storageChanged()
            val id = pendingExplorerPermission
            pendingExplorerPermission = null
            if (id != null) explorer.roots(id)
            return
        }
        if (request != 43) return
        val id = pendingMusicRequest ?: return
        val flac = pendingMusicFlac
        pendingMusicRequest = null
        if (NativeMusicFiles.permitted(this) || NativeMusicFiles.readableTrees(this).isNotEmpty()) musicDiscovery.scan(id, flac)
        else musicDiscovery.error(id, "permission", "Permita o acesso a músicas e áudios para buscar em Music e Download, ou escolha os arquivos manualmente.")
    }

    private fun handleBack() {
        if (fullscreenController?.isShowing() == true) { hideFullscreen(); return }
        web?.evaluateJavascript("(()=>{if(window.__ondaMenuBack?.())return true;const d=document.querySelector('dialog[open]');if(d){d.close();return true;}if(window.__ondaQueueBack?.())return true;if(document.querySelector('#expanded-player.is-expanded')){document.querySelector('#back-to-library').click();return true;}return window.__ondaNavigateBack?.()||false;})()") { value ->
            if (value != "true") moveTaskToBack(true)
        }
    }

    private fun handleExternal(intent: Intent) {
        if (!ExternalOpen.viewable(intent) || intent.getBooleanExtra("onda_external_handled", false)) return
        intent.putExtra("onda_external_handled", true)
        val uri = intent.data
        val type = intent.type
        externalReader.execute {
            val json = try { ExternalOpen.open(applicationContext, uri, type).toString() }
            catch (e: Exception) { "{\"error\":\"Não foi possível abrir este arquivo. Ele pode não ser de áudio ou vídeo, ou o outro app não deu acesso.\"}" }
            pendingExternal = json
            main.post { web?.evaluateJavascript("window.__ondaExternalOpen && window.__ondaExternalOpen()", null) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleExternal(intent)
        folderShortcuts?.open(intent)
        if (intent.getBooleanExtra(OndaWidgets.EXTRA_OPEN_PLAYER, false)) {
            openPlayerRequested = true
            web?.evaluateJavascript("window.__ondaOpenPlayer && window.__ondaOpenPlayer()", null)
        }
    }

    @Suppress("DEPRECATION")
    private fun applyVideoMode(on: Boolean) {
        val window = window
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (!on) {
            val params = window.attributes
            params.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            window.attributes = params
            videoPipAuto = false
        }
        if (Build.VERSION.SDK_INT >= 30) {
            window.insetsController?.let { controller ->
                if (on) {
                    controller.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    controller.hide(WindowInsets.Type.systemBars())
                } else controller.show(WindowInsets.Type.systemBars())
            }
        } else {
            val flags = if (on) View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION else 0
            window.decorView.systemUiVisibility = flags
        }
        if (!on) requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_USER
    }

    private fun notifyVideoPermission(granted: Boolean) {
        main.post { web?.evaluateJavascript("window.__ondaVideoPermission && window.__ondaVideoPermission(" + granted + ")", null) }
    }

    private fun enterVideoPip(): Boolean {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return false
        var w = Math.max(1, pipWidth)
        var h = Math.max(1, pipHeight)
        val ratio = w.toDouble() / h
        if (ratio > 2.39) { w = 239; h = 100 }
        else if (ratio < 1 / 2.39) { w = 100; h = 239 }
        return try { enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(w, h)).build()) }
        catch (e: RuntimeException) { false }
    }

    override fun onUserLeaveHint() { super.onUserLeaveHint(); if (videoPipAuto) enterVideoPip() }

    override fun onPictureInPictureModeChanged(inPip: Boolean, config: Configuration) {
        super.onPictureInPictureModeChanged(inPip, config)
        web?.evaluateJavascript("window.__ondaPip && window.__ondaPip(" + inPip + ")", null)
    }

    private fun readSubtitle(request: String, uri: Uri?) {
        Thread {
            val message = JSONObject()
            try {
                message.put("requestId", request)
                if (uri == null) message.put("cancelled", true)
                else {
                    var name = uri.lastPathSegment
                    try {
                        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null).use { cursor ->
                            if (cursor != null && cursor.moveToFirst() && !cursor.isNull(0)) name = cursor.getString(0)
                        }
                    } catch (ignored: RuntimeException) { }
                    val out = ByteArrayOutputStream()
                    val buffer = ByteArray(16 * 1024)
                    contentResolver.openInputStream(uri).use { input ->
                        if (input == null) throw FileNotFoundException()
                        while (true) {
                            val n = input.read(buffer)
                            if (n == -1) break
                            out.write(buffer, 0, n)
                            if (out.size() > 1048576) throw IOException("too large")
                        }
                    }
                    message.put("name", name ?: "").put("text", out.toString("UTF-8"))
                }
            } catch (e: Exception) {
                try { message.put("error", true) } catch (ignored: JSONException) { }
            }
            main.post { web?.evaluateJavascript("window.__ondaSubtitle && window.__ondaSubtitle(" + message.toString() + ")", null) }
        }.start()
    }

    override fun onPause() {
        visible = false
        if (::libraryEngine.isInitialized) libraryEngine.setActive(false)
        PlaybackService.audioLabSpectrumTap()?.lease(false)
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        visible = true
        if (::libraryEngine.isInitialized) libraryEngine.setActive(true)
        web?.onResume()
        publishState(PlaybackService.snapshot)
        web?.evaluateJavascript("window.__ondaLibraryResume && window.__ondaLibraryResume()", null)
    }

    override fun onDestroy() {
        composeHome?.destroy()
        nativeMini?.destroy()
        externalReader.shutdownNow()
        folderShortcuts?.close()
        if (::libraryEngine.isInitialized) libraryEngine.close()
        if (::explorer.isInitialized) explorer.close()
        if (::vault.isInitialized) vault.close()
        if (::musicDiscovery.isInitialized) musicDiscovery.close()
        if (active.get() === this) active.clear()
        fileCallback?.onReceiveValue(null)
        hideFullscreen()
        web?.let { it.removeJavascriptInterface("OndaAndroid"); it.destroy() }
        web = null
        super.onDestroy()
    }

    private inner class Bridge {
        @JavascriptInterface
        fun nativePlayerChromeAvailable(): Boolean = nativeMini != null

        @JavascriptInterface
        fun nativePlayerChrome(raw: String) {
            nativeMini?.update(raw)
            try {
                val value = JSONObject(raw)
                nativePlayerOrigin = value.optString("origin", "Onda Player")
                nativePlayerOptions = value.optJSONObject("options")?.toString() ?: "{}"
            } catch (ignored: Exception) { }
        }

        @JavascriptInterface
        fun nativePlayerSelection(raw: String?) {
            if (raw != null && raw.length < 200000) {
                try { NativePlayerSession.get(this@MainActivity).select(JSONObject(raw)) }
                catch (ignored: Exception) { }
            }
        }

        @JavascriptInterface
        fun playerLibrary(operation: String, payload: String?): String =
            PlayerLibraryStore.get(this@MainActivity).command(operation, payload ?: "{}")

        @JavascriptInterface
        fun composeHomeAvailable(): Boolean = composeHome != null

        @JavascriptInterface
        fun composeHomeUpdate(json: String) { composeHome?.update(json) }

        @JavascriptInterface
        fun systemTheme(): String = MainActivity.systemTheme(resources.configuration)

        @JavascriptInterface
        fun setAppearance(theme: String) {
            main.post {
                if (NativeSessionStore.setTheme(this@MainActivity, theme)) OndaWidgets.updateAll(this@MainActivity)
                WebViewPresentation.applyTheme(window, root, web, theme)
            }
        }

        @JavascriptInterface @Synchronized
        fun consumeExternalOpen(): String {
            val value = pendingExternal
            pendingExternal = null
            return value ?: ""
        }

        @JavascriptInterface
        fun videoMode(on: Boolean) { main.post { applyVideoMode(on) } }

        @JavascriptInterface
        fun videoOrientation(mode: String?) {
            main.post {
                requestedOrientation = when (mode) {
                    "landscape" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    "portrait" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                    else -> ActivityInfo.SCREEN_ORIENTATION_USER
                }
            }
        }

        @JavascriptInterface @Synchronized
        fun consumeOpenPlayer(): Boolean {
            val requested = openPlayerRequested
            openPlayerRequested = false
            return requested
        }

        @JavascriptInterface
        fun requestWidget(kind: String?): Boolean {
            if (kind != "compact" && kind != "large") return false
            val manager = AppWidgetManager.getInstance(this@MainActivity)
            if (!manager.isRequestPinAppWidgetSupported) return false
            return try {
                manager.requestPinAppWidget(
                    ComponentName(this@MainActivity, if (kind == "compact") OndaCompactWidgetProvider::class.java else OndaWidgetProvider::class.java),
                    null, null
                )
            } catch (e: RuntimeException) { false }
        }

        @JavascriptInterface
        fun version(): String = "1.0.3"

        @JavascriptInterface
        fun playbackDiagnostics(): String = PlaybackService.playbackDiagnostics(this@MainActivity)

        @JavascriptInterface
        fun openPlaybackDiagnostics(theme: String): Boolean = OndaPlaybackDiagnosticsActivity.open(this@MainActivity, theme)

        @JavascriptInterface
        fun openMusicFile(track: String, theme: String): Boolean = OndaMusicFileActivity.open(this@MainActivity, track, theme)

        /** Chamado somente após a confirmação de exclusão na WebView. */
        @JavascriptInterface
        fun deleteMusicFile(track: String, theme: String): Boolean = OndaMusicFileActivity.deleteFromMenu(this@MainActivity, track, theme)

        @JavascriptInterface
        fun deviceInfo(): String = DeviceInfoSnapshot.read(this@MainActivity)

        @JavascriptInterface
        fun openDeviceInfo(theme: String, trackCount: Int): Boolean =
            DeviceInfoNavigator.open(this@MainActivity, theme, trackCount, deviceInfo())

        @JavascriptInterface
        fun deviceVideos(): String = DeviceVideos.list(this@MainActivity).toString()

        @JavascriptInterface
        fun openDeviceVideo(mediaId: String): String = DeviceVideos.register(this@MainActivity, mediaId) ?: ""

        @JavascriptInterface
        fun requestVideoPermission() {
            main.post {
                if (DeviceVideos.permitted(this@MainActivity)) notifyVideoPermission(true)
                else requestPermissions(arrayOf(DeviceVideos.permission()), 51)
            }
        }

        @JavascriptInterface
        fun videoPip(auto: Boolean, width: Int, height: Int) {
            videoPipAuto = auto
            if (width > 0 && height > 0) { pipWidth = width; pipHeight = height }
        }

        @JavascriptInterface
        fun enterPip() { main.post { enterVideoPip() } }

        @JavascriptInterface
        fun screenBrightness(): Float {
            val value = window.attributes.screenBrightness
            if (value >= 0) return value
            return try { Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f }
            catch (e: Settings.SettingNotFoundException) { .5f }
        }

        @JavascriptInterface
        fun setScreenBrightness(level: Float) {
            main.post {
                val params = window.attributes
                params.screenBrightness = if (level < 0) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE else Math.max(.02f, Math.min(1f, level))
                window.attributes = params
            }
        }

        @JavascriptInterface
        fun mediaVolume(): Float {
            val audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager? ?: return 0f
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            return if (max > 0) audio.getStreamVolume(AudioManager.STREAM_MUSIC) / max.toFloat() else 0f
        }

        @JavascriptInterface
        fun setMediaVolume(level: Float) {
            val audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager? ?: return
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(Math.max(0f, Math.min(1f, level)) * max), 0)
        }

        @JavascriptInterface
        fun chooseSubtitle(request: String?) {
            if (request == null || !validId(request)) return
            main.post {
                pendingSubtitleRequest = request
                val picker = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                try { startActivityForResult(picker, 62) }
                catch (e: ActivityNotFoundException) { pendingSubtitleRequest = null; readSubtitle(request, null) }
            }
        }

        @JavascriptInterface
        fun openLink(which: String?): Boolean {
            val url = when (which) {
                "repo" -> "https://github.com/ionatasr0/onda-player"
                "issues" -> "https://github.com/ionatasr0/onda-player/issues"
                else -> return false
            }
            main.post {
                try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                catch (ignored: ActivityNotFoundException) { }
            }
            return true
        }

        @JavascriptInterface
        fun copyText(text: String?): Boolean {
            if (text == null || text.isEmpty() || text.length > 4000) return false
            main.post {
                val clip = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager?
                clip?.setPrimaryClip(ClipData.newPlainText("Onda", text))
            }
            return true
        }

        @JavascriptInterface
        fun composePlayerAvailable(): Boolean = true

        @JavascriptInterface
        fun openNativePlayer(theme: String, origin: String?): Boolean = launchNativePlayer(theme, origin, "{}")

        @JavascriptInterface
        fun openComposePlayer(theme: String, origin: String?, options: String?): Boolean {
            if (!composePlayerAvailable()) return false
            return launchNativePlayer(theme, origin, options)
        }

        // Visível para a Activity externa; Bridge continua privada e este método não é exposto ao JS.
        @Synchronized
        fun launchNativePlayer(theme: String, origin: String?, options: String?): Boolean {
            if (nativePlayerOpen) return true
            val prefs = try { JSONObject(if (options != null && options.length < 200000) options else "{}") }
            catch (e: JSONException) { return false }
            nativePlayerOpen = true
            main.post {
                try {
                    startActivityForResult(
                        Intent(this@MainActivity, OndaPlayerActivity::class.java)
                            .putExtra("theme", OndaTheme.clean(theme))
                            .putExtra("motion", prefs.optBoolean("motion", true))
                            .putExtra("coverStyle", prefs.optString("coverStyle", "cover"))
                            .putExtra("queue", prefs.optBoolean("queue"))
                            .putExtra("background", prefs.optString("background", "dynamic"))
                            .putExtra("track", prefs.optJSONObject("track")?.toString() ?: "{}")
                            .putExtra("origin", origin?.substring(0, Math.min(origin.length, 120)) ?: "Onda Player"),
                        81
                    )
                } catch (e: ActivityNotFoundException) {
                    nativePlayerOpen = false
                    web?.evaluateJavascript("window.__ondaComposePlayerFailed?.()", null)
                } catch (e: SecurityException) {
                    nativePlayerOpen = false
                    web?.evaluateJavascript("window.__ondaComposePlayerFailed?.()", null)
                }
            }
            return true
        }

        @JavascriptInterface
        fun listeningHistory(): String = NativeSessionStore.listeningHistory(this@MainActivity).toString()

        @JavascriptInterface
        fun inspectMusicFormats(requestId: String?, ids: String?) {
            if (requestId != null && validId(requestId) && ids != null && ids.length < 1000000) musicDiscovery.inspectFormats(requestId, ids)
        }

        @JavascriptInterface
        fun audioLabSettings(): String = PlaybackService.audioLabSnapshot(this@MainActivity)

        @JavascriptInterface
        fun audioLabPresets(operation: String, payload: String): String = DspPresetStore.command(this@MainActivity, operation, payload)

        @JavascriptInterface
        fun audioLabSpectrum(enabled: Boolean): String {
            val tap = PlaybackService.audioLabSpectrumTap() ?: return "null"
            tap.lease(enabled && visible)
            if (!enabled || !visible) return "null"
            val window = tap.latest() ?: return "null"
            return try {
                val samples = JSONArray()
                for (sample in window.samples) samples.put(sample.toInt())
                JSONObject().put("rate", window.rate).put("frame", window.frame).put("samples", samples).toString()
            } catch (ignored: JSONException) { "null" }
        }

        @JavascriptInterface
        fun equalizerSettings(): String = NativeEqualizer.snapshot(this@MainActivity)

        @JavascriptInterface
        fun consumeNativeModes(): String {
            val queue = if (PlaybackService.instance != null) PlaybackService.queueSnapshot else NativeSessionStore.read(this@MainActivity).queue.toString()
            return NativeModeStore.consume(this@MainActivity, queue)
        }

        @JavascriptInterface
        fun pendingSleep(): String {
            if (PlaybackService.instance != null) return "null"
            val deadline = PlaybackService.pendingSleepDeadline
            try {
                if (deadline > 0) return JSONObject().put("mode", "time")
                    .put("remaining", PlayerModesPolicy.remainingSeconds(SystemClock.elapsedRealtime(), deadline)).toString()
                if (PlaybackService.pendingSleepAfterTrack) return JSONObject().put("mode", "track").toString()
            } catch (ignored: JSONException) { }
            return "null"
        }

        @JavascriptInterface
        fun resolveFolders(request: String?, idsJson: String?) {
            if (request == null || !validId(request) || idsJson == null || idsJson.length > 400_000) return
            Thread({
                val folders = try { NativeFolders.resolve(this@MainActivity, JSONArray(idsJson)) }
                catch (e: Exception) { JSONObject() }
                val message = try { JSONObject().put("requestId", request).put("folders", folders).toString() }
                catch (e: Exception) { return@Thread }
                main.post { web?.evaluateJavascript("window.__ondaFolders && window.__ondaFolders(" + message + ")", null) }
            }, "onda-folders").start()
        }

        @JavascriptInterface
        fun playbackSpeed(): Double = PlaybackService.speed(this@MainActivity).toDouble()

        @JavascriptInterface
        fun audioExtras(): String = try {
            JSONObject().put("boost", PlaybackService.boost(this@MainActivity))
                .put("fade", PlaybackService.fadeEnabled(this@MainActivity))
                .put("fadeMs", PlaybackService.fadeMs(this@MainActivity)).toString()
        } catch (e: Exception) { "{}" }

        @JavascriptInterface
        fun snapshot(): String {
            if (PlaybackService.instance == null) return NativeSessionStore.snapshot(this@MainActivity)
            return try { JSONObject(PlaybackService.snapshot).put("queue", JSONArray(PlaybackService.queueSnapshot)).toString() }
            catch (e: Exception) { "{}" }
        }

        @JavascriptInterface
        fun consumeExplorerFolder(): String = folderShortcuts?.consume() ?: ""

        @JavascriptInterface
        fun explorerPinShortcut(request: String?, item: String?) {
            if (request != null && validId(request) && item != null && item.length < 65536) folderShortcuts?.pin(request, item)
        }

        @JavascriptInterface
        fun explorerReconnectShortcut(request: String?, id: String?, item: String?) {
            if (request != null && validId(request) && id != null && id.length < 80 && item != null && item.length < 65536) folderShortcuts?.reconnect(request, id, item)
        }

        @JavascriptInterface
        fun explorerRoots(request: String?) { if (request != null && validId(request)) explorer.roots(request) }

        @JavascriptInterface
        fun explorerReleasePreview(json: String?) {
            if (json == null || json.length > 100000) return
            try {
                val queued = HashSet<String>()
                val live = JSONArray(PlaybackService.queueSnapshot)
                for (i in 0 until live.length()) {
                    val item = live.optJSONObject(i)
                    if (item != null) queued.add(item.optString("id"))
                }
                val ids = JSONArray(json)
                for (i in 0 until ids.length()) {
                    val id = ids.optString(i)
                    if (!queued.contains(id)) ExternalOpen.release(id)
                }
            } catch (ignored: Exception) { }
        }

        @JavascriptInterface
        fun explorerAck(request: String) { explorer.acknowledgeList(request) }

        @JavascriptInterface
        fun explorerCancelList(request: String) { explorer.cancelList(request) }

        @JavascriptInterface
        fun explorerSavedFolders(request: String?, action: String, item: String?) {
            if (request != null && validId(request) && item != null && item.length < 65536) explorer.savedFolders(request, action, item)
        }

        @JavascriptInterface
        fun explorerList(request: String?, location: String?) {
            if (request != null && validId(request) && location != null && location.length < 16384) explorer.list(request, location)
        }

        @JavascriptInterface
        fun explorerImport(request: String?, nodes: String?, recursive: Boolean, flac: Boolean) {
            if (request == null || !validId(request)) return
            if (nodes == null || nodes.length >= 2000000) {
                explorer.error(request, "Seleção muito grande. Importe a pasta ou divida os arquivos em lotes menores.")
                return
            }
            explorer.importNodes(request, nodes, recursive, flac)
        }

        @JavascriptInterface
        fun explorerAddQuick(request: String?, nodes: String?, recursive: Boolean, flac: Boolean) {
            if (request == null || !validId(request)) return
            if (nodes == null || nodes.length >= 2000000) {
                explorer.error(request, "Seleção muito grande. Adicione a pasta ou divida os arquivos em lotes menores.")
                return
            }
            explorer.addQuick(request, nodes, recursive, flac)
        }

        @JavascriptInterface
        fun explorerValidate(request: String?, ids: String?) {
            if (request != null && validId(request) && ids != null && ids.length < 1000000) explorer.validate(request, ids)
        }

        @JavascriptInterface
        fun explorerLink(target: String?, candidate: String?, hash: String?): Boolean {
            if (target == null || candidate == null || !validId(target) || !validId(candidate) || hash == null) return false
            val r = NativeMusicFiles.record(this@MainActivity, candidate) ?: return false
            if (hash != r.optString("contentHash") || NativeMusicFiles.checkedUri(this@MainActivity, r) == null) return false
            val old = NativeMusicFiles.record(this@MainActivity, target)
            if (target != candidate && (old == null || hash != old.optString("contentHash"))) return false
            return try { r.put("id", target); NativeMusicFiles.register(this@MainActivity, r) }
            catch (e: Exception) { false }
        }

        @JavascriptInterface
        fun explorerPlaybackStart(token: String?) { if (token != null && token.length <= 68) ExplorerPlaybackTrace.begin(token) }

        @JavascriptInterface
        fun explorerPreviewTimed(request: String?, nodes: String?, token: String?) {
            if (request != null && validId(request) && nodes != null && nodes.length < 4000000) explorer.preview(request, nodes, token ?: "")
        }

        @JavascriptInterface
        fun explorerPreview(request: String?, nodes: String?) {
            if (request != null && validId(request) && nodes != null && nodes.length < 4000000) explorer.preview(request, nodes)
        }

        @JavascriptInterface
        fun explorerCancel() { explorer.cancel() }

        @JavascriptInterface
        fun explorerPermission(request: String?) {
            if (request == null || !validId(request)) return
            main.post {
                if (NativeMusicFiles.permitted(this@MainActivity)) { explorer.roots(request); return@post }
                if (pendingExplorerPermission != null) { explorer.error(request, "Conclua o pedido de permissão anterior."); return@post }
                pendingExplorerPermission = request
                requestPermissions(arrayOf(NativeMusicFiles.permission()), 50)
            }
        }

        @JavascriptInterface
        fun explorerChooseTree(request: String?) {
            if (request == null || !validId(request)) return
            main.post {
                if (pendingExplorerTree != null) { explorer.error(request, "Conclua a seleção anterior."); return@post }
                pendingExplorerTree = request
                val picker = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                picker.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION)
                picker.putExtra(Intent.EXTRA_LOCAL_ONLY, true)
                try { startActivityForResult(picker, 49) }
                catch (e: ActivityNotFoundException) { pendingExplorerTree = null; explorer.error(request, "Seletor de pastas indisponível neste Android.") }
            }
        }

        @JavascriptInterface
        fun configureCatalogDiscovery(enabled: Boolean) { libraryEngine.configureDiscovery(enabled) }

        @JavascriptInterface
        fun acknowledgeLibraryChanges(sequence: String) {
            try {
                val range = sequence.split(":", limit = 2)
                if (range.size == 2) libraryEngine.ack(java.lang.Long.parseLong(range[0]), java.lang.Long.parseLong(range[1]))
            } catch (ignored: NumberFormatException) { }
        }

        @JavascriptInterface
        fun libraryStatus(request: String?) { if (request != null && validId(request)) libraryEngine.status(request) }

        @JavascriptInterface
        fun syncLibrary(request: String?, force: Boolean, launch: Boolean) {
            if (request != null && validId(request)) libraryEngine.sync(request, force, launch)
        }

        @JavascriptInterface
        fun configureLibrary(request: String?, automatic: Boolean, recursive: Boolean) {
            if (request != null && validId(request)) libraryEngine.configure(request, automatic, recursive)
        }

        @JavascriptInterface
        fun removeLibraryFolder(request: String?, uri: String?) {
            if (request != null && validId(request) && uri != null && uri.length < 8192) libraryEngine.removeFolder(request, uri)
        }

        @JavascriptInterface
        fun cancelLibrarySync() { libraryEngine.cancel() }

        @JavascriptInterface
        fun addLibraryFolder(request: String?) {
            if (request == null || !validId(request)) return
            main.post {
                if (pendingLibraryFolder != null) { libraryEngine.error(request, "Conclua a seleção de pasta anterior."); return@post }
                pendingLibraryFolder = request
                val picker = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                picker.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION)
                picker.putExtra(Intent.EXTRA_LOCAL_ONLY, true)
                try { startActivityForResult(picker, 46) }
                catch (e: ActivityNotFoundException) { pendingLibraryFolder = null; libraryEngine.error(request, "O seletor nativo de pastas não está disponível neste Android.") }
            }
        }

        @JavascriptInterface
        fun musicPermitted(): Boolean = NativeMusicFiles.permitted(this@MainActivity)

        @JavascriptInterface
        fun libraryScope(): String = if (NativeMusicFiles.wholeDevice(this@MainActivity)) "device" else "folders"

        @JavascriptInterface
        fun setLibraryScope(scope: String): Boolean {
            val changed = libraryScope() != scope
            val saved = NativeMusicFiles.setScope(this@MainActivity, scope)
            if (saved && changed) libraryEngine.storageChanged()
            return saved
        }

        @JavascriptInterface
        fun scanMusic(requestId: String?, flacOnly: Boolean) {
            if (requestId == null || !validId(requestId)) return
            main.post {
                if (NativeMusicFiles.permitted(this@MainActivity) || NativeMusicFiles.readableTrees(this@MainActivity).isNotEmpty()) {
                    musicDiscovery.scan(requestId, flacOnly)
                    return@post
                }
                if (pendingMusicRequest != null) { musicDiscovery.error(requestId, "busy", "Conclua o pedido de permissão anterior."); return@post }
                pendingMusicRequest = requestId
                pendingMusicFlac = flacOnly
                requestPermissions(arrayOf(NativeMusicFiles.permission()), 43)
            }
        }

        @JavascriptInterface
        fun scanMusicFolder(requestId: String?, flacOnly: Boolean) {
            if (requestId == null || !validId(requestId)) return
            main.post {
                if (pendingFolderRequest != null) { musicDiscovery.error(requestId, "busy", "Conclua a seleção de pasta anterior."); return@post }
                pendingFolderRequest = requestId
                pendingFolderFlac = flacOnly
                val picker = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                picker.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION)
                val initial = MusicStorage.initialSdMusic(this@MainActivity)
                if (initial != null) picker.putExtra(DocumentsContract.EXTRA_INITIAL_URI, initial)
                try { startActivityForResult(picker, 44) }
                catch (e: ActivityNotFoundException) { pendingFolderRequest = null; musicDiscovery.error(requestId, "picker_unavailable", "O seletor de pastas não está disponível. Use Escolher arquivos.") }
            }
        }

        @JavascriptInterface
        fun pickMusicFiles(requestId: String?, flacOnly: Boolean, videos: Boolean) {
            if (requestId == null || !validId(requestId)) return
            main.post {
                if (pendingDocumentsRequest != null) { musicDiscovery.error(requestId, "busy", "Conclua a seleção anterior."); return@post }
                val onlyVideos = videos && !flacOnly
                pendingDocumentsRequest = requestId
                pendingDocumentsFlac = flacOnly
                pendingDocumentsVideos = onlyVideos
                val picker = Intent(Intent.ACTION_OPEN_DOCUMENT)
                picker.addCategory(Intent.CATEGORY_OPENABLE)
                picker.type = "*/*"
                // A assinatura do arquivo aplica o filtro FLAC após a seleção.
                picker.putExtra(Intent.EXTRA_MIME_TYPES, if (onlyVideos) arrayOf("video/*") else arrayOf("audio/*", "application/ogg", "application/octet-stream"))
                picker.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                picker.putExtra(Intent.EXTRA_LOCAL_ONLY, true)
                picker.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
                try { startActivityForResult(picker, 45) }
                catch (e: ActivityNotFoundException) { pendingDocumentsRequest = null; musicDiscovery.error(requestId, "picker_unavailable", "O seletor de arquivos do Android não está disponível.") }
            }
        }

        @JavascriptInterface
        fun cancelMusicScan(requestId: String?) {
            if (requestId == null || !validId(requestId)) return
            musicDiscovery.cancel(requestId)
            main.post {
                musicDiscovery.cancel(requestId)
                if (requestId == pendingMusicRequest) pendingMusicRequest = null
                if (requestId == pendingFolderRequest) pendingFolderRequest = null
                if (requestId == pendingDocumentsRequest) pendingDocumentsRequest = null
            }
        }

        @JavascriptInterface
        fun resolveMusic(requestId: String?, tokens: String?) {
            if (requestId != null && validId(requestId) && tokens != null && tokens.length < 2000000) musicDiscovery.resolve(requestId, tokens)
        }

        @JavascriptInterface
        fun hasTrack(id: String?): Boolean = hasPlayableTrack(this@MainActivity, id)

        @JavascriptInterface
        fun commitLinkedTrack(id: String?): Boolean {
            if (id == null || !validId(id) || !NativeMusicFiles.commitLink(this@MainActivity, id)) return false
            main.post {
                val service = PlaybackService.instance
                if (service == null || !service.usesLegacySource(id)) NativeMusicFiles.cleanupCommitted(this@MainActivity, id)
            }
            return true
        }

        @JavascriptInterface
        fun storageReport(): String = try {
            var bytes = 0L
            var count = 0
            val ids = JSONArray()
            val folder = File(filesDir, "music")
            val files = folder.listFiles()
            if (files != null) {
                for (file in files) {
                    if (file.isFile) {
                        bytes += file.length()
                        count++
                        val name = file.name
                        if (name.endsWith(".media")) ids.put(name.substring(0, name.length - 6))
                    }
                }
            }
            JSONObject().put("legacyFiles", count).put("legacyBytes", bytes).put("legacyIds", ids).toString()
        } catch (e: Exception) { "{}" }

        @JavascriptInterface
        fun removeTrack(id: String?) {
            if (id == null || !validId(id)) return
            NativeMusicFiles.forget(this@MainActivity, id)
            musicFile(this@MainActivity, id).delete()
            artFile(this@MainActivity, id).delete()
            OndaVault.forget(this@MainActivity, id)
        }

        @JavascriptInterface
        fun listeningStats(period: String?): String = ListeningStats.get(this@MainActivity).report(period ?: "month").toString()

        @JavascriptInterface
        fun clearListeningStats(): Boolean { ListeningStats.get(this@MainActivity).clear(this@MainActivity); return true }

        @JavascriptInterface
        fun vaultReport(): String = OndaVault.report(this@MainActivity).toString()

        @JavascriptInterface
        fun vaultSave(request: String?, tracks: String?) {
            if (request == null || !validId(request) || tracks == null || tracks.length > 4000000) return
            try { vault.save(request, JSONArray(tracks)) } catch (e: JSONException) { }
        }

        @JavascriptInterface
        fun vaultCancel() { vault.cancel() }

        @JavascriptInterface
        fun vaultRemove(ids: String?): String = try {
            OndaVault.remove(this@MainActivity, JSONArray(ids ?: "[]")).toString()
        } catch (e: JSONException) { OndaVault.report(this@MainActivity).toString() }

        @JavascriptInterface
        fun saveArtwork(id: String?, encoded: String?) {
            if (id == null || !validId(id) || encoded == null || encoded.length > 1000000) return
            try {
                val file = artFile(this@MainActivity, id)
                file.parentFile?.mkdirs()
                FileOutputStream(file).use { out -> out.write(Base64.decode(encoded, Base64.DEFAULT)) }
            } catch (ignored: Exception) { }
        }

        @JavascriptInterface
        fun command(json: String?) {
            if (json == null) return
            try {
                if (json.contains("\"explorerTrace\"")) {
                    val trace = JSONObject(json)
                    if (trace.optString("action") == "play") ExplorerPlaybackTrace.command(trace.optString("explorerTrace"), trace.optDouble("webTapToCommandMs", Double.NaN))
                }
            } catch (ignored: JSONException) { }
            main.post {
                try {
                    val data = JSONObject(json)
                    val action = data.optString("action")
                    if (action == "audioLab" && json.length > 16384) return@post
                    if (action == "audioLab") {
                        val service = PlaybackService.instance
                        if (service != null) service.handle(data)
                        else {
                            try {
                                DspConfigStore.command(this@MainActivity, data)
                                publishAudioLab(PlaybackService.audioLabSnapshot(this@MainActivity))
                            } catch (e: IllegalArgumentException) {
                                publishAudioLab(DspConfigStore.errorSnapshot(this@MainActivity, null, e.message))
                            }
                        }
                    } else if (action == "equalizer") {
                        NativeEqualizer.save(this@MainActivity, data.optJSONObject("settings"))
                        val service = PlaybackService.instance
                        if (service != null) service.handle(data)
                        else publishEqualizer(NativeEqualizer.snapshot(this@MainActivity))
                    } else if (action == "play") {
                        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 42)
                        }
                        val service = PlaybackService.instance
                        if (service != null) service.handle(data)
                        else startForegroundService(PlaybackIntents.command(this@MainActivity, "play").putExtra("payload", json))
                    } else {
                        val service = PlaybackService.instance
                        if (service != null) service.handle(data)
                        else when (action) {
                            "video" -> { NativeSessionStore.selectVideo(this@MainActivity, data); OndaWidgets.updateAll(this@MainActivity) }
                            "normalize" -> PlaybackService.setNormalization(this@MainActivity, data.optBoolean("enabled", true))
                            "speed" -> PlaybackService.setSpeed(this@MainActivity, data.optDouble("value", 1.0).toFloat())
                            "boost" -> PlaybackService.setBoost(this@MainActivity, data.optDouble("value", 1.0).toFloat())
                            "fade" -> PlaybackService.setFade(this@MainActivity, data.optBoolean("enabled", false), data.optLong("ms", FadePolicy.DEFAULT_MS))
                            "hires" -> AudioPreferences.setHiRes(this@MainActivity, data.optBoolean("enabled", false))
                            "sleep" -> {
                                val mode = data.optString("mode")
                                PlaybackService.pendingSleepAfterTrack = mode == "track"
                                PlaybackService.pendingSleepDeadline = if (mode == "time") PlayerModesPolicy.deadline(SystemClock.elapsedRealtime(), data.optLong("minutes")) else 0L
                            }
                        }
                    }
                } catch (ignored: Exception) { }
            }
        }
    }
}
