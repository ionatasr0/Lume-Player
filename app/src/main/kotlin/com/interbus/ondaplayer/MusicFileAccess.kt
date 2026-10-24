package com.interbus.ondaplayer

import android.Manifest
import android.app.RecoverableSecurityException
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.database.Cursor
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.security.MessageDigest
import java.util.Locale
import org.json.JSONObject

/** Regras puras do gerenciador de arquivos (nome do arquivo, extensão), testadas na JVM. */
object MusicFilePolicy {
    private val FORBIDDEN = Regex("[\\\\/:*?\"<>|\\u0000-\\u001f\\u007f]")

    /** "Minha música.flac" → ("Minha música", "flac"). Sem extensão → ("nome", ""). */
    @JvmStatic fun split(fileName: String): Pair<String, String> {
        val dot = fileName.lastIndexOf('.')
        return if (dot <= 0 || dot == fileName.length - 1) fileName to "" else fileName.substring(0, dot) to fileName.substring(dot + 1)
    }

    /** Nome novo (sem a extensão) limpo, ou null se não dá para usar. A extensão nunca muda. */
    @JvmStatic fun cleanBase(base: String): String? {
        val clean = base.replace(FORBIDDEN, " ").replace(Regex("\\s+"), " ").trim().trimEnd('.')
        if (clean.isEmpty() || clean.startsWith(".") || clean == "..") return null
        return if (clean.toByteArray(Charsets.UTF_8).size > 180) null else clean
    }

    @JvmStatic fun fileName(base: String, extension: String): String = if (extension.isEmpty()) base else "$base.$extension"

    /** Mesmo esquema de hash do registro antigo: rápido (uri|tamanho|data) ou SHA-256 do conteúdo. */
    @JvmStatic fun nextHash(old: String?, uri: String, size: Long, modified: Long, full: () -> String): String =
        if (QuickImport.isQuickHash(old)) QuickImport.quickHash(uri, size, modified) else full()
}

/**
 * Objetivo 3 — editar, renomear e excluir o arquivo de uma música da biblioteca, nos três jeitos
 * que o Onda acessa arquivos: MediaStore (busca do aparelho), documentos do seletor (SAF, arquivo
 * ou pasta) e cópias guardadas pelo próprio Onda. Cada versão do Android pede a autorização do seu
 * jeito: pedido do sistema (Android 11+), RecoverableSecurityException (Android 10) ou a permissão
 * de armazenamento (Android 8–9). Excluir manda para a lixeira do Android quando ela existe (11+).
 *
 * Nada aqui roda na thread principal, exceto os métodos que só montam pedidos de autorização.
 */
internal class MusicFileAccess(private val context: Context, val id: String) {
    sealed class Target {
        /** content://media/… */
        class Media(val uri: Uri, val viaDocument: Uri? = null) : Target()
        /** Documento do SAF com permissão de escrita guardada. */
        class Document(val uri: Uri) : Target()
        /** Arquivo comum: cópia do Onda ou caminho real no Android 8–9. */
        class Plain(val file: File, val owned: Boolean) : Target()
    }

    /** O que falta antes de mexer no arquivo. */
    sealed class Need {
        object None : Need()
        class SystemRequest(val sender: IntentSender) : Need()
        object StoragePermission : Need()
        class Blocked(val message: String) : Need()
    }

    class Info(val fileName: String, val size: Long, val format: TagFormat, val tags: TagValues?, val location: String, val owned: Boolean, val trash: Boolean)

    private val resolver = context.contentResolver
    val record: JSONObject? = NativeMusicFiles.record(context, id)?.takeIf { it.has("nativeSource") }

    fun target(): Target? {
        val r = record
        if (r == null || !NativeMusicFiles.referenced(context, id)) return ownedCopy()
        val uri = NativeMusicFiles.checkedUri(context, r) ?: return ownedCopy()
        if (uri.authority == MediaStore.AUTHORITY) return Target.Media(uri)
        if (documentWritable(uri)) return Target.Document(uri)
        if (Build.VERSION.SDK_INT >= 29) {
            try { MediaStore.getMediaUri(context, uri)?.let { return Target.Media(it, uri) } } catch (_: Exception) {}
        } else legacyPath(uri)?.let { return Target.Plain(it, false) }
        return Target.Document(uri)
    }

    private fun ownedCopy(): Target? {
        val legacy = MainActivity.musicFile(context, id)
        val file = if (legacy.isFile) legacy else OndaVault.file(context, id)
        return if (file != null && file.isFile) Target.Plain(file, true) else null
    }

    private fun documentWritable(uri: Uri): Boolean {
        if (context.checkUriPermission(uri, Process.myPid(), Process.myUid(), android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION) == PackageManager.PERMISSION_GRANTED) return true
        val tree = record?.optJSONObject("nativeSource")?.optString("treeUri").orEmpty()
        return resolver.persistedUriPermissions.any { it.isWritePermission && (it.uri == uri || it.uri.toString() == tree) }
    }

    /** Android 8–9: documento do armazenamento interno → caminho real (escrita com a permissão de armazenamento). */
    private fun legacyPath(uri: Uri): File? {
        if (uri.authority != "com.android.externalstorage.documents") return null
        val docId = try { DocumentsContract.getDocumentId(uri) } catch (_: Exception) { return null }
        val colon = docId.indexOf(':')
        if (colon < 0 || !docId.substring(0, colon).equals("primary", ignoreCase = true)) return null
        val relative = docId.substring(colon + 1)
        if (relative.contains("..")) return null
        @Suppress("DEPRECATION") val file = File(Environment.getExternalStorageDirectory(), relative)
        return if (file.isFile) file else null
    }

    private fun legacyPermitted(): Boolean =
        context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    /** Autorização para escrever (etiquetas e nome). Chamada na thread principal. */
    fun writeNeed(target: Target): Need = when (target) {
        is Target.Plain -> if (target.owned || legacyPermitted()) Need.None else Need.StoragePermission
        is Target.Document -> if (documentWritable(target.uri)) Need.None else Need.Blocked(NO_WRITE)
        is Target.Media -> mediaWriteNeed(target.uri)
    }

    private fun mediaWriteNeed(uri: Uri): Need {
        if (Build.VERSION.SDK_INT >= 30) {
            return if (granted(uri)) Need.None else Need.SystemRequest(MediaStore.createWriteRequest(resolver, listOf(uri)).intentSender)
        }
        // Android 10: o pedido vem da RecoverableSecurityException na hora de escrever.
        if (Build.VERSION.SDK_INT == 29) return Need.None
        return if (legacyPermitted()) Need.None else Need.StoragePermission
    }

    private fun granted(uri: Uri): Boolean =
        context.checkUriPermission(uri, Process.myPid(), Process.myUid(), android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION) == PackageManager.PERMISSION_GRANTED

    /** Lixeira do Android (11+), quando o arquivo está no MediaStore. */
    fun trashAvailable(target: Target): Boolean = Build.VERSION.SDK_INT >= 30 && target is Target.Media

    /** Pedido do sistema para mandar à lixeira (Android 11+). */
    @androidx.annotation.RequiresApi(30)
    fun trashRequest(target: Target.Media): IntentSender =
        MediaStore.createTrashRequest(resolver, listOf(target.uri), true).intentSender

    fun info(target: Target): Info {
        val name = displayName(target)
        val size = stat(target)?.first ?: -1L
        var format = TagFormat.OTHER
        var tags: TagValues? = null
        try { open(target, "r").use { pfd -> val src = source(pfd); format = AudioTags.detect(src); tags = AudioTags.read(src) } } catch (_: IOException) {} catch (_: RuntimeException) {}
        val location = record?.optString("path").orEmpty().ifEmpty { record?.optString("storageLabel").orEmpty() }
        return Info(name, size, format, tags, location, target is Target.Plain && target.owned, trashAvailable(target))
    }

    fun displayName(target: Target): String = when (target) {
        is Target.Plain -> record?.optString("fileName").orEmpty().ifEmpty { target.file.name }
        else -> query(contentUri(target), OpenableColumns.DISPLAY_NAME)?.let { it } ?: record?.optString("fileName").orEmpty()
    }

    private fun contentUri(target: Target): Uri = when (target) {
        is Target.Media -> target.uri
        is Target.Document -> target.uri
        is Target.Plain -> Uri.fromFile(target.file)
    }

    private fun query(uri: Uri, column: String): String? = try {
        resolver.query(uri, arrayOf(column), null, null, null)?.use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null }
    } catch (_: Exception) { null }

    @Throws(IOException::class)
    private fun open(target: Target, mode: String): ParcelFileDescriptor = when (target) {
        is Target.Plain -> ParcelFileDescriptor.open(target.file, if (mode == "r") ParcelFileDescriptor.MODE_READ_ONLY else ParcelFileDescriptor.MODE_READ_WRITE)
        else -> resolver.openFileDescriptor(contentUri(target), mode) ?: throw FileNotFoundException("Arquivo indisponível")
    }

    private fun source(pfd: ParcelFileDescriptor): ByteSource {
        val channel: FileChannel = FileInputStream(pfd.fileDescriptor).channel
        val total = pfd.statSize.takeIf { it >= 0 } ?: channel.size()
        return object : ByteSource {
            override val size: Long = total
            override fun read(position: Long, length: Int): ByteArray {
                val buffer = ByteBuffer.allocate(length)
                var at = position
                while (buffer.hasRemaining()) { val n = channel.read(buffer, at); if (n < 0) break; at += n }
                if (buffer.hasRemaining()) throw IOException("Leitura incompleta")
                return buffer.array()
            }
        }
    }

    /** Tamanho e data (ms) como o registro da biblioteca guarda. */
    private fun stat(target: Target): Pair<Long, Long>? = when (target) {
        is Target.Plain -> target.file.length() to target.file.lastModified()
        is Target.Media -> try {
            resolver.query(target.uri, arrayOf(MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_MODIFIED), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getLong(0) to c.getLong(1) * 1000 else null
            }
        } catch (_: Exception) { null }
        is Target.Document -> try {
            resolver.query(target.uri, arrayOf(DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getLong(0) to (if (c.isNull(1)) 0L else c.getLong(1)) else null
            }
        } catch (_: Exception) { null }
    }

    /** Resultado de uma operação: o registro novo da biblioteca, ou o pedido de autorização do Android 10. */
    class Outcome(val record: JSONObject?, val request: IntentSender? = null)

    /** Grava as etiquetas no arquivo. Thread de fundo. */
    @Throws(IOException::class)
    fun writeTags(target: Target, values: TagValues): Outcome {
        val clean = values.clean()
        val before = stat(target)
        val edit = try { open(target, "r").use { AudioTags.plan(source(it), clean) } } catch (e: SecurityException) { return recoverable(e) }
        try {
            when (edit) {
                is TagEdit.InPlace -> try { writeInPlace(target, edit) } catch (e: SecurityException) { throw e } catch (_: IOException) {
                    rewrite(target, TagEdit.Rewrite(ByteArray(0), 0, edit.writes), clean)
                }
                is TagEdit.Rewrite -> rewrite(target, edit, clean)
            }
        } catch (e: SecurityException) { return recoverable(e) }
        val check = open(target, "r").use { AudioTags.read(source(it)) }
        if (check != clean) throw IOException("A verificação depois de gravar não bateu")
        return Outcome(refreshRecord(target, before, clean, null))
    }

    private fun recoverable(e: SecurityException): Outcome {
        if (Build.VERSION.SDK_INT >= 29 && e is RecoverableSecurityException) return Outcome(null, e.userAction.actionIntent.intentSender)
        throw IOException(NO_WRITE, e)
    }

    private fun writeInPlace(target: Target, edit: TagEdit.InPlace) {
        open(target, "rw").use { pfd ->
            FileOutputStream(pfd.fileDescriptor).channel.use { channel ->
                val size = pfd.statSize.takeIf { it >= 0 } ?: channel.size()
                TagEditApplier.inPlace(edit, size) { position, bytes ->
                    val buffer = ByteBuffer.wrap(bytes)
                    var at = position
                    while (buffer.hasRemaining()) at += channel.write(buffer, at)
                }
                channel.force(true)
            }
        }
    }

    /** Arquivo novo num temporário, conferido, depois copiado por cima; com cópia de segurança do original. */
    private fun rewrite(target: Target, edit: TagEdit.Rewrite, clean: TagValues) {
        val cache = File(context.cacheDir, "onda-file-edit").apply { mkdirs() }
        val fresh = File(cache, "$id.new")
        val backup = File(cache, "$id.bak")
        try {
            val originalSize = open(target, "r").use { pfd ->
                val src = source(pfd)
                if (cache.usableSpace < src.size * 2 + (16L shl 20)) throw IOException("Pouco espaço livre para editar este arquivo com segurança.")
                FileOutputStream(fresh).use { TagEditApplier.rewrite(edit, src, it) }
                FileOutputStream(backup).use { out -> var at = 0L; while (at < src.size) { val n = minOf(1L shl 16, src.size - at).toInt(); out.write(src.read(at, n)); at += n } }
                src.size
            }
            RandomAccessFile(fresh, "r").use { raf ->
                val check = AudioTags.read(object : ByteSource {
                    override val size = raf.length()
                    override fun read(position: Long, length: Int) = ByteArray(length).also { raf.seek(position); raf.readFully(it) }
                })
                if (check != clean) throw IOException("A verificação do arquivo novo não bateu")
            }
            try { replace(target, fresh) } catch (e: Exception) {
                try { replace(target, backup) } catch (_: Exception) {}
                if (e is SecurityException) throw e
                throw IOException("Não foi possível gravar; o arquivo original foi restaurado.", e)
            }
            if (backup.length() != originalSize) throw IOException("Cópia de segurança incompleta")
        } finally { fresh.delete(); backup.delete() }
    }

    private fun replace(target: Target, from: File) {
        if (target is Target.Plain) {
            val temp = File(target.file.parentFile, "." + target.file.name + ".onda")
            from.copyTo(temp, overwrite = true)
            if (!temp.renameTo(target.file)) { from.copyTo(target.file, overwrite = true); temp.delete() }
            return
        }
        val uri = contentUri(target)
        val out = try { resolver.openOutputStream(uri, "wt") } catch (_: IllegalArgumentException) { null } catch (_: FileNotFoundException) { null }
            ?: resolver.openOutputStream(uri, "w") ?: throw IOException("Arquivo indisponível para escrita")
        out.use { stream -> FileInputStream(from).use { it.copyTo(stream, 1 shl 16) } }
        val written = open(target, "r").use { it.statSize }
        if (written >= 0 && written != from.length()) throw IOException("Tamanho gravado diferente do esperado")
    }

    /** Renomeia mantendo a extensão. Thread de fundo. */
    @Throws(IOException::class)
    fun rename(target: Target, base: String): Outcome {
        val old = displayName(target)
        val (_, extension) = MusicFilePolicy.split(old)
        val clean = MusicFilePolicy.cleanBase(base) ?: throw IOException("Nome inválido. Evite / \\ : * ? \" < > |.")
        val name = MusicFilePolicy.fileName(clean, extension)
        if (name == old) return Outcome(record)
        val before = stat(target)
        var newUri: Uri? = null
        try {
            when (target) {
                is Target.Plain -> {
                    if (target.owned) return Outcome(withFields(record ?: JSONObject().put("id", id), name, null))
                    val renamed = File(target.file.parentFile, name)
                    if (renamed.exists()) throw IOException("Já existe um arquivo com esse nome nesta pasta.")
                    if (!target.file.renameTo(renamed)) throw IOException("O Android não deixou renomear este arquivo.")
                    MediaScannerConnection.scanFile(context, arrayOf(target.file.path, renamed.path), null, null)
                    val result = refreshRecord(Target.Plain(renamed, false), before, null, name)
                    return Outcome(result)
                }
                is Target.Media -> {
                    if (Build.VERSION.SDK_INT < 29) {
                        @Suppress("DEPRECATION") val path = query(target.uri, MediaStore.MediaColumns.DATA) ?: throw IOException("Caminho do arquivo indisponível")
                        val file = File(path); val renamed = File(file.parentFile, name)
                        if (renamed.exists()) throw IOException("Já existe um arquivo com esse nome nesta pasta.")
                        if (!file.renameTo(renamed)) throw IOException("O Android não deixou renomear este arquivo.")
                        @Suppress("DEPRECATION") resolver.update(target.uri, ContentValues().apply { put(MediaStore.MediaColumns.DATA, renamed.path); put(MediaStore.MediaColumns.DISPLAY_NAME, name) }, null, null)
                    } else {
                        val changed = resolver.update(target.uri, ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, name) }, null, null)
                        if (changed < 1) throw IOException("O Android não deixou renomear este arquivo.")
                    }
                    // Documento do seletor que foi alterado pelo MediaStore: o endereço do documento muda junto.
                    if (target.viaDocument != null) newUri = documentAfterRename(target.viaDocument, name)
                }
                is Target.Document -> newUri = DocumentsContract.renameDocument(resolver, target.uri, name) ?: target.uri
            }
        } catch (e: SecurityException) { return recoverable(e) }
        val refreshed = when {
            newUri != null && target is Target.Document -> Target.Document(newUri!!)
            else -> target
        }
        return Outcome(refreshRecord(refreshed, before, null, name, newUri))
    }

    /** externalstorage: o id do documento é o caminho; troca só o último pedaço. */
    private fun documentAfterRename(uri: Uri, name: String): Uri? = try {
        val docId = DocumentsContract.getDocumentId(uri)
        val cut = docId.lastIndexOf('/')
        val newId = if (cut >= 0) docId.substring(0, cut + 1) + name else docId.substring(0, docId.indexOf(':') + 1) + name
        val tree = record?.optJSONObject("nativeSource")?.optString("treeUri").orEmpty()
        if (tree.isNotEmpty()) DocumentsContract.buildDocumentUriUsingTree(Uri.parse(tree), newId) else DocumentsContract.buildDocumentUri(uri.authority, newId)
    } catch (_: Exception) { null }

    /** Exclui sem lixeira (Android 10 e anteriores, documentos e cópias). Thread de fundo. */
    @Throws(IOException::class)
    fun delete(target: Target): Outcome {
        try {
            when (target) {
                is Target.Plain -> if (!target.owned) {
                    if (!target.file.delete() && target.file.exists()) throw IOException("O Android não deixou excluir este arquivo.")
                    MediaScannerConnection.scanFile(context, arrayOf(target.file.path), null, null)
                }
                is Target.Media -> {
                    val removed = resolver.delete(target.uri, null, null)
                    if (removed < 1) throw IOException("O Android não deixou excluir este arquivo.")
                }
                is Target.Document -> if (!DocumentsContract.deleteDocument(resolver, target.uri)) throw IOException("O Android não deixou excluir este arquivo.")
            }
        } catch (e: SecurityException) { return recoverable(e) }
        return Outcome(null)
    }

    /**
     * Depois de mudar o arquivo: tamanho, data, nome e hash novos no registro, para a biblioteca
     * continuar reconhecendo a música (a verificação de acesso compara tamanho e data).
     */
    private fun refreshRecord(target: Target, before: Pair<Long, Long>?, tags: TagValues?, name: String?, newUri: Uri? = null): JSONObject {
        var now = stat(target)
        if (target is Target.Media) {
            // O MediaStore atualiza tamanho e data ao reindexar; espera um pouco e, se preciso, pede a reindexação.
            val deadline = SystemClock.elapsedRealtime() + 3000
            while (now == before && SystemClock.elapsedRealtime() < deadline) { SystemClock.sleep(150); now = stat(target) }
            if (now == before) {
                @Suppress("DEPRECATION") query(target.uri, MediaStore.MediaColumns.DATA)?.let { path ->
                    MediaScannerConnection.scanFile(context, arrayOf(path), null, null)
                    val again = SystemClock.elapsedRealtime() + 3000
                    while (now == before && SystemClock.elapsedRealtime() < again) { SystemClock.sleep(200); now = stat(target) }
                }
            }
        }
        val base = record?.let { JSONObject(it.toString()) } ?: JSONObject().put("id", id)
        val result = withFields(base, name, tags)
        now?.let { (size, modified) -> result.put("fileSize", size).put("lastModified", modified) }
        val source = result.optJSONObject("nativeSource")
        if (newUri != null && source != null) {
            source.put("uri", newUri.toString())
            try { source.put("documentId", DocumentsContract.getDocumentId(newUri)) } catch (_: Exception) {}
        }
        if (record != null && source != null) {
            val uriText = source.optString("uri")
            val size = result.optLong("fileSize"); val modified = result.optLong("lastModified")
            val hash = MusicFilePolicy.nextHash(result.optString("contentHash"), uriText, size, modified) { sha256(target) }
            result.put("contentHash", hash)
            NativeMusicFiles.register(context, result)
        }
        return result
    }

    private fun withFields(record: JSONObject, name: String?, tags: TagValues?): JSONObject {
        if (name != null) {
            record.put("fileName", name)
            val path = record.optString("path")
            if (path.isNotEmpty()) { val cut = path.lastIndexOf('/'); record.put("path", if (cut >= 0) path.substring(0, cut + 1) + name else name) }
        }
        if (tags != null && record.has("title")) {
            record.put("title", tags.title).put("artist", tags.artist).put("album", tags.album).put("albumArtist", tags.albumArtist)
        }
        return record
    }

    private fun sha256(target: Target): String {
        val digest = MessageDigest.getInstance("SHA-256")
        open(target, "r").use { pfd -> FileInputStream(pfd.fileDescriptor).use { input ->
            val buffer = ByteArray(1 shl 16); while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) }
        } }
        return "sha256:" + digest.digest().joinToString("") { String.format(Locale.ROOT, "%02x", it.toInt() and 255) }
    }

    companion object {
        const val NO_WRITE = "O Android não permite que o Onda altere este arquivo neste local (comum em cartões de memória no Android 8 e 9). Nada foi mudado."
    }
}
