package com.interbus.ondaplayer

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w390dp-h844dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class LibraryOverviewComposeTest {
    @get:Rule val ui=createAndroidComposeRule<OndaDeviceInfoActivity>()
    @Test fun nativeOverviewUsesRequiredOrderThemesStableFolderAndPlaylistActions() {
        val events=mutableListOf<String>()
        val model=JSONObject("""{"folders":[{"name":"Minhas músicas","location":{"kind":"tree","treeUri":"content://provider/tree/opaque","documentId":"opaque-child"}}],"playlists":[{"id":"p-keep","name":"Minha playlist","count":3}]}""")
        for(theme in listOf("dark","classic","light")){
            ui.runOnIdle {ui.activity.findViewById<ComposeView>(R.id.onda_device_info).setContent {Overview(model,theme,{action,item->events.add(action+":"+item.optString("id"))},{events.add("folder-menu")})}}
            ui.onNodeWithText("Pastas favoritas").assertExists();ui.onNodeWithText("Playlists do usuário").assertExists()
            assertTrue(ui.onNodeWithText("Pastas favoritas").fetchSemanticsNode().positionInRoot.y<ui.onNodeWithText("Playlists do usuário").fetchSemanticsNode().positionInRoot.y)
            ui.onNodeWithText("Minhas músicas").performClick();assertEquals("folder:",events.last())
            ui.onNodeWithText("Minha playlist").performClick();assertEquals("playlist:p-keep",events.last())
            ui.onNodeWithContentDescription("Editar Minha playlist").performClick();assertEquals("editPlaylist:p-keep",events.last())
            ui.runOnIdle {val view=ui.activity.findViewById<ComposeView>(R.id.onda_device_info);val bitmap=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888);view.draw(Canvas(bitmap));val path=File(System.getProperty("onda.projectDir"),"app/build/reports/integrated-library/$theme.png");path.parentFile!!.mkdirs();path.outputStream().use {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()}
        }
        ui.onNodeWithText("Todas as músicas").performScrollTo().performClick();assertEquals("navigate:",events.last());ui.onNodeWithText("Vídeos").assertDoesNotExist()
    }
    @Test fun nativeModeDialogPersistsOnlyConfirmedChoiceAndDoesNotForceAutomaticInclusion() {
        val events=java.util.concurrent.LinkedBlockingQueue<JSONObject>();lateinit var host: LibraryExperienceHost
        ui.runOnIdle {
            val root=android.widget.FrameLayout(ui.activity);val web=android.webkit.WebView(ui.activity)
            root.addView(web);ui.activity.setContentView(root);host=LibraryExperienceHost(ui.activity,root,web){events.add(it)};host.mode("dark")
        }
        ui.onNodeWithText("À sua escolha").performScrollTo().performClick()
        ui.onNodeWithText("Confirmar escolha").performScrollTo().performClick()
        ui.waitUntil(5000){org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();events.any {it.optString("type")=="mode"}}
        assertEquals("manual",LibraryModeStore(ui.activity).mode())
        ui.runOnIdle {host.mode("light")}
        ui.onNodeWithText("Adicionar todos os arquivos de áudio automaticamente").performScrollTo().performClick()
        ui.onNodeWithText("Fechar").performScrollTo().performClick()
        assertEquals("manual",LibraryModeStore(ui.activity).mode())
        ui.runOnIdle {host.close()}
    }
    @Test fun nativeFolderEditorChangesOnlyDisplayNameWithoutAddingMusicOrFavorite() {
        val events=java.util.concurrent.LinkedBlockingQueue<JSONObject>();lateinit var host: LibraryExperienceHost
        val item=JSONObject("""{"name":"Music","location":{"kind":"media","volume":"external_primary","path":"Music/"}}""")
        ui.runOnIdle {val root=android.widget.FrameLayout(ui.activity);val web=android.webkit.WebView(ui.activity);root.addView(web);ui.activity.setContentView(root);host=LibraryExperienceHost(ui.activity,root,web){events.add(it)};host.folder(item.toString(),"classic")}
        ui.onNodeWithText("Editar pasta").performScrollTo().performClick()
        ui.onNodeWithContentDescription("Nome da pasta no Onda").performTextReplacement("Forró do Jooj")
        ui.onNodeWithText("Salvar nome").performScrollTo().performClick()
        ui.waitUntil(5000){org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();events.any {it.optString("type")=="folders"}}
        assertEquals("Forró do Jooj",FolderPresentation.name(ui.activity,item));withExplorerRepository(ui.activity){assertEquals(0,it.saved().length())}
        ui.runOnIdle {host.close()}
    }

    @Test fun nativeTrackInformationShowsRealFieldsAndLeavesUnknownTechnicalValuesUnknown() {
        lateinit var host: LibraryExperienceHost
        ui.runOnIdle {val root=android.widget.FrameLayout(ui.activity);val web=android.webkit.WebView(ui.activity);root.addView(web);ui.activity.setContentView(root);host=LibraryExperienceHost(ui.activity,root,web){};host.information("""{"id":"song","title":"Minha faixa","artist":"Artista","album":"Álbum","duration":125,"format":"FLAC","sampleRate":96000,"bitDepth":24,"nativeSource":{"uri":"content://media/external/audio/media/1"}}""","dark")}
        ui.onNodeWithText("Minha faixa").assertExists();ui.onNodeWithText("2:05").assertExists();ui.onNodeWithText("96 kHz").performScrollTo().assertExists();ui.onNodeWithText("24 bits").performScrollTo().assertExists()
        ui.runOnIdle {host.close()}
    }

}
