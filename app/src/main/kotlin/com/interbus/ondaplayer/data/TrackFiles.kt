package com.interbus.ondaplayer.data

import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.graphics.scale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import kotlin.coroutines.resume

/**
 * Mexer no arquivo de uma faixa: excluir do aparelho e editar nome, título, artista, álbum e capa.
 *
 * O Android só deixa o Onda alterar ou apagar arquivos de outros apps depois que a pessoa
 * confirma num aviso do próprio sistema ([writeRequest] e [deleteRequest], Android 11+).
 *
 * Etiquetas: a edição é feita numa cópia; antes de voltar para o arquivo original, o Onda confere
 * se as etiquetas ficaram certas e se o áudio continua idêntico (mesmos quadros, byte a byte).
 * Se qualquer conferência falhar, o original não é tocado. Se a cópia de volta falhar no meio,
 * o original é restaurado.
 */
object TrackFiles {

    /** Excluir e editar pelo Onda precisam do aviso de permissão do Android 11 ou mais novo. */
    val supported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    const val NEEDS_ANDROID_11 = "Isso precisa do Android 11 ou mais novo: nas versões antigas o Lume Player não tem permissão para mudar arquivos."

    fun writeRequest(context: Context, track: Track): IntentSender? =
        if (!supported) null
        else MediaStore.createWriteRequest(context.contentResolver, listOf(track.uri)).intentSender

    fun deleteRequest(context: Context, track: Track): IntentSender? =
        if (!supported) null
        else MediaStore.createDeleteRequest(context.contentResolver, listOf(track.uri)).intentSender

    /** Nome do arquivo no aparelho (com extensão). */
    fun fileName(track: Track): String = track.dataPath.substringAfterLast('/').ifEmpty { "${track.title}.${track.format.lowercase()}" }

    /** O que está gravado dentro do arquivo agora (para preencher o editor). Nulo se não der para ler. */
    suspend fun readTags(context: Context, track: Track): TagEditor.Fields? = withContext(Dispatchers.IO) {
        val name = fileName(track)
        if (!TagEditor.canWrite(name)) return@withContext null
        val dir = workDir(context, "leitura")
        try {
            val copy = File(dir, "faixa.${TagEditor.extension(name)}")
            context.contentResolver.openInputStream(track.uri)?.use { input -> copy.outputStream().use { input.copyTo(it) } }
                ?: return@withContext null
            runCatching { TagEditor.read(copy) }.getOrNull()
        } finally {
            dir.deleteRecursively()
        }
    }

    data class Edit(
        /** Nome do arquivo sem a extensão. */
        val baseName: String,
        val fields: TagEditor.Fields,
        val cover: TagEditor.Cover,
    )

    sealed interface Outcome {
        data class Saved(val renamedTo: String?) : Outcome
        data class Failed(val reason: String) : Outcome
    }

    /**
     * Aplica [edit] na faixa. Chame só depois que o [writeRequest] voltar aprovado. [before] são as
     * etiquetas que o editor mostrou ao abrir (para saber se elas mudaram).
     */
    suspend fun save(context: Context, track: Track, before: TagEditor.Fields, edit: Edit): Outcome = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val name = fileName(track)
        val ext = name.substringAfterLast('.', "")
        val fields = TagEditor.Fields(edit.fields.title.trim(), edit.fields.artist.trim(), edit.fields.album.trim())
        val tagsChanged = fields != before || edit.cover !is TagEditor.Cover.Keep
        val newBase = edit.baseName.trim()
        val renamed = newBase.isNotEmpty() && newBase != name.substringBeforeLast('.')

        if (newBase.isEmpty()) return@withContext Outcome.Failed("O nome do arquivo não pode ficar vazio.")
        if (newBase.any { it in "/\\:*?\"<>|" } || newBase.startsWith('.')) {
            return@withContext Outcome.Failed("O nome do arquivo não pode ter / \\ : * ? \" < > | nem começar com ponto.")
        }
        val newName = if (ext.isEmpty()) newBase else "$newBase.$ext"
        val folder = File(track.dataPath).parentFile
        if (renamed && folder != null && File(folder, newName).exists() && !newName.equals(name, ignoreCase = true)) {
            return@withContext Outcome.Failed("Já existe um arquivo chamado \"$newName\" nessa pasta.")
        }

        if (tagsChanged) {
            if (!TagEditor.canWrite(name)) return@withContext Outcome.Failed(TagEditor.unsupportedReason(name) ?: "Formato não suportado.")
            val dir = workDir(context, "edicao")
            try {
                val original = File(dir, "original.$ext")
                val edited = File(dir, "editado.$ext")
                resolver.openInputStream(track.uri)?.use { input -> original.outputStream().use { input.copyTo(it) } }
                    ?: return@withContext Outcome.Failed("Não deu para abrir o arquivo.")
                original.copyTo(edited, overwrite = true)
                runCatching { TagEditor.write(edited, fields, edit.cover) }.onFailure {
                    return@withContext Outcome.Failed("Não deu para gravar as etiquetas neste arquivo. Nada foi mudado.")
                }
                // Conferências antes de tocar no original.
                val back = runCatching { TagEditor.read(edited) }.getOrNull()
                if (back != fields) return@withContext Outcome.Failed("As etiquetas não ficaram como pedido. Nada foi mudado.")
                val sameAudio = runCatching { audioDigest(original) == audioDigest(edited) }.getOrDefault(false)
                if (!sameAudio) return@withContext Outcome.Failed("Gravar mudaria o áudio deste arquivo, então o Lume Player não salvou. Nada foi mudado.")

                // De volta ao arquivo de verdade, conferindo byte a byte. Falhou: restaura o original.
                val wanted = digest(edited.inputStream())
                val ok = runCatching { copyInto(context, track.uri, edited) && digest(resolver.openInputStream(track.uri)) == wanted }.getOrDefault(false)
                if (!ok) {
                    val restored = runCatching { copyInto(context, track.uri, original) && digest(resolver.openInputStream(track.uri)) == digest(original.inputStream()) }.getOrDefault(false)
                    return@withContext Outcome.Failed(
                        if (restored) "A gravação não conferiu e o arquivo original foi restaurado."
                        else "A gravação falhou e não deu para conferir o arquivo. Uma cópia do original ficou em ${keepBackup(context, original, name)}.",
                    )
                }
            } finally {
                dir.deleteRecursively()
            }
        }

        var finalPath = track.dataPath
        if (renamed) {
            val values = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, newName) }
            val changed = runCatching { resolver.update(track.uri, values, null, null) }.getOrDefault(0)
            if (changed <= 0) {
                return@withContext Outcome.Failed(
                    if (tagsChanged) "As etiquetas foram salvas, mas não deu para mudar o nome do arquivo."
                    else "Não deu para mudar o nome do arquivo.",
                )
            }
            if (folder != null) finalPath = File(folder, newName).path
        }
        scan(context, finalPath)
        Outcome.Saved(if (renamed) newName else null)
    }

    /**
     * Capa escolhida na galeria, pronta para entrar no arquivo: JPEG ou PNG de até 1200 px e 2 MB
     * passam como estão; o resto vira um JPEG de até 1200 px.
     */
    suspend fun coverFrom(context: Context, uri: Uri): TagEditor.Cover.Set? = withContext(Dispatchers.IO) {
        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytesLimited(25L * 1024 * 1024) }
        }.getOrNull() ?: return@withContext null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
        val mime = TagEditor.imageMime(bytes)
        if (mime != null && bytes.size <= 2 * 1024 * 1024 && maxOf(bounds.outWidth, bounds.outHeight) <= 1200) {
            return@withContext TagEditor.Cover.Set(bytes, mime)
        }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1200) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return@withContext null
        val k = 1200f / maxOf(decoded.width, decoded.height)
        val bmp = if (k < 1f) decoded.scale((decoded.width * k).toInt().coerceAtLeast(1), (decoded.height * k).toInt().coerceAtLeast(1), filter = true) else decoded
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
        TagEditor.Cover.Set(out.toByteArray(), "image/jpeg")
    }

    // ── Peças ──

    private fun workDir(context: Context, name: String): File =
        File(context.cacheDir, "onda-$name").apply { deleteRecursively(); mkdirs() }

    private fun copyInto(context: Context, uri: Uri, from: File): Boolean {
        val out = context.contentResolver.openOutputStream(uri, "wt") ?: return false
        out.use { o ->
            from.inputStream().use { it.copyTo(o, 256 * 1024) }
            o.flush()
            (o as? java.io.FileOutputStream)?.fd?.let { runCatching { it.sync() } }
        }
        return true
    }

    private fun digest(input: InputStream?): String {
        requireNotNull(input)
        val md = MessageDigest.getInstance("SHA-256")
        input.use { s ->
            val buf = ByteArray(256 * 1024)
            while (true) {
                val n = s.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * Resumo de todos os quadros de áudio que o Android extrai do arquivo (conteúdo e tempo de
     * cada um). Igual nos dois arquivos = o som não mudou.
     */
    private fun audioDigest(file: File): String {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(file.path)
            val track = (0 until ex.trackCount).firstOrNull {
                ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: error("sem faixa de áudio")
            ex.selectTrack(track)
            val md = MessageDigest.getInstance("SHA-256")
            val buf = ByteBuffer.allocate(1 shl 20)
            val chunk = ByteArray(1 shl 20)
            var frames = 0L
            while (true) {
                buf.clear()
                val n = ex.readSampleData(buf, 0)
                if (n < 0) break
                buf.get(chunk, 0, n)
                md.update(chunk, 0, n)
                md.update(ex.sampleTime.toString().toByteArray())
                frames++
                ex.advance()
            }
            check(frames > 0) { "nenhum quadro" }
            return "$frames:" + md.digest().joinToString("") { "%02x".format(it) }
        } finally {
            ex.release()
        }
    }

    /** Último recurso: deixa a cópia do original nas Músicas do app, para não perder nada. */
    private fun keepBackup(context: Context, original: File, name: String): String {
        val dir = context.getExternalFilesDir(android.os.Environment.DIRECTORY_MUSIC) ?: context.filesDir
        val target = File(dir, "backup-$name")
        runCatching { original.copyTo(target, overwrite = true) }
        return target.path
    }

    private suspend fun scan(context: Context, path: String) {
        withTimeoutOrNull(8_000) {
            suspendCancellableCoroutine { cont ->
                MediaScannerConnection.scanFile(context.applicationContext, arrayOf(path), null) { _, _ ->
                    if (cont.isActive) cont.resume(Unit)
                }
            }
        }
    }

    private fun InputStream.readBytesLimited(max: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = read(buf)
            if (n < 0) break
            total += n
            if (total > max) error("imagem grande demais")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}
