package com.interbus.ondaplayer

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.IntentSender
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import java.io.IOException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import org.json.JSONObject

/**
 * Objetivo 3 — "Arquivo da música" em Compose: editar as informações dentro do arquivo (FLAC/MP3),
 * renomear e excluir (lixeira do Android quando existe). Devolve à WebView o que mudou
 * (`window.__ondaFileManager`), para a biblioteca refletir sem precisar buscar de novo.
 */
class OndaMusicFileActivity : ComponentActivity() {
    private val worker: ExecutorService = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private lateinit var access: MusicFileAccess
    private var target: MusicFileAccess.Target? = null
    private var state by mutableStateOf(MusicFileUiState())
    private var fields by mutableStateOf(MusicFileFields())
    private var pending: (() -> Unit)? = null
    private val result = JSONObject()
    private var deleteOnly = false
    private var deleteWasPlaying = false
    private var deleteHeld = false
    private var deletedSuccessfully = false

    private val systemRequest = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { answer ->
        val next = pending; pending = null
        if (answer.resultCode == Activity.RESULT_OK) next?.invoke() else show("O Android não autorizou a alteração. Nada foi mudado.", true)
    }
    private val storagePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val next = pending; pending = null
        if (ok) next?.invoke() else show("Sem a permissão de armazenamento o Onda não consegue alterar este arquivo.", true)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val theme = OndaTheme.clean(intent.getStringExtra(EXTRA_THEME))
        val palette = OndaPalette.forTheme(theme)
        val track = try { JSONObject(intent.getStringExtra(EXTRA_TRACK) ?: "{}") } catch (_: org.json.JSONException) { JSONObject() }
        val id = track.optString("id")
        result.put("id", id)
        access = MusicFileAccess(applicationContext, id)
        deleteOnly = intent.getBooleanExtra(EXTRA_DELETE, false)
        if (deleteOnly) {
            if (savedInstanceState != null) { show("Exclusão interrompida. Tente novamente pelo menu.", true); return }
            // This mode has no editor/Compose screen. The WebView already confirmed the action.
            if (!MainActivity.validId(id) || track.optBoolean("demo") || track.optBoolean("video")) { show("Arquivo inválido para exclusão.", true); return }
            worker.execute {
                val found = try { access.target() } catch (_: Exception) { null }
                main.post {
                    if (isFinishing || isDestroyed) return@post
                    if (found == null) { show("O arquivo não está acessível. Confira a permissão.", true); return@post }
                    target = found
                    try { delete() } catch (e: RuntimeException) { show(e.message ?: "Não foi possível excluir o arquivo.", true) }
                }
            }
            return
        }
        val root = FrameLayout(this).apply { setBackgroundColor(palette.background) }
        val view = OndaComposeExperiment.createHostView(this, R.id.onda_music_file)
        root.addView(view, FrameLayout.LayoutParams(-1, -1))
        WindowCompat.setDecorFitsSystemWindows(window, false)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom); insets
        }
        setContentView(root)
        WindowCompat.getInsetsController(window, root).apply {
            isAppearanceLightStatusBars = palette.lightSystemBars; isAppearanceLightNavigationBars = palette.lightSystemBars
        }
        view.setContent {
            MusicFileScreen(state, fields, theme, onFields = { fields = it }, onBack = { finish() }, onSave = ::save, onRename = ::rename,
                onAskDelete = { state = state.copy(confirmDelete = true) }, onConfirmDelete = ::delete,
                onCancelDelete = { state = state.copy(confirmDelete = false) })
        }
        if (!MainActivity.validId(id) || track.optBoolean("demo") || track.optBoolean("video")) {
            state = MusicFileUiState(loading = false, unavailable = "Esta música não tem um arquivo no aparelho para editar."); return
        }
        worker.execute {
            val found = try { access.target() } catch (_: Exception) { null }
            val info = try { found?.let { access.info(it) } } catch (_: Exception) { null }
            main.post {
                if (isFinishing) return@post
                if (found == null || info == null) {
                    state = MusicFileUiState(loading = false, unavailable = "O arquivo desta música não está acessível agora. Confira a permissão ou se o cartão está conectado.")
                    return@post
                }
                target = found
                val name = info.fileName.ifEmpty { track.optString("fileName") }
                val (base, extension) = MusicFilePolicy.split(name)
                val file = info.tags
                fields = MusicFileFields(
                    title = track.optString("title").ifEmpty { file?.title.orEmpty() },
                    artist = libraryText(track, "artist", "Artista desconhecido").ifEmpty { file?.artist.orEmpty() },
                    album = libraryText(track, "album", "Seus arquivos").ifEmpty { file?.album.orEmpty() },
                    albumArtist = track.optString("albumArtist").ifEmpty { file?.albumArtist.orEmpty() },
                    track = file?.track?.ifEmpty { null } ?: track.optString("trackNumber").takeIf { it.isNotEmpty() && it != "0" }.orEmpty(),
                    year = file?.year.orEmpty(), genre = file?.genre.orEmpty(), baseName = base
                )
                state = MusicFileUiState(
                    loading = false, fileName = name, extension = extension,
                    details = MusicFileUiState.details(info.format, extension, info.size, info.location),
                    inFile = info.format != TagFormat.OTHER,
                    owned = info.owned, trash = info.trash
                )
            }
        }
    }

    /** Valores de preenchimento da biblioteca ("Artista desconhecido" não vira etiqueta). */
    private fun libraryText(track: JSONObject, key: String, placeholder: String): String =
        track.optString(key).takeIf { it != placeholder }.orEmpty()

    private fun save() {
        val values = fields.tags().clean()
        if (values.title.isEmpty()) { show("Dê um nome para a faixa.", true); return }
        val current = target ?: return
        if (!state.inFile) {
            result.put("track", trackJson(values)).put("inFile", false); publish()
            show("Salvo na biblioteca do Onda."); return
        }
        authorize(current) {
            perform("Gravando no arquivo…", { access.writeTags(current, values) }, retry = ::save) { record ->
                result.put("track", trackJson(values)).put("inFile", true)
                record?.let { result.put("file", fileJson(it)) }
                publish(); show("Informações gravadas no arquivo.")
            }
        }
    }

    private fun rename() {
        val current = target ?: return
        val base = MusicFilePolicy.cleanBase(fields.baseName)
        if (base == null) { show("Nome inválido. Evite / \\ : * ? \" < > | e nomes vazios.", true); return }
        if (MusicFilePolicy.fileName(base, state.extension) == state.fileName) { show("O arquivo já tem esse nome."); return }
        authorize(current) {
            perform("Renomeando…", { access.rename(current, base) }, retry = ::rename) { record ->
                val name = MusicFilePolicy.fileName(base, state.extension)
                record?.let { result.put("file", fileJson(it).put("fileName", name)) } ?: result.put("file", JSONObject().put("fileName", name))
                record?.optJSONObject("nativeSource")?.optString("uri")?.let { uri ->
                    if (current is MusicFileAccess.Target.Document && uri != current.uri.toString()) target = MusicFileAccess.Target.Document(android.net.Uri.parse(uri))
                }
                publish()
                state = state.copy(fileName = name); fields = fields.copy(baseName = base)
                show("Arquivo renomeado para “$name”.")
            }
        }
    }

    private fun delete() {
        state = state.copy(confirmDelete = false)
        val current = target ?: return
        if (current is MusicFileAccess.Target.Plain && current.owned) { finishDeleted(false); return }
        if (current is MusicFileAccess.Target.Media && access.trashAvailable(current) && android.os.Build.VERSION.SDK_INT >= 30) {
            holdForDelete()
            pending = { finishDeleted(true) }
            launch(access.trashRequest(current)); return
        }
        authorize(current) {
            holdForDelete()
            perform("Excluindo…", { access.delete(current) }, retry = ::deleteAgain) { finishDeleted(false) }
        }
    }

    private fun deleteAgain() { state = state.copy(confirmDelete = false); delete() }

    private fun finishDeleted(trash: Boolean) {
        deletedSuccessfully = true
        result.put("deleted", true).put("trash", trash); publish()
        Toast.makeText(this, if (trash) "Arquivo enviado para a lixeira do Android." else "Arquivo excluído.", Toast.LENGTH_SHORT).show()
        finish()
    }

    /** Pede a autorização que faltar e depois executa [action]. */
    private fun authorize(current: MusicFileAccess.Target, action: () -> Unit) {
        when (val need = try { access.writeNeed(current) } catch (e: Exception) { MusicFileAccess.Need.Blocked(e.message ?: MusicFileAccess.NO_WRITE) }) {
            is MusicFileAccess.Need.None -> action()
            is MusicFileAccess.Need.SystemRequest -> { pending = action; launch(need.sender) }
            is MusicFileAccess.Need.StoragePermission -> { pending = action; storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE) }
            is MusicFileAccess.Need.Blocked -> show(need.message, true)
        }
    }

    private fun launch(sender: IntentSender) {
        try { systemRequest.launch(IntentSenderRequest.Builder(sender).build()) }
        catch (_: RuntimeException) { pending = null; show("O Android não mostrou o pedido de autorização.", true) }
    }

    /** Executa no fundo; pausa a música se for a que está tocando e a reabre no mesmo ponto depois. */
    private fun perform(busy: String, work: () -> MusicFileAccess.Outcome, retry: () -> Unit, done: (JSONObject?) -> Unit) {
        state = state.copy(busy = true, message = busy, error = false)
        val wasPlaying = PlaybackService.holdForFile(access.id)
        worker.execute {
            val outcome = try { Result.success(work()) } catch (e: IOException) { Result.failure(e) } catch (e: RuntimeException) { Result.failure(e) }
            main.post {
                if (isDestroyed) return@post
                state = state.copy(busy = false, message = "")
                val value = outcome.getOrNull()
                val request = value?.request
                if (request != null) { pending = retry; launch(request); return@post }
                if (!deleteOnly) PlaybackService.reopenAfterFile(access.id, wasPlaying)
                if (value != null) done(value.record)
                else show(outcome.exceptionOrNull()?.message?.takeIf { it.isNotBlank() } ?: "Não foi possível alterar o arquivo. Nada foi mudado.", true)
            }
        }
    }

    private fun trackJson(values: TagValues): JSONObject = JSONObject()
        .put("title", values.title).put("artist", values.artist).put("album", values.album).put("albumArtist", values.albumArtist)
        .put("trackNumber", values.track).put("year", values.year).put("genre", values.genre)

    private fun fileJson(record: JSONObject): JSONObject {
        val out = JSONObject()
        for (key in arrayOf("fileName", "fileSize", "lastModified", "contentHash", "path")) if (record.has(key)) out.put(key, record.get(key))
        record.optJSONObject("nativeSource")?.let { out.put("nativeSource", it) }
        return out
    }

    private fun publish() { setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_RESULT, result.toString())) }

    private fun holdForDelete() {
        if (deleteOnly && !deleteHeld) { deleteWasPlaying = PlaybackService.holdForFile(access.id); deleteHeld = true }
        else if (!deleteOnly) PlaybackService.holdForFile(access.id)
    }

    private fun show(message: String, error: Boolean = false) {
        state = state.copy(message = message, error = error, busy = false)
        if (deleteOnly && error) { Toast.makeText(this, message, Toast.LENGTH_LONG).show(); finish() }
    }

    override fun onDestroy() {
        if (deleteOnly && deleteHeld && !deletedSuccessfully) PlaybackService.reopenAfterFile(access.id, deleteWasPlaying)
        worker.shutdown(); super.onDestroy()
    }

    companion object {
        const val EXTRA_DELETE = "deleteFromMenu"
        const val EXTRA_TRACK = "track"
        const val EXTRA_THEME = "theme"
        const val EXTRA_RESULT = "result"
        const val REQUEST = 63

        /** Ponte Java/WebView. true = abertura agendada. */
        @JvmStatic fun open(activity: Activity, track: String?, theme: String?): Boolean = start(activity, track, theme, false)

        @JvmStatic fun deleteFromMenu(activity: Activity, track: String?, theme: String?): Boolean = start(activity, track, theme, true)

        private fun start(activity: Activity, track: String?, theme: String?, delete: Boolean): Boolean {
            if (activity.isFinishing || activity.isDestroyed || track == null || track.length > 65536) return false
            val payload = try { JSONObject(track) } catch (_: org.json.JSONException) { return false }
            if (!MainActivity.validId(payload.optString("id")) || payload.optBoolean("demo") || payload.optBoolean("video")) return false
            val intent = Intent(activity, OndaMusicFileActivity::class.java).putExtra(EXTRA_TRACK, track).putExtra(EXTRA_THEME, OndaTheme.clean(theme)).putExtra(EXTRA_DELETE, delete)
            activity.runOnUiThread {
                if (!activity.isFinishing && !activity.isDestroyed) {
                    try { activity.startActivityForResult(intent, REQUEST) }
                    catch (_: ActivityNotFoundException) { Toast.makeText(activity, "Não foi possível abrir o arquivo.", Toast.LENGTH_SHORT).show() }
                    catch (_: SecurityException) { Toast.makeText(activity, "Não foi possível abrir o arquivo.", Toast.LENGTH_SHORT).show() }
                }
            }
            return true
        }
    }
}
