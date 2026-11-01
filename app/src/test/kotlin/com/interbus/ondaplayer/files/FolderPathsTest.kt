package com.interbus.ondaplayer.files
import org.junit.Assert.*
import org.junit.Test
class FolderPathsTest {
    @Test fun onlyDescendantsCanBeRemapped() {
        assertEquals("/music/new/sub/a.flac",FolderPaths.movedPath("/music/old","/music/new","/music/old/sub/a.flac"))
        assertFalse(FolderPaths.contains("/music/a","/music/abc"))
        assertTrue(FolderPaths.contains("/music/a","/music/a/sub"))
        try { FolderPaths.movedPath("/music/a","/music/new","/music/abc/file.flac");fail() } catch(_:IllegalArgumentException) {}
    }
    @Test fun unsafeNamesAndTraversalAreRejected() {
        for(name in listOf("", ".", "..", "a/b", "a\\b", " a ", "a\u0000b")) assertFalse(name,FolderPaths.validName(name))
        assertTrue(FolderPaths.validName("meus forró"))
        try { FolderPaths.documentPath("primary:Music/../Android");fail() } catch(_:IllegalArgumentException) {}
        assertEquals("/storage/emulated/0/Music/forró",FolderPaths.documentPath("primary:Music/forró"))
        assertEquals("/storage/1234-5678/Music",FolderPaths.documentPath("1234-5678:Music"))
    }
}
