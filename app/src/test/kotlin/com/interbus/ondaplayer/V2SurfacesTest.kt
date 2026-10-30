package com.interbus.ondaplayer

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/** Rules behind the V2 Labs, track info and lyrics surfaces (org.json needs Robolectric). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class V2RulesTest {
    @Test fun labConfigRoundTripsTheSameJsonAsTheWebView(){
        val basic=LabConfig.basic(JSONObject().put("enabled",true).put("gains",JSONArray(listOf(1,2,3,4,5,6,7,8,9,10))).put("bassDb",3).put("preset","custom"))
        assertTrue(basic.enabled);assertFalse(basic.pro);assertEquals(10,basic.gains.size);assertEquals(3.0,basic.bassDb,0.0)
        val json=basic.json();assertFalse(json.getBoolean("pro"));assertEquals(10,json.getJSONArray("gains").length())
        val stored=DspConfigStore.json(DspConfigStore.clean(json));assertEquals(5.0,stored.getJSONArray("gains").getDouble(4),0.0)

        val none=LabConfig.pro(JSONObject().put("pro",false))
        assertEquals(16,none.bandCount);assertFalse(none.enabled);assertTrue(none.gains.all{it==0.0})
        val edited=none.copy(enabled=true).withHandle(3,20.0).asParametric()
        assertEquals(12.0,edited.filters[3].gain,0.0);assertEquals("parametric",edited.json().getString("mode"))
        val cleaned=DspConfigStore.clean(edited.json());assertTrue(cleaned.pro);assertEquals(16,cleaned.size())
        val back=LabConfig.pro(DspConfigStore.json(cleaned));assertTrue(back.parametric);assertEquals(12.0,back.filters[3].gain,1e-9)
        assertEquals(31,back.asGraphic(31).gains.size)
    }
    @Test fun responseMatchesGainsAndLabelsArePortuguese(){
        val flat=LabMath.response(LabConfig())
        assertTrue(flat.all{kotlin.math.abs(it)<1e-9})
        val boost=LabMath.response(LabConfig(gains=List(10){if(it==5)6.0 else 0.0}),48000,200)
        assertEquals(6.0,boost.maxOrNull()!!,.3)
        assertEquals("1,3k",LabMath.shortHz(1250.0));assertEquals("126",LabMath.shortHz(125.9));assertEquals("−1,5",LabMath.signed(-1.5))
        assertEquals("0,80×",LabMath.speedLabel(.8));assertEquals(2.0,LabMath.speed(3.0),0.0);assertEquals("6 s",fadeLabel(6000));assertEquals("2,5 s",fadeLabel(2500))
        val tone=ShortArray(4096){i->val n=i/2;(kotlin.math.sin(2*Math.PI*1000*n/48000.0)*16000).toInt().toShort()}
        val db=LabMath.spectrum(tone);val peak=db.indices.maxByOrNull{db[it]}!!
        assertEquals(1000.0,peak*48000.0/2048,48000.0/2048)
    }
    @Test fun trackFactsReadSizeBitrateFolderAndLossless(){
        val track=JSONObject().put("format","FLAC").put("sampleRate",44100).put("bitDepth",16).put("channels",2).put("fileSize","24200672")
            .put("fileName","Fleetwood Mac - Oh Daddy.flac").put("path","Minhas Musicas/FLAC/Fleetwood Mac - Oh Daddy.flac")
        val f=TrackFacts.from(track,236f,"FLAC • 44.1 kHz • 16 bits")
        assertEquals("FLAC",f.format);assertEquals("44,1 kHz · 16 bits · Estéreo",f.spec);assertTrue(f.lossless)
        assertEquals("23,1 MB",f.size);assertEquals("820 kbps",f.bitrate);assertEquals("Minhas Musicas › FLAC",f.folder);assertEquals("3:56",f.duration)
        assertEquals("24.200.672 bytes",f.bytes)
        assertFalse(TrackFacts.from(JSONObject().put("fileName","a.mp3"),10f,"").lossless)
        assertEquals("+0,5 s",lyricShift(.5f));assertEquals("−1,0 s",lyricShift(-1f));assertEquals("0,0 s",lyricShift(0f))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w390dp-h844dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class V2SurfacesComposeTest {
    @get:Rule val ui=createAndroidComposeRule<OndaComposeLabActivity>()
    private class Recorder:LabsActions{
        val commands=mutableListOf<JSONObject>();var closed=false
        override fun command(value:JSONObject){commands.add(value)}
        override fun presets(operation:String,payload:JSONObject)=JSONObject().put("presets",JSONArray())
        override fun message(text:String){}
        override fun copy(text:String){}
        override fun paste()=""
        override fun spectrum(enabled:Boolean):Pair<ShortArray,Int>?=null
        override fun close(){closed=true}
    }
    @Test fun labsPageSendsEqualizerFadeAndOpensPro(){
        val state=LabsUiState(PlaylistColors(emptyList()),true,false).apply{snapshot=JSONObject().put("status","OFF").put("gains",JSONArray(List(10){0}))}
        val actions=Recorder()
        ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{OndaLabsScreen(state,actions)}}
        ui.onNodeWithText("Onda Labs").assertExists()
        ui.onNodeWithContentDescription("Equalizador").performClick()
        ui.runOnIdle{val last=actions.commands.last();assertEquals("audioLab",last.getString("action"));assertTrue(last.getJSONObject("settings").getBoolean("enabled"));assertFalse(last.getJSONObject("settings").getBoolean("pro"))}
        ui.onNodeWithText("Graves suaves").performScrollTo().performClick()
        ui.runOnIdle{assertEquals(4.0,actions.commands.last().getJSONObject("settings").getJSONArray("gains").getDouble(0),0.0)}
        ui.onNodeWithContentDescription("Fade de saída").performScrollTo().performClick()
        ui.runOnIdle{val last=actions.commands.last();assertEquals("fade",last.getString("action"));assertTrue(last.getBoolean("enabled"))}
        ui.onNodeWithText("6 s").performScrollTo().performClick()
        ui.runOnIdle{assertEquals(6000,actions.commands.last().getInt("ms"))}
        ui.onNodeWithText("Motor FLAC nativo").performScrollTo().assertExists()
        ui.onNodeWithText("Audio Lab Pro").performScrollTo().performClick()
        ui.runOnIdle{assertEquals("pro",state.page)}
        // The Pro curve is a preview; editing needs the dedicated screen.
        ui.onNodeWithText("Paramétrico").assertDoesNotExist()
        val before=actions.commands.size
        ui.onNodeWithContentDescription("Prévia da curva do equalizador").performClick()
        ui.runOnIdle{assertEquals(before,actions.commands.size);assertEquals("pro",state.page)}
        ui.onNodeWithText("Abrir equalizador").performScrollTo().performClick()
        ui.runOnIdle{assertEquals("pro-eq",state.page)}
        ui.onNodeWithText("Paramétrico").performClick()
        ui.runOnIdle{assertEquals("parametric",actions.commands.last().getJSONObject("settings").getString("mode"))}
        ui.onNodeWithText("Adicionar filtro").performScrollTo().assertExists()
        ui.onNodeWithText("Desfazer").performScrollTo().performClick()
        ui.runOnIdle{assertNotEquals("parametric",actions.commands.last().getJSONObject("settings").optString("mode"))}
        ui.onNodeWithText("Concluir").performClick()
        ui.runOnIdle{assertEquals("pro",state.page)}
        ui.onNodeWithText("Manter").performScrollTo().assertExists()
        ui.onNodeWithContentDescription("Voltar para o Onda Labs").performScrollTo().performClick()
        ui.runOnIdle{assertEquals("labs",state.page)}
        ui.onNodeWithContentDescription("Voltar").performScrollTo().performClick()
        ui.runOnIdle{assertTrue(actions.closed)}
    }
    @Test fun lyricsCloseSitsWhereLyricsWasOpened(){
        var lyrics by mutableStateOf<PlayerLyricText?>(null);val actions=mutableListOf<String>()
        ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
            ExpandedPlayerScreen(ExpandedPlayerState("a","Song","Artist"),null,null,Color.Black,Color.Black,Color.White,"Library",motion=false,onAction={actions.add(it)},onSeek={},onClose={},lyrics=lyrics)
        }}
        val open=ui.onNodeWithContentDescription("Letras").getUnclippedBoundsInRoot()
        ui.onNodeWithContentDescription("Letras").performClick();ui.runOnIdle{assertEquals("lyrics",actions.last());lyrics=PlayerLyricText("[00:00]Verso","LRC",false)}
        val close=ui.onNodeWithContentDescription("Voltar à capa").getUnclippedBoundsInRoot()
        assertEquals(open,close)
        ui.onNodeWithContentDescription("Voltar à capa").performClick();ui.runOnIdle{assertEquals("close-lyrics",actions.last())}
    }
}
