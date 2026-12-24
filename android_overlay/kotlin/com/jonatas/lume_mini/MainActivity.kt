package com.jonatas.lume_mini

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.interbus.ondaplayer.data.HomeSort
import com.interbus.ondaplayer.data.HomeView
import com.interbus.ondaplayer.data.LibraryRepository
import com.interbus.ondaplayer.data.LibraryState
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.data.ThemeChoice
import com.interbus.ondaplayer.data.UserStore
import com.interbus.ondaplayer.playback.OutputRoute
import com.interbus.ondaplayer.playback.Playback
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A ponte entre o Flutter e o Android: músicas, capas, detalhes do arquivo e saída de som. */
class MainActivity : FlutterActivity() {
    // Prioridade baixa: carregar capa nunca passa na frente do som.
    private val worker = Executors.newFixedThreadPool(2) { job ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            job.run()
        }, "lume-capas")
    }
    private val prefs by lazy { getSharedPreferences("lume_mini", MODE_PRIVATE) }
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var bridge: PlayerBridge? = null
    private var lyrics: LyricsBridge? = null
    private var labs: LabsBridge? = null
    private var playlists: PlaylistsBridge? = null
    private var edits: EditBridge? = null
    private var pending: MethodChannel.Result? = null
    private var mover: FileMover? = null
    private var channel: MethodChannel? = null
    /** "Abrir no Lume" na janelinha: a tela sobe o player assim que puder. */
    private var openPlayer = false

    override fun onCreate(savedInstanceState: Bundle?) {
        BlackBox.install(applicationContext)
        OndaSettings.init(this)
        UserStore.init(this)
        OutputRoute.init(this)
        super.onCreate(savedInstanceState)
        // Sem isto, ao esconder a barra de status o Android encolhe a janela e deixa uma faixa preta na câmera.
        if (Build.VERSION.SDK_INT >= 28) {
            window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
        }
        openPlayer = savedInstanceState == null && intent.getBooleanExtra(OPEN_PLAYER, false)
        // Pede a taxa mais alta da tela, na mesma resolução.
        val mode = window.decorView.display?.mode ?: @Suppress("DEPRECATION") windowManager.defaultDisplay.mode
        @Suppress("DEPRECATION")
        val best = windowManager.defaultDisplay.supportedModes
            .filter { it.physicalWidth == mode.physicalWidth && it.physicalHeight == mode.physicalHeight }
            .maxByOrNull { it.refreshRate }
        if (best != null) window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(OPEN_PLAYER, false)) channel?.invokeMethod("openPlayer", null)
    }

    override fun onStart() {
        super.onStart()
        // Abriu o Lume com a janelinha tocando em outro app: ela sai e a fila de antes volta.
        FloatingActivity.dismiss()
    }

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        bridge = PlayerBridge(applicationContext, flutterEngine.dartExecutor.binaryMessenger)
        lyrics = LyricsBridge(this, flutterEngine.dartExecutor.binaryMessenger)
        labs = LabsBridge(applicationContext, flutterEngine.dartExecutor.binaryMessenger)
        playlists = PlaylistsBridge(this, flutterEngine.dartExecutor.binaryMessenger)
        edits = EditBridge(this, flutterEngine.dartExecutor.binaryMessenger)
        val files = FileMover(this, worker).also { mover = it }
        val library = MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "lume/library").also { channel = it }
        library.setMethodCallHandler { call, result ->
            when (call.method) {
                "wantsPlayer" -> {
                    result.success(openPlayer)
                    openPlayer = false
                }
                "places" -> background(result) { files.places(call.argument<Number>("id")!!.toLong()) }
                "moveFile" -> files.move(call.argument<Number>("id")!!.toLong(), call.argument<String>("to")!!, result)
                "copyFile" -> files.copy(call.argument<Number>("id")!!.toLong(), call.argument<String>("to")!!, result)
                "deleteFile" -> files.delete(call.argument<Number>("id")!!.toLong(), result)
                "undoCopy" -> files.undoCopy(call.argument<Number>("id")!!.toLong(), result)
                "permission" -> askPermission(result)
                "songs" -> songs(result)
                "art" -> {
                    val id = call.argument<Number>("id")!!.toLong()
                    val px = call.argument<Int>("px")!!
                    val modified = call.argument<Number>("modified")?.toLong() ?: 0L
                    background(result) { artBytes(id, px, modified) }
                }
                "backdrop" -> {
                    val id = call.argument<Number>("id")!!.toLong()
                    val file = call.argument<String>("file")
                    background(result) { Backdrop.of(this, id, file) }
                }
                "mosaic" -> {
                    val ids = call.argument<LongArray>("ids")!!
                    // Pequeno, para as listas, fica guardado; grande, só no alto da tela.
                    when (val px = call.argument<Int>("px")) {
                        null -> background(result) { Shelves.mosaic(this, ids)?.let(::jpeg) }
                        else -> background(result) {
                            val name = MessageDigest.getInstance("SHA-1").digest(call.argument<String>("key")!!.toByteArray()).joinToString("") { "%02x".format(it) }
                            kept("x_${name}_$px") { Shelves.mosaic(this, ids, px / 2) }
                        }
                    }
                }
                "fileDetails" -> track(call).let { t -> background(result) { t?.let { FileFacts.details(this, it) } } }
                "soundPath" -> track(call).let { t ->
                    val deep = call.argument<Boolean>("deep") == true
                    background(result) { t?.let { FileFacts.path(this, it, deep) } }
                }
                "share" -> {
                    track(call)?.let { startActivity(FileFacts.share(it)) }
                    result.success(null)
                }
                "folderInfo" -> {
                    val path = call.argument<String>("path")!!
                    val ids = call.argument<LongArray>("ids")!!
                    background(result) { Shelves.folderInfo(path, ids) }
                }
                "setFolderOrder" -> {
                    val path = call.argument<String>("path")!!
                    folderOrders.edit().putString(path, call.argument<String>("mode")!!)
                        .putBoolean("desc:$path", call.argument<Boolean>("desc") == true).apply()
                    result.success(null)
                }
                "look" -> result.success(look(this))
                "setLook" -> {
                    setLook(call)
                    result.success(null)
                }
                "report" -> background(result) { BlackBox.report(applicationContext) }
                "looseScroll" -> result.success(prefs.getBoolean("loose_scroll", false))
                "setLooseScroll" -> {
                    prefs.edit().putBoolean("loose_scroll", call.argument<Boolean>("on") == true).apply()
                    result.success(null)
                }
                "autoRest" -> result.success(prefs.getBoolean("auto_rest", true))
                "setAutoRest" -> {
                    prefs.edit().putBoolean("auto_rest", call.argument<Boolean>("on") == true).apply()
                    result.success(null)
                }
                "amoledRest" -> result.success(prefs.getBoolean("amoled_rest", false))
                "setAmoledRest" -> {
                    prefs.edit().putBoolean("amoled_rest", call.argument<Boolean>("on") == true).apply()
                    result.success(null)
                }
                "hideBars" -> {
                    WindowCompat.getInsetsController(window, window.decorView).run {
                        // Puxar da borda ainda mostra a barra por um instante.
                        systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                        val on = call.argument<Boolean>("on") == true
                        if (on && call.argument<Boolean>("buttons") == true) hide(WindowInsetsCompat.Type.systemBars())
                        else if (on) hide(WindowInsetsCompat.Type.statusBars())
                        else show(WindowInsetsCompat.Type.systemBars())
                    }
                    result.success(null)
                }
                else -> result.notImplemented()
            }
        }
    }

    private fun track(call: MethodCall) =
        (LibraryRepository.state.value as? LibraryState.Ready)?.library?.byId?.get(call.argument<Number>("id")!!.toLong())

    private fun background(result: MethodChannel.Result, work: () -> Any?) {
        worker.execute {
            val value = runCatching(work)
            main.post {
                value.fold(
                    { result.success(it) },
                    { result.error("lume", it.message, null) },
                )
            }
        }
    }

    private val readPermission: String
        get() = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

    private fun askPermission(result: MethodChannel.Result) {
        if (checkSelfPermission(readPermission) == PackageManager.PERMISSION_GRANTED) {
            result.success(true)
            return
        }
        pending?.success(false)
        pending = result
        val wanted = if (Build.VERSION.SDK_INT >= 33) {
            arrayOf(readPermission, Manifest.permission.POST_NOTIFICATIONS)
        } else {
            arrayOf(readPermission)
        }
        requestPermissions(wanted, 71)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != 71) return
        pending?.success(checkSelfPermission(readPermission) == PackageManager.PERMISSION_GRANTED)
        pending = null
    }

    /** A biblioteca do Lume: inclui WMA e APE, que o Android nem sempre reconhece. */
    private fun songs(result: MethodChannel.Result) {
        val before = LibraryRepository.state.value
        LibraryRepository.start(this, true)
        scope.launch {
            val ready = LibraryRepository.state.first { it is LibraryState.Ready && it !== before } as LibraryState.Ready
            result.success(
                withContext(Dispatchers.Default) {
                    // Músicas copiadas depois entram nas playlists restauradas que as esperavam.
                    UserStore.resolveMissing(ready.library)
                    Shelves.of(this@MainActivity, ready.library)
                },
            )
        }
    }

    @Deprecated("O FlutterActivity ainda usa este caminho")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (edits?.onAnswer(requestCode, resultCode, data) != true && mover?.onAnswer(requestCode, resultCode) != true && lyrics?.onPicked(requestCode, data) != true && playlists?.onPicked(requestCode, data) != true) @Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data)
    }

    override fun onStop() {
        super.onStop()
        OndaSettings.flushLabs()
    }

    override fun onDestroy() {
        bridge?.close()
        lyrics?.close()
        labs?.close()
        playlists?.close()
        edits?.close()
        scope.cancel()
        if (!isChangingConfigurations) Playback.release()
        super.onDestroy()
    }

    /** Miniaturas ficam guardadas em disco; arquivo vazio quer dizer "não tem capa". */
    private fun artBytes(id: Long, px: Int, modified: Long): ByteArray? {
        if (px > 400) return ArtSource.decode(this, id, px)?.let(::jpeg)
        return kept("m_${id}_${modified}_$px") { ArtSource.decode(this, id, px) }
    }

    private fun kept(name: String, make: () -> Bitmap?): ByteArray? {
        val file = File(File(cacheDir, "capas").apply { mkdirs() }, "$name.jpg")
        if (file.exists()) return file.readBytes().takeIf { it.isNotEmpty() }
        val bytes = make()?.let(::jpeg)
        runCatching {
            val part = File(file.path + ".${Process.myTid()}")
            part.writeBytes(bytes ?: ByteArray(0))
            part.renameTo(file)
        }
        return bytes
    }

    private fun jpeg(bitmap: Bitmap): ByteArray {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
        return out.toByteArray()
    }

    private val folderOrders by lazy { folderOrders(this) }

    private fun setLook(call: MethodCall) = OndaSettings.updateAppearance { now ->
        now.copy(
            theme = ThemeChoice.entries.first { it.key == call.argument<String>("theme") },
            accent = call.argument<Number>("accent")!!.toInt(),
            trackCols = call.argument<Int>("cols")!!,
            homeSort = HomeSort.fromKey(call.argument<String>("sort")),
            homeSortDesc = call.argument<Boolean>("desc") == true,
            albumCols = call.argument<Int>("albumCols")!!,
            artistCols = call.argument<Int>("artistCols")!!,
            collectionCols = call.argument<Int>("insideCols")!!,
            colecaoView = if (call.argument<Boolean>("artists") == true) HomeView.Artistas else HomeView.Albuns,
        )
    }

    companion object {
        const val OPEN_PLAYER = "abrir_player"

        /** A ordem escolhida em cada pasta, no mesmo arquivo de preferências do Lume. */
        private fun folderOrders(context: Context) = context.getSharedPreferences("onda_folder_sort", MODE_PRIVATE)

        /** As escolhas de aparência ficam no mesmo lugar e com as mesmas chaves do Lume. */
        fun look(context: Context): Map<String, Any> = OndaSettings.appearance.value.let {
            mapOf(
                "theme" to it.theme.key, "accent" to it.accent, "cols" to it.trackCols,
                "sort" to it.homeSort.key, "desc" to it.homeSortDesc,
                "albumCols" to it.albumCols, "artistCols" to it.artistCols, "insideCols" to it.collectionCols,
                "artists" to (it.colecaoView == HomeView.Artistas),
                // Caminho → ordem, e "desc:caminho" → sentido.
                "folderOrders" to folderOrders(context).all,
            )
        }
    }
}
