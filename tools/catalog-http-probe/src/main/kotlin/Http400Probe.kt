package com.interbus.ondaplayer.online

import com.metrolist.innertubex.InnerTubeHttpException
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

fun main() = runBlocking {
    val http = HttpClient(OkHttp) {
        followRedirects = false
        install(ContentNegotiation) {
            json(Json {
                ignoreUnknownKeys = true
                encodeDefaults = true
                explicitNulls = false
            })
        }
        install(HttpTimeout) {
            requestTimeoutMillis = 12_000
            connectTimeoutMillis = 7_000
            socketTimeoutMillis = 10_000
        }
        engine {
            config {
                addInterceptor { chain ->
                    val response = chain.proceed(chain.request())
                    val url = response.request.url
                    if (url.host == "music.youtube.com" && url.encodedPath == "/youtubei/v1/search" && response.code == 400) {
                        val body = response.peekBody(8192).string()
                        val root = runCatching { Json.parseToJsonElement(body) as? JsonObject }.getOrNull()
                        val error = root?.get("error") as? JsonObject
                        val fields = error.orEmpty().filter { (name, value) ->
                            name in setOf("code", "status", "message") && value is JsonPrimitive
                        }
                        println("ONDA_HTTP_400 " + if (fields.isNotEmpty()) JsonObject(fields) else
                            "no JSON error.message; Content-Type=${response.header("Content-Type")}; bodyChars=${body.length}")
                    }
                    response
                }
            }
        }
    }
    MusicCatalog(http).use { catalog ->
        try {
            val page = catalog.search("The Cardigans", CatalogFilter.ALL)
            println("ONDA_SEARCH_RESULT success items=${page.items.size}")
        } catch (error: InnerTubeHttpException) {
            println("ONDA_SEARCH_RESULT HTTP ${error.status.value}")
        }
    }
}
