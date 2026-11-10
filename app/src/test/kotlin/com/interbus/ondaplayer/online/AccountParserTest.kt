package com.interbus.ondaplayer.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountParserTest {
    @Test fun readsTheActiveAccountFromTheAccountMenu() {
        val json = """
        {"actions":[{"openPopupAction":{"popup":{"multiPageMenuRenderer":{"header":{"activeAccountHeaderRenderer":{
          "accountName":{"runs":[{"text":"Jooj Devs"}]},
          "channelHandle":{"runs":[{"text":"@joojdevs"}]},
          "accountPhoto":{"thumbnails":[{"url":"https://yt3.ggpht.com/a=s48"},{"url":"https://yt3.ggpht.com/a=s88"}]}
        }}}}}}]}
        """.trimIndent()
        val account = AccountParser.account(json)!!
        assertEquals("Jooj Devs", account.name)
        assertEquals("@joojdevs", account.handle)
        assertEquals("https://yt3.ggpht.com/a=s88", account.avatarUrl)
    }

    @Test fun signedOutOrBrokenMenusGiveNoAccount() {
        assertNull(AccountParser.account("""{"actions":[]}"""))
        assertNull(AccountParser.account("not json"))
    }

    @Test fun readsCreatedPlaylistAndEditStatus() {
        assertEquals("PLabc123", AccountParser.createdPlaylistId("""{"playlistId":"PLabc123"}"""))
        assertNull(AccountParser.createdPlaylistId("""{"error":{}}"""))
        assertTrue(AccountParser.succeeded("""{"status":"STATUS_SUCCEEDED"}"""))
        assertFalse(AccountParser.succeeded("""{"status":"STATUS_FAILED"}"""))
    }
}
