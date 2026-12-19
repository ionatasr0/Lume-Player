package com.interbus.ondaplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.playback.Playback
import com.interbus.ondaplayer.radio.RadioFavorites
import com.interbus.ondaplayer.radio.RadioGenre
import com.interbus.ondaplayer.radio.RadioLive
import com.interbus.ondaplayer.radio.RadioPlace
import com.interbus.ondaplayer.radio.RadioPlaces
import com.interbus.ondaplayer.radio.RadioQuality
import com.interbus.ondaplayer.radio.RadioRepository
import com.interbus.ondaplayer.radio.RadioStation
import kotlinx.coroutines.delay

/*
 * Aba Rádio do Lume FM: emissoras FM e web ao vivo, com capa (o logo da emissora) e seções por
 * estado, país e gênero. A navegação dentro da aba é uma pilha simples de páginas.
 */

/** O que buscar numa lista de emissoras. */
private data class RadioQuery(
    val title: String,
    val subtitle: String = "",
    val state: String = "",
    val country: String = "",
    val tag: String = "",
    val name: String = "",
    val quality: RadioQuality = RadioQuality.All,
    val limit: Int = 120,
) {
    fun encode(): String = listOf("list", title, subtitle, state, country, tag, name, quality.name, limit.toString()).joinToString("\u0001")

    companion object {
        fun decode(s: String): RadioQuery? {
            val p = s.split("\u0001")
            if (p.size < 9 || p[0] != "list") return null
            return RadioQuery(p[1], p[2], p[3], p[4], p[5], p[6], runCatching { RadioQuality.valueOf(p[7]) }.getOrDefault(RadioQuality.All), p[8].toIntOrNull() ?: 120)
        }
    }
}

/** Resultados já buscados nesta sessão (10 min), para trocar de seção sem esperar de novo. */
private object RadioCache {
    private val map = HashMap<RadioQuery, Pair<Long, List<RadioStation>>>()
    private var countries: Pair<Long, List<RadioPlace>>? = null
    private const val TTL = 10 * 60_000L

    fun peek(q: RadioQuery): List<RadioStation>? = map[q]?.takeIf { System.currentTimeMillis() - it.first < TTL }?.second

    suspend fun stations(q: RadioQuery): List<RadioStation> {
        peek(q)?.let { return it }
        var list = RadioRepository.search(q.name, q.state, q.country, q.tag, q.quality, limit = q.limit)
        // Estados brasileiros às vezes estão sem acento no diretório ("Sao Paulo").
        if (list.isEmpty() && q.state.isNotBlank()) {
            for (alt in RadioPlaces.stateQueries(q.state).drop(1)) {
                list = RadioRepository.search(q.name, alt, q.country, q.tag, q.quality, limit = q.limit)
                if (list.isNotEmpty()) break
            }
        }
        map[q] = System.currentTimeMillis() to list
        return list
    }

    suspend fun countries(): List<RadioPlace> {
        countries?.takeIf { System.currentTimeMillis() - it.first < TTL }?.let { return it.second }
        return RadioRepository.countries().also { countries = System.currentTimeMillis() to it }
    }
}

private sealed interface Loaded<out T> {
    data object Loading : Loaded<Nothing>
    data class Failed(val message: String) : Loaded<Nothing>
    data class Done<T>(val value: T) : Loaded<T>
}

private val sections = listOf("home" to "Início", "states" to "Estados", "countries" to "Países", "genres" to "Gêneros", "favorites" to "Favoritas")

@Composable
fun RadioScreen() {
    val network by OndaSettings.network.collectAsState()
    val stack = rememberSaveable(saver = listSaver<androidx.compose.runtime.snapshots.SnapshotStateList<String>, String>(save = { it.toList() }, restore = { mutableStateListOf<String>().apply { addAll(it) } })) {
        mutableStateListOf("home")
    }
    val top = stack.last()
    BackHandler(enabled = stack.size > 1) { stack.removeAt(stack.lastIndex) }
    val open: (String) -> Unit = { stack.add(it) }
    val openSection: (String) -> Unit = { stack.clear(); stack.add(it) }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        val query = RadioQuery.decode(top)
        if (query == null) {
            ScreenTitle("Rádio", null)
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 14.dp, bottom = 6.dp),
            ) {
                items(sections) { (key, label) -> Chip(label, top == key) { openSection(key) } }
            }
        }
        if (!network && top != "favorites") {
            NetworkOff()
            return@Column
        }
        when {
            query != null -> StationListPage(query, onBack = { stack.removeAt(stack.lastIndex) })
            top == "states" -> StatesPage(open)
            top == "countries" -> CountriesPage(open)
            top == "genres" -> GenresPage(open)
            top == "favorites" -> FavoritesPage()
            else -> HomePage(open)
        }
    }
}

// ───────────────────────── Início da Rádio ─────────────────────────

@Composable
private fun HomePage(open: (String) -> Unit) {
    val favorites by RadioFavorites.list.collectAsState()
    val recent by RadioFavorites.recent.collectAsState()
    val lastState by RadioFavorites.lastState.collectAsState()
    var search by rememberSaveable { mutableStateOf("") }

    LazyColumn(Modifier.fillMaxSize()) {
        item { SearchBox(search, { search = it }) }
        if (search.isNotBlank()) {
            item { SearchResults(search) }
        } else {
            if (recent.isNotEmpty()) item { StaticRow("Ouvidas há pouco", recent) }
            if (favorites.isNotEmpty()) item { StaticRow("Suas favoritas", favorites) }
            if (lastState.isNotBlank()) {
                item { QueryRow(RadioQuery(lastState, "Rádios do estado", state = lastState, country = "BR"), open) }
            }
            item { QueryRow(RadioQuery("Em alta no Brasil", "As mais ouvidas agora", country = "BR"), open) }
            item { QueryRow(RadioQuery("Japão ${RadioPlaces.flag("JP")}", "J-Pop, anime, city pop e as FMs de Tóquio", country = "JP"), open) }
            item { QueryRow(RadioQuery("Anime e J-Pop", "Do mundo todo", tag = "anime"), open) }
            item { QueryRow(RadioQuery("FLAC · sem perdas", "Rádios em qualidade de CD ou melhor", quality = RadioQuality.Flac), open) }
            item { QueryRow(RadioQuery("AAC+ no Brasil", "Som cheio com pouco dado móvel", country = "BR", quality = RadioQuality.AacPlus), open) }
            item { QueryRow(RadioQuery("Notícias", "Jornalismo ao vivo", country = "BR", tag = "news"), open) }
            item { QueryRow(RadioQuery("Mundo", "As mais ouvidas do planeta"), open) }
            item { Spacer(Modifier.height(LocalBottomSpace.current)) }
        }
    }
}

@Composable
private fun SearchResults(text: String) {
    var result by remember { mutableStateOf<Loaded<List<RadioStation>>>(Loaded.Loading) }
    LaunchedEffect(text) {
        result = Loaded.Loading
        delay(450)   // espera a pessoa parar de digitar
        result = runCatching { Loaded.Done(RadioCache.stations(RadioQuery("Busca", name = text.trim(), limit = 60))) }
            .getOrElse { Loaded.Failed("Não deu para buscar agora") }
    }
    Column {
        when (val r = result) {
            Loaded.Loading -> LoadingLine()
            is Loaded.Failed -> MessageLine(r.message)
            is Loaded.Done -> if (r.value.isEmpty()) MessageLine("Nenhuma rádio com esse nome") else r.value.forEach { StationLine(it, r.value) }
        }
        Spacer(Modifier.height(LocalBottomSpace.current))
    }
}

/** Uma fileira com título, "Ver tudo" e capas grandes roláveis para o lado. */
@Composable
private fun QueryRow(q: RadioQuery, open: (String) -> Unit) {
    var result by remember(q) { mutableStateOf<Loaded<List<RadioStation>>>(RadioCache.peek(q.copy(limit = 120))?.let { Loaded.Done(it) } ?: Loaded.Loading) }
    LaunchedEffect(q) {
        if (result is Loaded.Done) return@LaunchedEffect
        result = runCatching { Loaded.Done(RadioCache.stations(q.copy(limit = 120))) }.getOrElse { Loaded.Failed("Fora do ar agora") }
    }
    val list = (result as? Loaded.Done)?.value
    if (list != null && list.isEmpty()) return
    RowHeader(q.title, q.subtitle) { open(q.copy(limit = 120).encode()) }
    when (val r = result) {
        Loaded.Loading -> Box(Modifier.fillMaxWidth().height(170.dp), contentAlignment = Alignment.Center) { Spinner() }
        is Loaded.Failed -> MessageLine(r.message)
        is Loaded.Done -> StationCards(r.value.take(20), r.value)
    }
}

@Composable
private fun StaticRow(title: String, list: List<RadioStation>) {
    RowHeader(title, null, null)
    StationCards(list, list)
}

@Composable
private fun RowHeader(title: String, subtitle: String?, onAll: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 22.dp, bottom = 10.dp), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            Text(title, style = OndaType.CardTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) Text(subtitle, style = OndaType.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (onAll != null) {
            Text(
                "Ver tudo", style = OndaType.Small.copy(color = OndaColors.AccentOnBg, fontWeight = FontWeight.SemiBold),
                modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onAll).padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun StationCards(shown: List<RadioStation>, all: List<RadioStation>) {
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(shown, key = { it.id }) { st ->
            Column(Modifier.width(128.dp).clip(RoundedCornerShape(18.dp)).clickable { Playback.playStation(st, all) }) {
                StationCover(st, Modifier.fillMaxWidth().aspectRatio(1f), RoundedCornerShape(18.dp), big = true)
                Text(st.name, style = OndaType.Small.copy(color = OndaColors.Text, fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                Text(
                    listOf(st.state.ifBlank { RadioPlaces.countryName(st.country) }, st.codecLabel).filter { it.isNotBlank() }.joinToString(" · "),
                    style = OndaType.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

// ───────────────────────── Estados, países e gêneros ─────────────────────────

/** Cores das peças (estados e gêneros): sempre as mesmas para o mesmo nome. */
private val tileColors = listOf(
    Color(0xFF6D4AE0) to Color(0xFF3D2A9A),
    Color(0xFFE25C8B) to Color(0xFF7A2346),
    Color(0xFF4A7BD8) to Color(0xFF1C315F),
    Color(0xFF2FA88F) to Color(0xFF13463E),
    Color(0xFFF08A4B) to Color(0xFF7A3A14),
    Color(0xFFB79CF0) to Color(0xFF4B3A86),
    Color(0xFFD9B44A) to Color(0xFF6B5312),
    Color(0xFF5FB3D9) to Color(0xFF1A4E66),
)

private fun tileBrush(seed: String): Brush {
    val (a, b) = tileColors[(seed.hashCode() and 0x7FFFFFFF) % tileColors.size]
    return Brush.linearGradient(listOf(a, b))
}

@Composable
private fun Tile(big: String, small: String, seed: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(92.dp).clip(RoundedCornerShape(20.dp)).background(tileBrush(seed)).clickable(onClick = onClick).padding(14.dp),
    ) {
        Text(big, style = OndaType.Title.copy(color = Color.White, fontSize = 26.sp), maxLines = 1, modifier = Modifier.align(Alignment.TopStart))
        Text(small, style = OndaType.Small.copy(color = Color.White.copy(alpha = 0.92f), fontWeight = FontWeight.SemiBold), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.BottomStart))
    }
}

@Composable
private fun StatesPage(open: (String) -> Unit) {
    LazyVerticalGrid(
        GridCells.Adaptive(150.dp),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = LocalBottomSpace.current),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) { Text("Estados do Brasil", style = OndaType.Tiny, modifier = Modifier.padding(bottom = 2.dp)) }
        items(RadioPlaces.brazilStates, key = { it.first }) { (uf, name) ->
            Tile(uf, name, uf) {
                RadioFavorites.openedState(name)
                open(RadioQuery(name, "Rádios de $name", state = name, country = "BR").encode())
            }
        }
    }
}

@Composable
private fun CountriesPage(open: (String) -> Unit) {
    var result by remember { mutableStateOf<Loaded<List<RadioPlace>>>(Loaded.Loading) }
    var retry by remember { mutableIntStateOf(0) }
    var filter by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(retry) {
        result = runCatching { Loaded.Done(RadioCache.countries()) }.getOrElse { Loaded.Failed("Não deu para carregar os países") }
    }
    LazyColumn(Modifier.fillMaxSize()) {
        item { SearchBox(filter, { filter = it }, "Buscar país") }
        // Atalhos dos que mais aparecem por aqui.
        if (filter.isBlank()) item {
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                items(listOf("BR", "JP", "PT", "US", "GB", "AR", "KR", "FR")) { code ->
                    Tile(RadioPlaces.flag(code), RadioPlaces.countryName(code), code, Modifier.width(128.dp)) {
                        open(RadioQuery(RadioPlaces.countryName(code), "As mais ouvidas", country = code).encode())
                    }
                }
            }
        }
        when (val r = result) {
            Loaded.Loading -> item { LoadingLine() }
            is Loaded.Failed -> item { MessageLine(r.message) { retry++ } }
            is Loaded.Done -> {
                val shown = r.value.filter { filter.isBlank() || it.name.contains(filter.trim(), ignoreCase = true) }
                items(shown, key = { it.code }) { c ->
                    Row(
                        Modifier.fillMaxWidth().clickable { open(RadioQuery(c.name, plural(c.count, "rádio", "rádios"), country = c.code).encode()) }
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(OndaColors.Surface2), contentAlignment = Alignment.Center) {
                            Text(RadioPlaces.flag(c.code), fontSize = 22.sp)
                        }
                        Column(Modifier.weight(1f).padding(start = 14.dp)) {
                            Text(c.name, style = OndaType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(plural(c.count, "rádio", "rádios"), style = OndaType.Tiny)
                        }
                        Icon(OndaIcons.ChevronRight, null, Modifier.size(18.dp), tint = OndaColors.Soft)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(LocalBottomSpace.current)) }
    }
}

@Composable
private fun GenresPage(open: (String) -> Unit) {
    var scope by rememberSaveable { mutableStateOf("BR") }
    LazyVerticalGrid(
        GridCells.Adaptive(150.dp),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = LocalBottomSpace.current),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 4.dp)) {
                Chip("Brasil", scope == "BR") { scope = "BR" }
                Chip("Japão", scope == "JP") { scope = "JP" }
                Chip("Mundo", scope == "") { scope = "" }
            }
        }
        items(RadioGenre.entries, key = { it.name }) { g ->
            val where = when (scope) { "BR" -> "no Brasil"; "JP" -> "no Japão"; else -> "no mundo" }
            Tile(g.label, where, g.tag) {
                open(RadioQuery(g.label, "Rádios $where", country = scope, tag = g.tag).encode())
            }
        }
    }
}

@Composable
private fun FavoritesPage() {
    val favorites by RadioFavorites.list.collectAsState()
    val recent by RadioFavorites.recent.collectAsState()
    LazyColumn(Modifier.fillMaxSize()) {
        if (favorites.isEmpty()) {
            item { MessageLine("Toque na estrela de uma rádio para guardar aqui") }
        } else {
            item { SectionLabel("Favoritas", Modifier.padding(start = 20.dp, top = 12.dp, bottom = 6.dp)) }
            items(favorites, key = { "f" + it.id }) { StationLine(it, favorites) }
        }
        if (recent.isNotEmpty()) {
            item { SectionLabel("Ouvidas há pouco", Modifier.padding(start = 20.dp, top = 22.dp, bottom = 6.dp)) }
            items(recent, key = { "r" + it.id }) { StationLine(it, recent) }
        }
        item { Spacer(Modifier.height(LocalBottomSpace.current)) }
    }
}

// ───────────────────────── Lista de emissoras ─────────────────────────

@Composable
private fun StationListPage(base: RadioQuery, onBack: () -> Unit) {
    var quality by rememberSaveable(base) { mutableStateOf(base.quality) }
    val q = base.copy(quality = quality)
    var retry by remember { mutableIntStateOf(0) }
    var result by remember(q) { mutableStateOf<Loaded<List<RadioStation>>>(RadioCache.peek(q)?.let { Loaded.Done(it) } ?: Loaded.Loading) }
    LaunchedEffect(q, retry) {
        if (result is Loaded.Done && retry == 0) return@LaunchedEffect
        result = Loaded.Loading
        result = runCatching { Loaded.Done(RadioCache.stations(q)) }.getOrElse { Loaded.Failed("Não deu para carregar as rádios") }
    }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 20.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                CircleButton(OndaIcons.Back, "Voltar", onBack, background = Color.Transparent, border = false)
                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                    Text(base.title, style = OndaType.PageTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (base.subtitle.isNotBlank()) Text(base.subtitle, style = OndaType.Small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 12.dp)) {
                items(RadioQuality.entries) { k -> Chip(k.label, quality == k) { quality = k } }
            }
        }
        when (val r = result) {
            Loaded.Loading -> item { LoadingLine() }
            is Loaded.Failed -> item { MessageLine(r.message) { retry++ } }
            is Loaded.Done -> {
                if (r.value.isEmpty()) item {
                    MessageLine(if (quality == RadioQuality.All) "Nenhuma rádio aqui ainda" else "Nenhuma rádio em ${quality.label} aqui")
                }
                items(r.value, key = { it.id }) { StationLine(it, r.value) }
            }
        }
        item { Spacer(Modifier.height(LocalBottomSpace.current)) }
    }
}

/** Uma emissora na lista: capa, nome, lugar · kbps · formato, gêneros e a estrela. */
@Composable
private fun StationLine(st: RadioStation, list: List<RadioStation>) {
    val favorites by RadioFavorites.list.collectAsState()
    val fav = favorites.any { it.id == st.id }
    val playing = Playback.now?.radioId == st.id
    Row(
        Modifier.fillMaxWidth().clickable { Playback.playStation(st, list) }.padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StationCover(st, Modifier.size(56.dp), RoundedCornerShape(14.dp))
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(
                st.name, style = OndaType.Body.copy(color = if (playing) OndaColors.AccentOnBg else OndaColors.Text),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (st.isLossless || st.isAacPlus) {
                    QualityBadge(st.codecLabel)
                    Spacer(Modifier.width(6.dp))
                }
                Text(st.subtitle, style = OndaType.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (st.genres.isNotEmpty()) Text(st.genres.joinToString(" · "), style = OndaType.Tiny.copy(color = OndaColors.Muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        CircleButton(
            if (fav) OndaIcons.StarFilled else OndaIcons.Star,
            if (fav) "Tirar das favoritas" else "Favoritar rádio",
            { RadioFavorites.toggle(st) },
            background = Color.Transparent, border = false,
            tint = if (fav) OndaColors.AccentOnBg else OndaColors.Soft,
        )
    }
}

@Composable
private fun QualityBadge(text: String) {
    Box(
        Modifier.clip(RoundedCornerShape(6.dp)).background(OndaColors.Accent).padding(horizontal = 6.dp, vertical = 1.dp),
    ) {
        Text(text, style = OndaType.Tiny.copy(color = OndaColors.AccentInk, fontWeight = FontWeight.Bold, fontSize = 10.sp), maxLines = 1)
    }
}

/**
 * Capa da emissora: o logo do diretório em cima de um fundo da cor do nome; sem logo, as
 * iniciais. A que está tocando ganha o ponto "ao vivo".
 */
@Composable
fun StationCover(st: RadioStation, modifier: Modifier, shape: RoundedCornerShape, big: Boolean = false) {
    val art = rememberStationArt(st.favicon)
    val live by RadioLive.info.collectAsState()
    val playing = Playback.now?.radioId == st.id && Playback.now?.isPlaying == true
    Box(modifier.clip(shape).background(tileBrush(st.name)), contentAlignment = Alignment.Center) {
        if (art != null) {
            // Logo pequeno no meio de um fundo branco (logos costumam ter fundo claro ou transparente).
            Box(Modifier.fillMaxSize().background(Color.White), contentAlignment = Alignment.Center) {
                Image(art, st.name, Modifier.fillMaxSize().padding(if (big) 10.dp else 4.dp), contentScale = ContentScale.Fit)
            }
        } else {
            val initials = st.name.split(' ', '-', '.').filter { it.isNotBlank() && it[0].isLetterOrDigit() }.take(2)
                .joinToString("") { it.take(1).uppercase() }.ifBlank { "FM" }
            Text(initials, style = OndaType.Title.copy(color = Color.White, fontSize = if (big) 34.sp else 18.sp), textAlign = TextAlign.Center)
        }
        if (playing && live.stationId == st.id) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(6.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.6f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text("AO VIVO", style = OndaType.Tiny.copy(color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold))
            }
        }
    }
}

// ───────────────────────── Pequenas peças ─────────────────────────

@Composable
private fun SearchBox(value: String, onChange: (String) -> Unit, hint: String = "Buscar rádio pelo nome") {
    val focus = LocalFocusManager.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).height(48.dp).clip(RoundedCornerShape(50))
            .background(OndaColors.Surface).border(1.dp, OndaColors.Line, RoundedCornerShape(50)).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(OndaIcons.Search, null, Modifier.size(18.dp), tint = OndaColors.Soft)
        Box(Modifier.weight(1f).padding(start = 10.dp)) {
            if (value.isEmpty()) Text(hint, style = OndaType.Body.copy(color = OndaColors.Muted), maxLines = 1)
            BasicTextField(
                value, onChange, singleLine = true,
                textStyle = OndaType.Body.copy(color = OndaColors.Text),
                cursorBrush = SolidColor(OndaColors.Accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) {
            Text("Limpar", style = OndaType.Small.copy(color = OndaColors.Soft), modifier = Modifier.clickable { onChange("") }.padding(start = 8.dp))
        }
    }
}

@Composable
private fun NetworkOff() {
    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(OndaIcons.Radio, null, Modifier.size(48.dp), tint = OndaColors.Soft)
        Text("As rádios tocam pela internet", style = OndaType.CardTitle, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 16.dp))
        Text(
            "O Lume FM só usa a rede quando você deixa. Nada sobre você é enviado: só a busca das rádios e o áudio.",
            style = OndaType.Small, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp),
        )
        PillButton(
            "Liberar a internet", null, { OndaSettings.setNetworkAllowed(true) },
            Modifier.padding(top = 20.dp), background = OndaColors.Accent, content = OndaColors.AccentInk, height = 48.dp,
        )
    }
}

@Composable
private fun Spinner() = CircularProgressIndicator(Modifier.size(28.dp), color = OndaColors.Accent, strokeWidth = 3.dp)

@Composable
private fun LoadingLine() {
    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { Spinner() }
}

@Composable
private fun MessageLine(text: String, onRetry: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, style = OndaType.Small, textAlign = TextAlign.Center)
        if (onRetry != null) {
            Text(
                "Tentar de novo", style = OndaType.Small.copy(color = OndaColors.AccentOnBg, fontWeight = FontWeight.SemiBold),
                modifier = Modifier.padding(top = 8.dp).clip(RoundedCornerShape(50)).clickable(onClick = onRetry).padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
}

@Suppress("unused")
private fun LazyListScope.spacer() = item { Spacer(Modifier.height(8.dp)) }
