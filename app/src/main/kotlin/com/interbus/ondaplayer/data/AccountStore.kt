package com.interbus.ondaplayer.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** A conta do YouTube Music conectada ao Onda Max: só o que a interface precisa mostrar. */
data class OndaAccount(val name: String, val handle: String?, val avatarUrl: String?)

sealed interface AccountState {
    data object SignedOut : AccountState
    /** Cookie salvo, perfil ainda não confirmado pelo catálogo. */
    data object Checking : AccountState
    data class SignedIn(val account: OndaAccount) : AccountState
    /** O cookie salvo deixou de valer (sessão encerrada no Google): é preciso entrar de novo. */
    data object Expired : AccountState
}

/**
 * A sessão da conta. O cookie fica **só no aparelho**, no armazenamento privado do app, e nunca
 * vai para logs, diagnósticos ou backup (allowBackup=false). Sair apaga tudo, inclusive os
 * cookies do navegador interno usado no login.
 */
object AccountStore {
    private lateinit var prefs: SharedPreferences
    private var owner: Context? = null
    private val _state = MutableStateFlow<AccountState>(AccountState.SignedOut)
    val state: StateFlow<AccountState> = _state

    /** O cookie da sessão, para o catálogo. Nulo quando ninguém entrou. */
    @Volatile var cookie: String? = null
        private set

    @Synchronized
    fun init(context: Context) {
        val app = context.applicationContext
        if (owner === app) return
        owner = app
        prefs = app.getSharedPreferences("onda_account", Context.MODE_PRIVATE)
        cookie = prefs.getString("cookie", null)?.takeIf(::hasSession)
        val name = prefs.getString("name", null)
        _state.value = when {
            cookie == null -> AccountState.SignedOut
            name != null -> AccountState.SignedIn(OndaAccount(name, prefs.getString("handle", null), prefs.getString("avatar", null)))
            else -> AccountState.Checking
        }
    }

    val isSignedIn: Boolean get() = cookie != null && _state.value !is AccountState.Expired

    /** O cookie tem a credencial que o YouTube Music aceita para pedidos logados. */
    fun hasSession(cookie: String?): Boolean {
        if (cookie.isNullOrBlank()) return false
        val names = cookie.split(';').map { it.substringBefore('=').trim() }.toSet()
        return "SAPISID" in names || "__Secure-3PAPISID" in names || "__Secure-1PAPISID" in names
    }

    /** Guarda a sessão vinda do login. Devolve false se o cookie não tiver credencial. */
    @Synchronized
    fun signIn(newCookie: String): Boolean {
        if (!hasSession(newCookie)) return false
        cookie = newCookie
        if (::prefs.isInitialized) prefs.edit().putString("cookie", newCookie).remove("name").remove("handle").remove("avatar").apply()
        _state.value = AccountState.Checking
        return true
    }

    @Synchronized
    fun confirm(account: OndaAccount) {
        if (cookie == null) return
        if (::prefs.isInitialized) prefs.edit().putString("name", account.name).putString("handle", account.handle).putString("avatar", account.avatarUrl).apply()
        _state.value = AccountState.SignedIn(account)
    }

    /** O catálogo recusou a sessão (401/403 em pedido logado). */
    @Synchronized
    fun expire() {
        if (cookie != null) _state.value = AccountState.Expired
    }

    @Synchronized
    fun signOut() {
        cookie = null
        if (::prefs.isInitialized) prefs.edit().clear().apply()
        _state.value = AccountState.SignedOut
        runCatching {
            android.webkit.CookieManager.getInstance().apply {
                removeAllCookies(null)
                flush()
            }
        }
    }
}
