package com.interbus.ondaplayer

import android.media.AudioDeviceInfo
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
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

/** Configurações 2.0: stored options, pure policies and the settings screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SettingsV2RulesTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test fun defaultsAndValidationKeepOlderPreferencesUntouched() {
        OndaSettings.reset(context)
        val audio = context.getSharedPreferences(AudioPreferences.FILE, 0).edit().putBoolean("normalize", false).commit()
        assertTrue(audio)
        val snap = OndaSettings.snapshot(context)
        assertFalse(snap.getBoolean("pauseFade")); assertEquals(400, snap.getInt("pauseFadeMs")); assertTrue(snap.getBoolean("pauseOnDisconnect"))
        assertEquals("agora", snap.getString("homeStyle")); assertEquals("original", snap.getString("appIcon")); assertTrue(snap.getBoolean("resumeLast"))
        assertEquals(listOf("sua", "home", "files", "settings"), snap.getJSONArray("hotbar").let { a -> (0 until a.length()).map { a.getString(it) } })
        assertTrue(OndaSettings.set(context, "pauseFadeMs", 1234)); assertEquals(1200, OndaSettings.number(context, OndaSettings.PAUSE_FADE_MS))
        assertTrue(OndaSettings.set(context, "pauseFadeMs", 99999)); assertEquals(2000, OndaSettings.number(context, OndaSettings.PAUSE_FADE_MS))
        assertFalse(OndaSettings.set(context, "homeStyle", "outro")); assertFalse(OndaSettings.set(context, "nope", true)); assertFalse(OndaSettings.set(context, "autoplay", "sim"))
        assertTrue(OndaSettings.set(context, "language", "es")); assertEquals("es", OndaSettings.choice(context, OndaSettings.LANGUAGE))
        OndaSettings.reset(context)
        assertEquals("system", OndaSettings.choice(context, OndaSettings.LANGUAGE))
        // Reset only clears its own file.
        assertFalse(context.getSharedPreferences(AudioPreferences.FILE, 0).getBoolean("normalize", true))
    }

    @Test fun hotbarAlwaysKeepsSettingsAndAtMostFive() {
        assertEquals(listOf("home", "settings"), OndaSettings.cleanHotbar(listOf("settings", "home", "home", "zzz")))
        assertEquals(5, OndaSettings.cleanHotbar(listOf("sua", "home", "pastas", "files", "player", "labs")).size)
        assertEquals("settings", OndaSettings.cleanHotbar(listOf("labs", "settings", "sua")).last())
        assertTrue(OndaSettings.set(context, OndaSettings.HOTBAR, JSONArray(listOf("labs", "player"))))
        assertEquals(listOf("labs", "player", "settings"), OndaSettings.hotbar(context))
        OndaSettings.reset(context)
    }

    @Test fun novoOndaCardsAndOneHome() {
        OndaSettings.reset(context)
        assertEquals(emptyList<String>(), AgoraStore.cards(context))
        assertEquals(listOf("todas", "pastas", "playlists", "favoritas"), AgoraStore.FIXED_CARDS)
        assertEquals("agora", OndaSettings.clean(OndaSettings.HOME_STYLE, "resumido"))
        assertFalse(OndaSettings.set(context, "homeStyle", "pastas"))
        AgoraStore.setCards(context, listOf("flac", "nope", "todas", "pro", "flac"))
        assertEquals(listOf("flac", "pro"), AgoraStore.cards(context))
        assertEquals("all", AgoraStore.CARD_LIST["todas"]); assertNull(AgoraStore.CARD_LIST["pro"])
        assertEquals("""{"kind":"artist","key":"gorillaz","id":"t1"}""", AgoraStore.playKey("artist", "gorillaz", "t1"))
        assertEquals("""{"kind":"all","key":"","shuffle":true}""", AgoraStore.playKey("all", shuffle = true))
        val nav = AgoraNav(); assertFalse(nav.pop()); nav.push(AgoraPage("artist", "x")); nav.push(AgoraPage("album", "y"))
        assertEquals("album", nav.top?.kind); assertTrue(nav.pop()); assertEquals("artist", nav.top?.kind)
        assertEquals("SÁBADO · 20:47", agoraEyebrow(java.time.LocalDateTime.of(2026, 10, 31, 20, 47)))
        assertEquals("6 h 40 min", agoraDuration(24_000_000)); assertEquals("2 h", agoraDuration(7_200_000)); assertEquals("5 min", agoraDuration(300_000))
        val week = agoraWeek(org.json.JSONObject("""{"totalMs":24000000,"tracks":[{"id":"t1","title":"Until I Know","artist":"Panchiko","plays":12}],"series":[{"ms":1},{"ms":2}]}"""))!!
        assertEquals("Until I Know", week.title); assertEquals(12L, week.plays); assertEquals(listOf(1L, 2L), week.days)
        assertNull(agoraWeek(org.json.JSONObject("""{"error":"unavailable"}""")))
        // Organizar o Início: unknown/duplicate sections dropped; missing ones come back visible at their default place.
        assertEquals(listOf("sua" to true, "library" to true, "labs" to false, "folders" to true, "cards" to true),
            AgoraStore.cleanSections("""[{"id":"labs","on":false},{"id":"cards"},{"id":"x"},{"id":"cards","on":false}]""").map { it.id to it.on })
        assertEquals(AgoraStore.SECTIONS_DEFAULT, AgoraStore.cleanSections("nope"))
        assertEquals(listOf("b", "a", "c"), AgoraStore.moved(listOf("a", "b", "c"), 1, -1))
        assertEquals(listOf("a", "b", "c"), AgoraStore.moved(listOf("a", "b", "c"), 0, -1))
        assertFalse(AgoraStore.libraryOpen(context)); AgoraStore.setLibraryOpen(context, true); assertTrue(AgoraStore.libraryOpen(context))
        OndaSettings.reset(context)
        assertEquals(AgoraStore.CARDS_DEFAULT, AgoraStore.cards(context))
    }

    @Test fun headphonesPauseFadeAndLongPress() {
        val rules = HeadsetPolicy.Rules(resumeBluetooth = true, resumeWired = false, onlyIfCaused = true)
        assertEquals(HeadsetPolicy.Kind.BLUETOOTH, HeadsetPolicy.kind(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP))
        assertEquals(HeadsetPolicy.Kind.WIRED, HeadsetPolicy.kind(AudioDeviceInfo.TYPE_WIRED_HEADPHONES))
        assertEquals(HeadsetPolicy.Kind.OTHER, HeadsetPolicy.kind(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER))
        assertTrue(HeadsetPolicy.shouldResume(rules, HeadsetPolicy.Kind.BLUETOOTH, playing = false, hasTrack = true, pausedByDisconnect = true))
        assertFalse(HeadsetPolicy.shouldResume(rules, HeadsetPolicy.Kind.BLUETOOTH, false, true, pausedByDisconnect = false))
        assertTrue(HeadsetPolicy.shouldResume(rules.copy(onlyIfCaused = false), HeadsetPolicy.Kind.BLUETOOTH, false, true, false))
        assertFalse(HeadsetPolicy.shouldResume(rules, HeadsetPolicy.Kind.WIRED, false, true, true))
        assertFalse(HeadsetPolicy.shouldResume(rules, HeadsetPolicy.Kind.BLUETOOTH, playing = true, hasTrack = true, pausedByDisconnect = true))
        assertTrue(HeadsetPolicy.blockSystemPlay(true, true, 1000, headsetConnected = false))
        assertFalse(HeadsetPolicy.blockSystemPlay(true, true, 1000, headsetConnected = true))
        assertFalse(HeadsetPolicy.blockSystemPlay(true, true, HeadsetPolicy.SPEAKER_GUARD_MS + 1, false))
        assertFalse(HeadsetPolicy.blockSystemPlay(false, true, 1000, false))

        assertEquals(0f, PauseFadePolicy.gain(0, 400, fadingIn = true), 1e-6f); assertEquals(1f, PauseFadePolicy.gain(400, 400, true), 1e-6f)
        assertEquals(1f, PauseFadePolicy.gain(0, 400, fadingIn = false), 1e-6f); assertEquals(0f, PauseFadePolicy.gain(400, 400, false), 1e-6f)
        assertTrue(PauseFadePolicy.gain(200, 400, true) > .5f)

        assertEquals(40_000L, HoldPolicy.seekTarget(30_000, 200_000, 10, forward = true))
        assertEquals(0L, HoldPolicy.seekTarget(4_000, 200_000, 10, forward = false))
        assertEquals(199_000L, HoldPolicy.seekTarget(195_000, 200_000, 10, forward = true))
        // Lyrics clock: a snapshot a little behind never moves the highlight back while playing (no "piscadinha").
        assertEquals(10_500L, PlayerLyricClock.steady(10_500, 10_100, advancing = true))
        assertEquals(9_000L, PlayerLyricClock.steady(10_500, 9_000, advancing = true))
        assertEquals(10_100L, PlayerLyricClock.steady(10_500, 10_100, advancing = false))
        // Bateria: the lyrics sleep until the next verse starts or ends.
        val verses = listOf(PlayerLyrics.Line(1_000, "a"), PlayerLyrics.Line(4_000, "b", rest = 6_000), PlayerLyrics.Line(9_000, "c"))
        assertEquals(1_000L, PlayerLyricClock.wait(verses, 2_500, 1f)) // never more than 1 s
        assertEquals(500L, PlayerLyricClock.wait(verses, 3_500, 1f))
        assertEquals(1_000L, PlayerLyricClock.wait(verses, 5_000, 1f))
        assertEquals(500L, PlayerLyricClock.wait(verses, 5_000, 2f))
        assertEquals(1_000L, PlayerLyricClock.wait(verses, 9_500, 1f))
        assertEquals(16L, PlayerLyricClock.wait(verses, 3_999, 1f))
        // Hotbar: only known WebView buttons become native buttons, in order.
        val bar = HotbarModel.items(JSONObject().put("items", JSONArray(listOf(
            JSONObject().put("id", "section-home").put("label", "Início").put("active", true),
            JSONObject().put("id", "evil").put("label", "x"),
            JSONObject().put("id", "nav-player-cover").put("label", "Abrir o player"),
            JSONObject().put("id", "nav-shortcut-labs").put("label", "Labs")))))
        assertEquals(listOf("home", "cover", "labs"), bar.map { it.kind }); assertTrue(bar.first().active)
    }

    @Test fun widgetStyleAndUpNext() {
        assertEquals(240, OndaWidgetStyle.alpha(0)); assertEquals(120, OndaWidgetStyle.alpha(50)); assertEquals(48, OndaWidgetStyle.alpha(200))
        val dark = OndaWidgetStyle.mix(250, 200, 40, light = false)
        val lum = (0.2126 * (dark shr 16 and 255) + 0.7152 * (dark shr 8 and 255) + 0.0722 * (dark and 255)) / 255
        assertTrue(lum <= .2)
        assertTrue((OndaWidgetStyle.mix(10, 10, 10, light = true) and 255) > 180)
        val queue = JSONArray((1..5).map { JSONObject().put("id", "t$it").put("title", "Faixa $it").put("artist", "A") })
        assertEquals(listOf("Faixa 3 · A", "Faixa 4 · A", "Faixa 5 · A"), OndaWidgetStyle.upNextTitles(JSONObject().put("id", "t2"), queue))
        assertTrue(OndaWidgetStyle.upNextTitles(JSONObject().put("id", "t5"), queue).isEmpty())
        OndaWidgetStyle.saveShelf(context, JSONArray(listOf(JSONObject().put("kind", "playlist").put("id", "p1").put("name", "Lo-fi"), JSONObject().put("kind", "bad").put("id", "x"))).toString())
        assertEquals(listOf("Lo-fi"), OndaWidgetStyle.shelf(context).map { it.getString("name") })
    }

    @Test fun searchFindsOptionsAcrossPagesInEveryLanguage() {
        val s = SettingsUiState(PlaylistColors(emptyList()), false, "labs")
        val none = object : SettingsActions {
            override fun set(name: String, value: Any) {}; override fun web(key: String, value: Any) {}; override fun click(id: String) {}
            override fun open(target: String) {}; override fun copyDiagnostics() {}; override fun clearCache() {}; override fun reset() {}
            override fun removeFolder(uri: String) {}; override fun restoreFolder(uri: String) {}; override fun pinWidget(kind: String) {}
        }
        val pt = SettingsPages.search("fade", s, none, SettingsText("pt"))
        assertTrue(pt.any { it.page == "audio" && it.title.startsWith("Fade ao pausar") })
        assertTrue(SettingsPages.search("bluetooth", s, none, SettingsText("pt")).any { it.page == "fones" })
        assertTrue(SettingsPages.search("headphones", s, none, SettingsText("en")).any { it.page == "fones" })
        assertTrue(SettingsPages.search("zzzz", s, none, SettingsText("pt")).isEmpty())
        for (page in SettingsPages.ORDER) assertTrue(page, SettingsPages.build(page, s, none, SettingsText("es")).isNotEmpty())
        assertEquals("1,2 s", SettingsText.seconds(1200, "pt")); assertEquals("1.2 s", SettingsText.seconds(1200, "en"))
        assertEquals("1,5 GB", SettingsText.bytes(1610612736L, "pt"))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class SettingsV2ComposeTest {
    @get:Rule val ui = createAndroidComposeRule<OndaComposeLabActivity>()
    private class Recorder(val state: SettingsUiState) : SettingsActions {
        val calls = mutableListOf<String>()
        override fun set(name: String, value: Any) { calls += "set:$name=$value"; if (name == OndaSettings.HOTBAR) state.hotbar = OndaSettings.cleanHotbar((value as JSONArray).let { a -> (0 until a.length()).map { a.getString(it) } }) else state.v2[name] = value }
        override fun web(key: String, value: Any) { calls += "web:$key=$value" }
        override fun click(id: String) { calls += "click:$id" }
        override fun open(target: String) { calls += "open:$target" }
        override fun copyDiagnostics() { calls += "copy"; state.copied = true }
        override fun clearCache() { calls += "clear" }
        override fun reset() { calls += "reset" }
        override fun removeFolder(uri: String) { calls += "remove:$uri" }
        override fun restoreFolder(uri: String) { calls += "restore:$uri" }
        override fun pinWidget(kind: String) { calls += "pin:$kind" }
    }

    @Test fun hubOpensPagesTogglesAndEditsTheHotbar() {
        val state = SettingsUiState(PlaylistColors(emptyList()), false, "labs").apply {
            version = "1.0.3"; build = 42; v2["language"] = "pt"
            web = JSONObject().put("values", JSONObject().put("theme", "dark").put("normalize", true))
        }
        val actions = Recorder(state)
        ui.runOnIdle { ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent { SettingsScreen(state, actions) } }
        ui.onNodeWithText("Configurações").assertExists()
        ui.onNodeWithTag("settings-audio").performClick()
        ui.onNodeWithText("Fade ao pausar e retomar").performClick()
        ui.runOnIdle { assertTrue(actions.calls.contains("set:pauseFade=true")) }
        ui.onNodeWithText("Duração do fade").assertExists()
        ui.onNodeWithText("Onda AudioLab").assertExists()
        ui.onNodeWithText("Desligado").performClick()
        ui.runOnIdle { assertTrue(actions.calls.contains("set:equalizer=off")) }
        ui.onNodeWithContentDescription("Voltar para Configurações").performClick()
        ui.onNodeWithTag("settings-aparencia").performScrollTo().performClick()
        // Novo Onda: one Home, no hotbar — Aparência has no style picker and no hotbar editor.
        ui.onNodeWithText("Onda Clássico").assertDoesNotExist()
        ui.onNodeWithContentDescription("Configurações fica sempre na hotbar").assertDoesNotExist()
        ui.onNodeWithText("Onda Smile").performScrollTo().performClick()
        ui.runOnIdle { assertTrue(actions.calls.contains("set:appIcon=smile")) }
    }

    @Test fun languageAndResetConfirmation() {
        val state = SettingsUiState(PlaylistColors(emptyList()), false, "standard").apply { page = "idioma"; v2["language"] = "pt" }
        val actions = Recorder(state)
        ui.runOnIdle { ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent { SettingsScreen(state, actions) } }
        ui.onNodeWithText("English").performClick()
        ui.onNodeWithText("Language").assertExists()
        ui.runOnIdle { state.page = "dados" }
        ui.onNodeWithText("Reset settings").performScrollTo()
        ui.onNodeWithContentDescription("Reset: Reset settings").performScrollTo().performClick()
        ui.onNodeWithText("Reset settings?").assertExists()
        ui.onNodeWithText("Cancel").performClick()
        ui.runOnIdle { assertFalse(state.confirmReset); assertFalse(actions.calls.contains("reset")) }
        ui.onNodeWithContentDescription("Reset: Reset settings").performScrollTo().performClick()
        ui.onAllNodesWithText("Reset")[1].performClick()
        ui.runOnIdle { assertTrue(actions.calls.contains("reset")) }
    }
}
