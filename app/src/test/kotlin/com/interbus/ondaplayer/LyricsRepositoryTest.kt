package com.interbus.ondaplayer

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.io.File
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class LyricsRepositoryTest {
    private lateinit var context: Context
    private lateinit var repo: LyricsRepository
    private lateinit var provider: LyricsProvider
    private val tree = DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents", "primary:Music")
    private val uri = DocumentsContract.buildDocumentUriUsingTree(tree, "primary:Music/song.flac")
    private var id = ""
    @Before fun setup() {
        context = RuntimeEnvironment.getApplication(); repo = LyricsRepository(context)
        provider = LyricsProvider(); provider.attachInfo(context, ProviderInfo().apply { authority = tree.authority })
        ShadowContentResolver.registerProviderInternal(tree.authority, provider)
        provider.music = File(context.cacheDir, "song.flac").apply { writeBytes(this@LyricsRepositoryTest.javaClass.getResourceAsStream("/lyrics/flac-synced.flac")!!.readBytes()) }
        provider.lrc = File(context.cacheDir, "song.lrc").apply { writeText("[00:01.00]Verso local\n[00:02.00]Segundo verso") }
        context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION); NativeMusicFiles.rememberTree(context, tree)
        val record = JSONObject().put("fileName", "song.flac").put("fileSize", provider.music.length()).put("nativeSource", JSONObject().put("provider", "document-tree").put("treeUri", tree.toString()).put("uri", uri.toString()).put("documentId", "primary:Music/song.flac"))
        id = ExternalOpen.register(uri, "audio/flac", "song.flac", provider.music.length(), record)
    }
    @After fun finish() { repo.close(); ExternalOpen.release(id) }
    private fun read(force: Boolean = false): JSONObject {
        val q = LinkedBlockingQueue<JSONObject>(); repo.read(id, force) { q.add(it) }
        return q.poll(5, TimeUnit.SECONDS) ?: error("No lyric response")
    }
    @Test fun temporaryExplorerTrackReadsEmbeddedAndMatchingLrcWithoutImporting() {
        val original = provider.music.readBytes(); val first = read()
        assertTrue(first.getString("synced").isNotEmpty()); assertTrue(first.getString("sidecar").contains("Verso local"))
        read(); assertEquals(1, provider.audioOpens); assertEquals(1, provider.lyricOpens); assertEquals(1, provider.directoryQueries)
        assertTrue(NativeMusicFiles.knownByHash(context).isEmpty()); assertArrayEquals(original, provider.music.readBytes())
        assertNotNull(ExternalOpen.record(id)); ExternalOpen.release(id); assertNull(ExternalOpen.record(id))
    }
    @Test fun explicitRefreshRechecksChangedLrcAndRevokedGrantNeverReturnsCachedLyrics() {
        read(); provider.lrc.writeText("[00:01.00]Letra atualizada"); provider.modified++
        assertTrue(read(true).getString("sidecar").contains("atualizada")); assertEquals(2, provider.lyricOpens)
        context.contentResolver.releasePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val revoked = read(); assertEquals("", revoked.optString("sidecar")); assertTrue(revoked.getJSONArray("warnings").length() > 0)
    }
    @Test fun arbitraryTxtIsNotAutomaticallyUsedAndAbsentLyricsStayAbsent() {
        provider.includeLrc = false
        val value = read(true); assertEquals("", value.getString("sidecar")); assertEquals(0, provider.lyricOpens)
        assertTrue(value.getString("synced").isNotEmpty())
    }
    @Test fun externalAudioWithoutLibraryRecordStillHasEmbeddedLyrics() {
        ExternalOpen.release(id); id = ExternalOpen.register(Uri.fromFile(provider.music), "audio/flac", "song.flac", provider.music.length())
        val value = read(); assertTrue(value.getString("synced").isNotEmpty()); assertEquals("", value.getString("sidecar"))
    }
    @Test fun verifiedPrivateFallbackKeepsEmbeddedLyricsWhenOriginalGrantIsLost() {
        ExternalOpen.release(id); id = "legacy-lyrics"
        val file = MainActivity.musicFile(context, id); file.parentFile!!.mkdirs(); file.writeBytes(provider.music.readBytes())
        val missing = DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents", "other:Music")
        NativeMusicFiles.register(context, JSONObject().put("id", id).put("legacyVerified", true).put("nativeSource", JSONObject().put("provider", "document-tree").put("treeUri", missing.toString()).put("uri", DocumentsContract.buildDocumentUriUsingTree(missing, "other:Music/song.flac").toString())))
        val value = read(); assertTrue(value.getString("synced").isNotEmpty()); assertEquals("", value.getString("sidecar"))
    }
    @Test fun textDecoderRecognizesUtf16BomAndKeepsUtf8AndLatin1() {
        assertEquals("Canção", LocalLyricsText.decode(byteArrayOf(0xff.toByte(), 0xfe.toByte()) + "Canção".toByteArray(Charsets.UTF_16LE)))
        assertEquals("Canção", LocalLyricsText.decode("Canção".toByteArray(Charsets.UTF_8)))
        assertEquals("Canção", LocalLyricsText.decode("Canção".toByteArray(Charsets.ISO_8859_1)))
    }
    class LyricsProvider : ContentProvider() {
        lateinit var music: File; lateinit var lrc: File
        var audioOpens = 0; var lyricOpens = 0; var directoryQueries = 0; var modified = 1000L; var includeLrc = true
        override fun onCreate() = true
        override fun query(uri: Uri, columns: Array<out String>?, selection: String?, args: Array<out String>?, order: String?): Cursor {
            val cols = columns ?: emptyArray(); val c = MatrixCursor(cols)
            val id = DocumentsContract.getDocumentId(uri); val children = uri.lastPathSegment == "children"
            val ids = if (children) { directoryQueries++; if (includeLrc) listOf("primary:Music/song.lrc", "primary:Music/song.txt", "primary:Music2/song.lrc") else listOf("primary:Music/song.txt") } else listOf(id)
            for (doc in ids) c.addRow(cols.map { col -> when (col) {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID -> doc
                OpenableColumns.DISPLAY_NAME -> doc.substringAfterLast('/')
                DocumentsContract.Document.COLUMN_MIME_TYPE -> if (doc == "primary:Music") DocumentsContract.Document.MIME_TYPE_DIR else if (doc.endsWith(".flac")) "audio/flac" else "text/plain"
                OpenableColumns.SIZE -> if (doc.endsWith(".flac")) music.length() else lrc.length()
                DocumentsContract.Document.COLUMN_LAST_MODIFIED -> modified
                else -> 0
            } }.toTypedArray())
            return c
        }
        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            val musicFile = uri.lastPathSegment!!.endsWith(".flac"); if (musicFile) audioOpens++ else lyricOpens++
            return ParcelFileDescriptor.open(if (musicFile) music else lrc, ParcelFileDescriptor.MODE_READ_ONLY)
        }
        override fun getType(uri: Uri): String = "audio/flac"
        override fun insert(uri: Uri, values: ContentValues?): Uri? = error("read only")
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?): Int = error("read only")
        override fun delete(uri: Uri, selection: String?, args: Array<out String>?): Int = error("read only")
    }
}
