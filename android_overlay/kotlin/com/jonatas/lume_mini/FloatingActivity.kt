package com.jonatas.lume_mini

import android.Manifest
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.system.Os
import android.system.OsConstants
import android.webkit.MimeTypeMap
import com.interbus.ondaplayer.data.Library
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.data.UserStore
import com.interbus.ondaplayer.engine.WmaNative
import com.interbus.ondaplayer.playback.Guest
import com.interbus.ondaplayer.playback.OndaPlayer
import com.interbus.ondaplayer.playback.OutputRoute
import com.interbus.ondaplayer.playback.Playback
import com.interbus.ondaplayer.playback.ResumeStore
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.android.FlutterActivityLaunchConfigs.BackgroundMode
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import java.io.ByteArrayOutputStream
import java.io.File
import java.lang.ref.WeakReference
import java.util.concurrent.Executors

/**
 * A janelinha: outro app mandou abrir um áudio e ele toca ali mesmo, por cima do app, com o motor do
 * Lume. Fechou, a fila de antes volta como estava.
 */
class FloatingActivity : FlutterActivity() {
    /** O arquivo aberto. [libraryId]: a mesma música na biblioteca, se já estiver lá. */
    private class Opened(val item: OndaPlayer.Item, val name: String, val mime: String?, val size: Long, val folder: String?, var libraryId: Long?)

    private val worker = Executors.newSingleThreadExecutor { job ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            job.run()
        }, "lume-janelinha")
    }
    private var bridge: FloatingBridge? = null
    private var channel: MethodChannel? = null
    private var opened: Opened? = null
    /** Aumenta a cada arquivo: o que demorou para abrir não passa na frente do seguinte. */
    private var turn = 0
    private var leaving = false

    override fun getDartEntrypointFunctionName() = "janelinha"
    override fun getBackgroundMode() = BackgroundMode.transparent
    override fun shouldRestoreAndSaveState() = false

    override fun onCreate(savedInstanceState: Bundle?) {
        BlackBox.install(applicationContext)
        OndaSettings.init(this)
        UserStore.init(this)
        OutputRoute.init(this)
        OndaPlayer.init(this)
        current = WeakReference(this)
        super.onCreate(savedInstanceState)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Sem arquivo: foi só o toque na notificação, para voltar aqui.
        if (intent.data == null) return
        setIntent(intent)
        channel?.invokeMethod("again", null)
    }

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        val messenger = flutterEngine.dartExecutor.binaryMessenger
        bridge = FloatingBridge(messenger)
        MethodChannel(messenger, "lume/library").setMethodCallHandler { call, result ->
            if (call.method == "look") result.success(MainActivity.look(this)) else result.notImplemented()
        }
        channel = MethodChannel(messenger, "lume/flutuante").apply {
            setMethodCallHandler { call, result ->
                when (call.method) {
                    "open" -> open(result)
                    "cover" -> opened.let { o -> background(result) { o?.let(::cover) } }
                    "queue" -> addToQueue(result)
                    "openInLume" -> openInLume(result)
                    "close" -> {
                        result.success(null)
                        leave(resume = true)
                    }
                    else -> result.notImplemented()
                }
            }
        }
    }

    private fun background(result: MethodChannel.Result, work: () -> Any?) = worker.execute {
        val value = runCatching(work)
        runOnUiThread { value.fold({ result.success(it) }, { result.error("lume", (it as? AudioFiles.Refused)?.message, null) }) }
    }

    // ── Abrir ──

    private fun open(result: MethodChannel.Result) {
        val mine = ++turn
        val uri = intent.data ?: return result.error("lume", null, null)
        val type = intent.type
        worker.execute {
            val read = runCatching { read(uri, type, mine) }
            runOnUiThread {
                val file = read.getOrNull()
                when {
                    leaving || isFinishing -> result.success(null)
                    // Já veio outro arquivo: quem responde é ele.
                    mine != turn -> result.success(null)
                    file == null -> {
                        OndaPlayer.pause()
                        result.error("lume", "Não consegui abrir este arquivo.", read.exceptionOrNull()?.message)
                    }
                    else -> {
                        opened = file
                        Guest.begin(this, file.item)
                        result.success(
                            mapOf("waiting" to Guest.waiting, "file" to file.name, "folder" to file.folder, "bytes" to file.size, "known" to (file.libraryId != null)),
                        )
                    }
                }
            }
        }
    }

    private val canReadLibrary: Boolean
        get() = checkSelfPermission(if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    private fun read(uri: Uri, type: String?, turn: Int): Opened {
        // Outro app não pode fazer o Lume abrir (e guardar em Música) os arquivos internos dele mesmo.
        if (uri.scheme == "file") require(!File(uri.path.orEmpty()).canonicalPath.startsWith(dataDir.canonicalPath)) { "arquivo interno" }
        var name: String? = null
        var size = 0L
        if (uri.scheme == "content") runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    name = c.getString(0)
                    size = c.getLong(1)
                }
            }
        }
        val mime = runCatching { contentResolver.getType(uri) }.getOrNull() ?: type
        val file = fileName(name ?: uri.lastPathSegment?.substringAfterLast('/'), mime)
        val source = playable(uri, turn)
        if (size <= 0) size = contentResolver.openFileDescriptor(source, "r")!!.use { it.statSize }
        val id = inLibrary(uri, file, size)
        val known = id?.let { ResumeStore.queryItems(this, listOf(it)).firstOrNull() }
        val folder = known?.id?.let { AudioFiles.place(this, it)?.relative?.substringAfterLast('/')?.ifEmpty { null } }
        return Opened(known ?: describe(source, file, size), file, mime, size, folder, known?.id)
    }

    private fun fileName(raw: String?, mime: String?): String {
        val name = (raw?.takeIf { it.isNotBlank() } ?: "Áudio").replace(Regex("[\\\\/:*?\"<>|]"), "-")
        if (name.substringAfterLast('.', "").length in 2..5) return name
        return "$name.${mime?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) } ?: "mp3"}"
    }

    /** O motor precisa andar para a frente e para trás. Se o outro app só entrega em fila, faz uma cópia temporária. */
    private fun playable(uri: Uri, turn: Int): Uri {
        val walks = contentResolver.openFileDescriptor(uri, "r")!!.use { runCatching { Os.lseek(it.fileDescriptor, 0, OsConstants.SEEK_CUR) }.isSuccess }
        val dir = File(cacheDir, "janelinha")
        dir.deleteRecursively()
        if (walks) return uri
        dir.mkdirs()
        val copy = File(dir, "$turn")
        contentResolver.openInputStream(uri)!!.use { input -> copy.outputStream().use { input.copyTo(it) } }
        return Uri.fromFile(copy)
    }

    /** O mesmo arquivo na biblioteca (nome e tamanho iguais): assim não é preciso copiar. */
    private fun inLibrary(uri: Uri, name: String, size: Long): Long? {
        if (uri.authority == MediaStore.AUTHORITY && uri.pathSegments.getOrNull(1) in setOf("audio", "file", "downloads")) runCatching { ContentUris.parseId(uri) }.getOrNull()?.let { return it }
        if (!canReadLibrary && Build.VERSION.SDK_INT < 29) return null
        return runCatching {
            contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.Audio.Media._ID),
                "${MediaStore.Audio.Media.DISPLAY_NAME}=? AND ${MediaStore.Audio.Media.SIZE}=?", arrayOf(name, "$size"), null,
            )?.use { if (it.moveToFirst()) it.getLong(0) else null }
        }.getOrNull()
    }

    private fun describe(uri: Uri, name: String, size: Long): OndaPlayer.Item {
        val plain = name.substringBeforeLast('.')
        fun item(title: String?, artist: String?, album: String?, duration: Long) = OndaPlayer.Item(
            OndaPlayer.newKey(), --lastId, uri,
            title?.trim()?.ifEmpty { null } ?: plain, artist?.trim()?.ifEmpty { null } ?: Library.UNKNOWN_ARTIST, album?.trim().orEmpty(), 0L, duration,
        )
        if (name.endsWith(".wma", true) || name.endsWith(".ape", true)) WmaNative.meta(contentResolver, uri, size)?.let { return item(it.title, it.artist, it.album, it.durationMs) }
        val tags = MediaMetadataRetriever()
        return try {
            tags.setDataSource(this, uri)
            item(
                tags.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE), tags.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                tags.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM), tags.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L,
            )
        } catch (_: Exception) {
            item(null, null, null, 0L)
        } finally {
            runCatching { tags.release() }
        }
    }

    private fun cover(file: Opened): ByteArray? {
        val bitmap = if (file.item.id > 0) ArtSource.decode(this, file.item.id, 320) else ArtSource.embedded(this, file.item.uri, 320)
        return bitmap?.let { b -> ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray() }
    }

    // ── Guardar na biblioteca, somar à fila e abrir no app ──

    /** A música na biblioteca; se ainda não está lá, é copiada antes. Fora da thread principal. */
    private fun intoLibrary(file: Opened): OndaPlayer.Item {
        val id = file.libraryId ?: AudioFiles.import(this, file.item.uri, file.name, file.mime).also { file.libraryId = it }
        val item = ResumeStore.queryItems(this, listOf(id)).firstOrNull() ?: throw AudioFiles.Refused("Não achei o arquivo depois de guardar.")
        // O Android pode demorar para ler as etiquetas do arquivo novo; a janelinha já leu.
        return if (file.item.id > 0) item
        else OndaPlayer.Item(item.key, item.id, item.uri, file.item.title, file.item.artist, item.album.ifEmpty { file.item.album }, item.albumId, item.durationMs.takeIf { it > 0 } ?: file.item.durationMs)
    }

    private fun withLibrary(result: MethodChannel.Result, then: (OndaPlayer.Item) -> Unit) {
        val file = opened ?: return result.error("lume", null, null)
        worker.execute {
            val item = runCatching { intoLibrary(file) }
            runOnUiThread {
                item.fold(
                    {
                        if (!leaving) then(it)
                        result.success(null)
                    },
                    { result.error("lume", (it as? AudioFiles.Refused)?.message ?: "Não consegui guardar este arquivo.", null) },
                )
            }
        }
    }

    private fun addToQueue(result: MethodChannel.Result) = withLibrary(result) { Guest.addToQueue(this, it) }

    private fun openInLume(result: MethodChannel.Result) = withLibrary(result) { item ->
        val position = OndaPlayer.positionMs()
        val playing = OndaPlayer.isPlaying
        leaving = true
        Playback.connect(applicationContext)
        Guest.end(this, resume = false) { Playback.playInQueue(item, position, playing) }
        startActivity(
            Intent(this, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(MainActivity.OPEN_PLAYER, true),
        )
        finish()
    }

    private fun leave(resume: Boolean) {
        if (leaving) return
        leaving = true
        Guest.end(this, resume)
        finish()
    }

    override fun finish() {
        super.finish()
        // A tela já fez a própria saída.
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    override fun onDestroy() {
        if (!leaving && !isChangingConfigurations) {
            leaving = true
            Guest.end(this, resume = false)
        }
        if (current?.get() === this) current = null
        bridge?.close()
        worker.shutdown()
        super.onDestroy()
    }

    companion object {
        private var current: WeakReference<FloatingActivity>? = null
        /** Números negativos nunca são os de uma música da biblioteca. */
        private var lastId = 0L

        /** O Lume foi aberto: a janelinha sai e a fila de antes volta. */
        fun dismiss() {
            current?.get()?.leave(resume = true)
        }
    }
}
