package com.interbus.ondaplayer.online

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.interbus.ondaplayer.ui.OndaType
import com.metrolist.innertubex.InnerTubeHttpException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal class CatalogState(
    private val scope: CoroutineScope,
    createCatalog: () -> CatalogSource = { MusicCatalog() },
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

@Composable
internal fun CatalogScreen(
    state: CatalogState,
    input: String,
    invalidLink: Boolean,
    onInputChange: (String) -> Unit,
    onOpenLink: () -> Unit,
    onPlay: (YouTubeSelection) -> Unit,
    modifier: Modifier = Modifier,
) {
    val focus = LocalFocusManager.current
    val detail = state.detail
    val search = {
        if (input.isNotBlank()) {
            focus.clearFocus()
            state.search(input)
        }
    }
    LazyColumn(
        modifier = modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
    ) {
        item("header") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (detail == null) {
                    Text("Onda Online", style = OndaType.Display)
                    Text("Catálogo do YouTube Music", style = OndaType.Small)
                    OutlinedTextField(
                        value = input,
                        onValueChange = onInputChange,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Música, artista, álbum ou link") },
                        singleLine = true,
                        isError = invalidLink,
                        supportingText = if (invalidLink) {
                            { Text("Confira se o link é do YouTube ou YouTube Music.") }
                        } else null,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { search() }),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = search, enabled = input.isNotBlank()) { Text("Pesquisar") }
                        TextButton(onClick = onOpenLink, enabled = input.isNotBlank()) { Text("Abrir link") }
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CatalogFilter.entries.forEach { filter ->
                            FilterChip(
                                selected = state.filter == filter,
                                onClick = { state.search(input, filter) },
                                label = { Text(filter.label) },
                            )
                        }
                    }
                } else {
                    TextButton(onClick = state::closeDetail) { Text("Voltar à busca") }
                    Text(detail.title, style = OndaType.Title)
                    Text(detail.description.ifBlank { detail.kind.label }, style = OndaType.Small)
                    detail.playerSelection()?.let { target ->
                        Button(onClick = { onPlay(target) }) { Text("Abrir playlist no player") }
                    }
                }
                if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                state.error?.let {
                    Text(it, style = OndaType.Body)
                    TextButton(onClick = { state.retry() }) { Text("Tentar de novo") }
                }
                if (!state.loading && state.error == null && (state.searched || detail != null) && state.page.items.isEmpty()) {
                    Text("Nenhum resultado encontrado.", style = OndaType.Small)
                }
            }
        }
        items(state.page.items, key = { "${it.kind}:${it.id}" }) { item ->
            ListItem(
                headlineContent = { Text(item.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                supportingContent = {
                    Text(listOf(item.kind.label, item.description).filter(String::isNotBlank).joinToString(" · "),
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                },
                modifier = Modifier.clickable {
                    if (item.kind == CatalogKind.SONG) item.playerSelection()?.let(onPlay)
                    else state.open(item)
                },
            )
        }
        if (state.page.continuation != null && !state.loading && state.error == null) {
            item("more") { TextButton(onClick = state::more, modifier = Modifier.padding(vertical = 8.dp)) { Text("Carregar mais") } }
        }
    }
}
