package com.interbus.ondaplayer.online

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.metrolist.innertubex.InnerTubeHttpException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Estado de uma busca no catálogo: consulta, filtro, página, detalhe aberto e paginação. */
internal class CatalogState(
    private val scope: CoroutineScope,
    createCatalog: () -> CatalogSource = { OnlineCatalog.handle() },
) : AutoCloseable {
    private val api = lazy(createCatalog)
    private var request: Job? = null
    private var generation = 0L
    private var lastQuery = ""
    private var searchPage = CatalogPage(emptyList(), null)
    private var retry: (() -> Unit)? = null

    var filter by mutableStateOf(CatalogFilter.ALL)
        private set
    var detail by mutableStateOf<CatalogItem?>(null)
        private set
    var page by mutableStateOf(searchPage)
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var searched by mutableStateOf(false)
        private set

    fun search(input: String, selected: CatalogFilter = filter) {
        val query = input.trim()
        filter = selected
        if (query.isEmpty()) {
            stopRequest()
            searched = false
            searchPage = CatalogPage(emptyList(), null)
            page = searchPage
            return
        }
        lastQuery = query
        detail = null
        searched = true
        searchPage = CatalogPage(emptyList(), null)
        page = searchPage
        fetch({ search(query, selected) }, { api.value.search(query, selected) })
    }

    fun open(item: CatalogItem) {
        detail = item
        page = CatalogPage(emptyList(), null)
        fetch({ open(item) }, { api.value.browse(item.id) })
    }

    fun more() {
        val cursor = page.continuation ?: return
        val currentDetail = detail
        val query = lastQuery
        val currentFilter = filter
        fetch(::more, {
            if (currentDetail == null) api.value.search(query, currentFilter, cursor)
            else api.value.browse(currentDetail.id, cursor)
        }, append = true)
    }

    fun retry() = retry?.invoke()

    fun closeDetail() {
        stopRequest()
        detail = null
        page = searchPage
    }

    private fun fetch(
        repeat: () -> Unit,
        operation: suspend () -> CatalogPage,
        append: Boolean = false,
    ) {
        stopRequest()
        retry = repeat
        val current = generation
        loading = true
        request = scope.launch {
            try {
                val result = operation()
                if (current != generation) return@launch
                val next = if (append) {
                    val items = (page.items + result.items).distinctBy { it.kind to it.id }
                    CatalogPage(items, result.continuation.takeIf { it != page.continuation })
                } else result
                if (detail == null) searchPage = next
                page = next
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (current == generation) {
                    error = if (failure is InnerTubeHttpException) {
                        "O catálogo devolveu HTTP ${failure.status.value}. Tente de novo."
                    } else {
                        "Não foi possível consultar o catálogo. Tente de novo."
                    }
                }
            } finally {
                if (current == generation) loading = false
            }
        }
    }

    private fun stopRequest() {
        generation++
        request?.cancel()
        loading = false
        error = null
        retry = null
    }

    override fun close() {
        stopRequest()
        if (api.isInitialized()) api.value.close()
    }
}
