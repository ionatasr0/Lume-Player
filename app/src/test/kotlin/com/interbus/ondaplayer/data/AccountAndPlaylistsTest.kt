package com.interbus.ondaplayer.data

import android.content.Context
import com.interbus.ondaplayer.online.OnlineTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class AccountAndPlaylistsTest {
    private val context get() = RuntimeEnvironment.getApplication() as Context

    @Test fun onlyCookiesWithTheYouTubeCredentialStartASession() {
        assertFalse(AccountStore.hasSession(null))
        assertFalse(AccountStore.hasSession("PREF=f6=40000000; VISITOR_INFO1_LIVE=abc"))
        assertTrue(AccountStore.hasSession("PREF=x; SAPISID=abc/def; HSID=1"))
        assertTrue(AccountStore.hasSession("__Secure-3PAPISID=abc"))
    }

    @Test fun signInPersistsOnlyOnTheDeviceAndSignOutErasesEverything() {
        AccountStore.init(context)
        assertFalse(AccountStore.signIn("PREF=x"))
        assertTrue(AccountStore.signIn("SAPISID=abc; HSID=1"))
        assertEquals(AccountState.Checking, AccountStore.state.value)
        AccountStore.confirm(OndaAccount("Jooj", "@jooj", null))
        assertTrue(AccountStore.isSignedIn)
        val prefs = context.getSharedPreferences("onda_account", Context.MODE_PRIVATE)
        assertEquals("Jooj", prefs.getString("name", null))
        AccountStore.expire()
        assertEquals(AccountState.Expired, AccountStore.state.value)
        assertFalse(AccountStore.isSignedIn)
        AccountStore.signOut()
        assertNull(AccountStore.cookie)
        assertEquals(AccountState.SignedOut, AccountStore.state.value)
        assertTrue(prefs.all.isEmpty())
    }

    @Test fun ondaPlaylistsKeepOrderAvoidDuplicatesAndSurviveRestart() {
        OnlineStore.init(context)
        val a = OnlineTrack("dQw4w9WgXcQ", "A", "Banda")
        val b = OnlineTrack("vx2u5uUu3DE", "B", "Banda")
        val id = OnlineStore.createPlaylist("  Treino  ")
        OnlineStore.addToPlaylist(id, a)
        OnlineStore.addToPlaylist(id, b)
        OnlineStore.addToPlaylist(id, a) // repetida não entra
        val data = OnlineStore.data.value
        assertEquals("Treino", data.playlist(id)!!.name)
        assertEquals(listOf("A", "B"), data.playlistTracks(id).map { it.title })
        OnlineStore.removeFromPlaylist(id, a.videoId)
        OnlineStore.renamePlaylist(id, "Corrida")
        assertTrue(context.getSharedPreferences("onda_online", Context.MODE_PRIVATE).getString("playlists", "")!!.contains("Corrida"))
        assertEquals(listOf("B"), OnlineStore.data.value.playlistTracks(id).map { it.title })
        OnlineStore.deletePlaylist(id)
        assertNull(OnlineStore.data.value.playlist(id))
    }
}
