package com.interbus.ondaplayer.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.interbus.ondaplayer.data.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],qualifiers="w390dp-h960dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlaylistOrderUiTest {
    @get:Rule val compose=createComposeRule()
    private var backs=0
    private lateinit var view:android.view.View
    private val original=listOf(1L,2L,999L,4L,5L)
    private val tracks=(1L..5L).filter{it!=3L}.map { Track(it,"Faixa $it","Artista","Álbum",0,60000,1,0,"/Music","Music","audio/flac",0) }
    @Before fun setup() {
        RuntimeEnvironment.getApplication().getSharedPreferences("onda_user",0).edit().clear()
            .putString("playlists","""[{"id":7,"name":"Minha playlist","tracks":[1,2,999,4,5]}]""").commit()
        UserStore::class.java.getDeclaredField("ready").apply{isAccessible=true}.setBoolean(UserStore,false)
        UserStore.init(RuntimeEnvironment.getApplication())
    }
    private fun show() {
        val nav=OndaNav({}, {backs++}, {}, {}, {}, {}, {_,_->}, {})
        compose.setContent { view=LocalView.current;OndaTheme {
            CompositionLocalProvider(LocalNav provides nav,LocalBottomSpace provides 24.dp) {
                val user by UserStore.data.collectAsState()
                Box(Modifier.requiredSize(390.dp,844.dp)) { PlaylistOrderScreen(Library(tracks),user,7) }
            }
        } }
    }
    private fun moveFourthAboveSecond() {
        val point=compose.onNodeWithTag("queue_grip_playlist_3",useUnmergedTree=true).fetchSemanticsNode().boundsInRoot.center
        compose.onRoot().performTouchInput { down(point) }
        compose.mainClock.advanceTimeBy(700);compose.waitForIdle()
        compose.onNodeWithTag("queue_row_playlist_3",useUnmergedTree=true).assertIsSelected()
        compose.onRoot().performTouchInput { moveTo(point+Offset(0f,-136f)) }
        compose.mainClock.advanceTimeByFrame()
        compose.onRoot().performTouchInput { up() }
        compose.waitForIdle()
    }
    @Test fun dragEditsOnlyDraftThenConfirmedOrderPersistsAfterReopen() {
        show();moveFourthAboveSecond()
        assertEquals(original,UserStore.data.value.playlists.first().trackIds)
        compose.onNodeWithText("Música indisponível").assertExists()
        compose.onNodeWithText("Salvar alterações").performClick()
        compose.waitUntil(5000) { UserStore.data.value.playlists.first().trackIds==listOf(1L,4L,2L,999L,5L) }
        compose.waitForIdle();assertEquals(1,backs)
        UserStore::class.java.getDeclaredField("ready").apply{isAccessible=true}.setBoolean(UserStore,false)
        UserStore.init(RuntimeEnvironment.getApplication())
        assertEquals(listOf(1L,4L,2L,999L,5L),UserStore.data.value.playlists.first().trackIds)
    }
    @Test fun cancelAfterDraggingLeavesSavedOrderUntouched() {
        show();moveFourthAboveSecond()
        compose.onNodeWithText("Cancelar").performClick()
        assertEquals(1,backs);assertEquals(original,UserStore.data.value.playlists.first().trackIds)
    }
    @Test fun editorUsesExistingIdentityAndExposesNoQueueRemovalOrPlaybackActions() {
        show()
        compose.onNodeWithContentDescription("Tirar da fila").assertDoesNotExist()
        compose.onNodeWithText("Editar sequência").assertExists()
        val bounds=compose.onNodeWithTag("playlist_order").fetchSemanticsNode().boundsInRoot
        val bitmap=android.graphics.Bitmap.createBitmap(bounds.width.toInt(),bounds.height.toInt(),android.graphics.Bitmap.Config.ARGB_8888)
        compose.runOnIdle { val canvas=android.graphics.Canvas(bitmap);canvas.translate(-bounds.left,-bounds.top);view.draw(canvas) }
        val out=File("build/reports/playlists-v2").apply{mkdirs()}
        File(out,"sequence-editor.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) }
    }
}
