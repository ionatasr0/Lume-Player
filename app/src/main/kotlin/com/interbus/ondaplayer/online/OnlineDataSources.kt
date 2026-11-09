package com.interbus.ondaplayer.online

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource

/**
 * A fonte de dados do ExoPlayer. URIs `content://` seguem o caminho de sempre (motor local);
 * URIs `onda-online://` viram a URL real do stream na hora de abrir — por isso a fila guarda
 * itens estáveis e a URL pode expirar e ser refeita sem mexer na fila.
 */
@OptIn(UnstableApi::class)
internal object OnlineDataSources {
    val resolver = OnlineStreamResolver()

    fun factory(context: Context): DataSource.Factory {
        val http = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(15_000)
        val upstream = DefaultDataSource.Factory(context, http)
        return ResolvingDataSource.Factory(upstream, Resolver(resolver))
    }

    /** O item da fila que falhou com HTTP 403/410 teve a URL expirada: esquece e deixa resolver de novo. */
    fun forget(uri: Uri?) {
        val id = uri?.let(OnlineIds::videoIdOf) ?: return
        resolver.invalidate(id)
    }

    private class Resolver(private val streams: OnlineStreamResolver) : ResolvingDataSource.Resolver {
        override fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
            val videoId = OnlineIds.videoIdOf(dataSpec.uri) ?: return dataSpec
            val stream = streams.resolveBlocking(videoId)
            return dataSpec.buildUpon()
                .setUri(Uri.parse(stream.url))
                .setHttpRequestHeaders(dataSpec.httpRequestHeaders + mapOf("User-Agent" to stream.userAgent))
                .build()
        }
    }
}
