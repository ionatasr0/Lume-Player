package com.interbus.ondaplayer

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Objetivo 3: o caminho Android de verdade (ParcelFileDescriptor) numa cópia guardada pelo Onda. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MusicFileAccessTest {
    private val fixtures = File(System.getProperty("onda.projectDir") ?: "..", "tests/fixtures/flac")

    @Test fun ownedCopyIsEditedInsideTheFileAndDeletingOnlyLeavesTheLibrary() {
        val context = RuntimeEnvironment.getApplication()
        val id = "copy-test"
        val file = MainActivity.musicFile(context, id).apply { parentFile!!.mkdirs() }
        fixtures.resolve("flac-24-48000.flac").copyTo(file, overwrite = true)
        val access = MusicFileAccess(context, id)
        val target = access.target()
        assertTrue(target is MusicFileAccess.Target.Plain && target.owned)
        assertEquals(MusicFileAccess.Need.None, access.writeNeed(target!!))
        val info = access.info(target)
        assertEquals(TagFormat.FLAC, info.format)
        assertTrue(info.owned)
        val values = TagValues("Água", "Elis", "Disco", "", "2", "1974", "MPB")
        val outcome = access.writeTags(target, values)
        assertNotNull(outcome.record)
        assertEquals(values, access.info(target).tags)
        // Excluir uma cópia do Onda não apaga nada fora do app: quem remove é a biblioteca.
        access.delete(target)
        assertTrue(file.isFile)
    }
}
