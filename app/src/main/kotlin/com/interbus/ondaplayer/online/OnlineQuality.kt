package com.interbus.ondaplayer.online

import android.content.Context
import android.net.ConnectivityManager
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.data.StreamQuality

/**
 * Ajustes › Streaming: qualidade no Wi-Fi e nos dados móveis.
 * "Dados móveis" = rede tarifada (o próprio Android diz), o que inclui roteador do celular.
 * Sem contexto (testes) fica sempre na qualidade alta, como antes.
 */
object OnlineQuality {
    @Volatile private var app: Context? = null

    fun attach(context: Context) {
        app = context.applicationContext
    }

    fun metered(): Boolean {
        val cm = app?.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        return runCatching { cm.isActiveNetworkMetered }.getOrDefault(false)
    }

    /** Qualidade valendo agora, pela rede atual. */
    fun current(): StreamQuality {
        if (app == null) return StreamQuality.High
        val cfg = OndaSettings.online.value
        return if (metered()) cfg.mobileQuality else cfg.wifiQuality
    }
}
