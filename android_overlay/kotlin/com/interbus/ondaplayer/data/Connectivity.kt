package com.interbus.ondaplayer.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * O aparelho tem internet agora? (Modo avião, Wi-Fi sem sinal etc. = não.)
 * Só lê o estado da rede do sistema; não manda nada para lugar nenhum.
 */
object Connectivity {
    private val _online = MutableStateFlow(true)
    val online: StateFlow<Boolean> = _online
    @Volatile private var started = false

    @Synchronized
    fun init(context: Context) {
        if (started) return
        val cm = context.applicationContext.getSystemService(ConnectivityManager::class.java) ?: return
        started = true
        _online.value = check(cm)
        runCatching {
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    _online.value = caps.hasInternet()
                }
                override fun onLost(network: Network) { _online.value = check(cm) }
                override fun onUnavailable() { _online.value = false }
            })
        }
    }

    /** Lê o estado na hora (o callback pode chegar um pouco depois da mudança). */
    fun isOnline(context: Context): Boolean {
        init(context)
        val cm = context.applicationContext.getSystemService(ConnectivityManager::class.java) ?: return _online.value
        return check(cm).also { _online.value = it }
    }

    private fun check(cm: ConnectivityManager): Boolean = runCatching {
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasInternet() ?: false
    }.getOrDefault(true)

    private fun NetworkCapabilities.hasInternet(): Boolean =
        hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}
