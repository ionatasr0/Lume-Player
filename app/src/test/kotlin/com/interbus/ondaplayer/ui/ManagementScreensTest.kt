package com.interbus.ondaplayer.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.interbus.ondaplayer.data.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],qualifiers="w390dp-h960dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ManagementScreensTest {
    @get:Rule val compose=createComposeRule()
    private lateinit var view: android.view.View
    private val noop: ()->Unit = {}
    private fun track(id: Long=1,title: String="Enjoy the Silence",artist: String="Depeche Mode",duration:Long=255000)=
        Track(id,title,artist,"Álbum",0,duration,1,1990,"/Música/forró","meus forró","audio/flac",0,"/storage/emulated/0/Música/forró/$id.flac")
    private fun capture(name: String) {
        val bounds=compose.onNodeWithTag("management").fetchSemanticsNode().boundsInRoot
        val bitmap=android.graphics.Bitmap.createBitmap(bounds.width.toInt(),bounds.height.toInt(),android.graphics.Bitmap.Config.ARGB_8888)
        compose.runOnIdle {
            val canvas=android.graphics.Canvas(bitmap)
            canvas.translate(-bounds.left,-bounds.top)
            view.draw(canvas)
        }
        assertEquals(390,bitmap.width);assertEquals(844,bitmap.height)
        val dir=File("build/reports/management-screens").apply { mkdirs() }
        File(dir,"$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) }
    }
    @Test fun songMenuMatchesFrameAndDispatchesActualActions() {
        var deleted=false;var next=false
        compose.setContent { view=LocalView.current; OndaTheme { Box(Modifier.requiredSize(390.dp,844.dp).testTag("management")) {
            TrackManagementContent(track(),false,{next=true},noop,noop,noop,noop,noop,noop,noop,noop,{deleted=true},noop,sampleRate=44100)
        } } }
        capture("song-options")
        compose.onNodeWithText("Tocar a seguir").performClick();assertTrue(next)
        compose.onNodeWithText("Excluir do dispositivo").performScrollTo().performClick();assertTrue(deleted)
    }
    @Test fun folderMenuMatchesFrameAndOffersAllRequestedOperations() {
        var moved=false;var pinned=false
        val first=listOf(track(),track(2,"Xote dos Milagres","Falamansa"),track(3,"Asa Branca","Luiz Gonzaga"))
        val tracks=first+(4L..37L).map { track(it,duration=213971) }
        val folder=Folder("/Música/forró","meus forró",tracks)
        compose.setContent { view=LocalView.current; OndaTheme { Box(Modifier.requiredSize(390.dp,844.dp).testTag("management")) {
            FolderManagementContent(folder,UserData(),{},noop,noop,{moved=true},noop,noop,noop,{pinned=true},noop)
        } } }
        capture("folder-options")
        compose.onNodeWithText("Mover pasta").performClick();assertTrue(moved)
        compose.onNodeWithText("Fixar na Home").performClick();assertTrue(pinned)
    }
}
