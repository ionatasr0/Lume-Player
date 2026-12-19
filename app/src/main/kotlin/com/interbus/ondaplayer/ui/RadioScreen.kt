package com.interbus.ondaplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.playback.Playback
import com.interbus.ondaplayer.radio.RadioFavorites
import com.interbus.ondaplayer.radio.RadioRepository
import com.interbus.ondaplayer.radio.RadioStation
import kotlinx.coroutines.delay

/** Filtros rápidos da aba Rádio. "Favoritas" não usa a internet. */
private enum class RadioFilter(val label: String, val state: String = "", val country: String = "", val tag: String = "") {
    Favoritas("Favoritas"),
    Alagoas("Alagoas", state = "Alagoas", country = "BR"),
    Brasil("Brasil", country = "BR"),
    Pop("Pop", country = "BR", tag = "pop"),
    Rock("Rock", country = "BR", tag = "rock"),
    Sertanejo("Sertanejo", country = "BR", tag = "sertanejo"),
    Noticias("Notícias", country = "BR", tag = "news"),
    Mundo("Mundo"),
}

private sealed interface RadioResult {
    data object Loading : RadioResult
    data object Failed : RadioResult
    data class Done(val stations: List<RadioStation>) : RadioResult
}

/** Aba Rádio: emissoras FM e web pela internet, com busca, filtros e favoritas. */
@Composable
fun RadioScreen() {
    val context = LocalContext.current
    val nav = LocalNav.current
    RadioFavorites.init(context)
    val favorites by RadioFavorites.list.collectAsState()
    val network by OndaSettings.network.collectAsState()
    val now = Playback.now

    var filter by rememberSaveable { mutableStateOf(RadioFilter.Alagoas) }
    var query by rememberSaveable { mutableStateOf("") }
    var retry by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf<RadioResult>(RadioResult.Loading) }

    // Busca com um respiro enquanto a pessoa digita, para não pedir a cada letra.
    LaunchedEffect(filter, query, network, retry) {
        if (!network || (filter == RadioFilter.Favoritas && query.isBlank())) return@LaunchedEffect
        result = RadioResult.Loading
        if (query.isNotBlank()) delay(450)
        result = try {
            RadioResult.Done(
                RadioRepository.search(
                    name = query,
                    state = if (query.isBlank()) filter.state else "",
                    countryCode = if (query.isBlank()) filter.country else "",
                    tag = if (query.isBlank()) filter.tag else "",
                ),
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            RadioResult.Failed
        }
    }

    val showingFavorites = filter == RadioFilter.Favoritas && query.isBlank()
    val shown: List<RadioStation> = when {
        showingFavorites -> favorites
        else -> (result as? RadioResult.Done)?.stations.orEmpty()
    }

    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = LocalBottomSpace.current)) {
        item { BackHeader("Início", nav.back) }
        item { ScreenTitle("Rádio", "FM e web, ao vivo pela internet") }

        item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp).height(48.dp)
                    .clip(RoundedCornerShape(24.dp)).background(OndaColors.Surface)
                    .border(1.dp, OndaColors.Line, RoundedCornerShape(24.dp)).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(OndaIcons.Search, null, Modifier.size(20.dp), tint = OndaColors.Muted)
                Box(Modifier.weight(1f).padding(start = 12.dp), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) Text("Buscar emissora", style = OndaType.Body.copy(color = OndaColors.Muted))
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = OndaType.Body,
                        cursorBrush = SolidColor(OndaColors.AccentOnBg),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { retry++ }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (query.isNotEmpty()) {
                    Icon(
                        OndaIcons.Close, "Limpar",
                        Modifier.size(32.dp).clip(RoundedCornerShape(16.dp)).clickable { query = "" }.padding(6.dp),
                        tint = OndaColors.Muted,
                    )
                }
            }
        }

        item {
            LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(RadioFilter.entries.toList()) { f ->
                    Chip(f.label, selected = query.isBlank() && f == filter, onClick = { filter = f; query = "" })
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        when {
            // Sem rede liberada, só as favoritas aparecem (elas também precisam de internet para tocar).
            !network && !showingFavorites -> item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(OndaIcons.Radio, null, Modifier.size(56.dp), tint = OndaColors.AccentOnBg)
                    Text("O rádio precisa da internet", style = OndaType.Title, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 16.dp))
                    Text(
                        "O Onda Player é offline por padrão. Libere a rede só para ouvir rádio e buscar letras; suas músicas continuam só no aparelho.",
                        style = OndaType.Small, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp),
                    )
                    PillButton(
                        "Liberar rede", null, { OndaSettings.setNetworkAllowed(true) },
                        Modifier.padding(top = 22.dp), background = OndaColors.Accent, content = OndaColors.AccentInk,
                    )
                }
            }
            !showingFavorites && result is RadioResult.Loading -> item {
                Box(Modifier.fillMaxWidth().padding(top = 48.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = OndaColors.AccentOnBg, strokeWidth = 2.dp)
                }
            }
            !showingFavorites && result is RadioResult.Failed -> item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Não consegui falar com o diretório de rádios.", style = OndaType.Body, textAlign = TextAlign.Center)
                    Text("Confira a conexão e tente de novo.", style = OndaType.Small, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
                    PillButton("Tentar de novo", null, { retry++ }, Modifier.padding(top = 18.dp), background = OndaColors.Accent, content = OndaColors.AccentInk)
                }
            }
            shown.isEmpty() -> item {
                Text(
                    if (showingFavorites) "Toque na estrela de uma emissora para ela ficar aqui." else "Nenhuma emissora encontrada.",
                    style = OndaType.Small, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp),
                )
            }
            else -> items(shown, key = { it.id }) { station ->
                StationRow(
                    station = station,
                    playing = now?.radioId == station.id,
                    favorite = favorites.any { it.id == station.id },
                    canPlay = network,
                    onPlay = {
                        if (network) Playback.playStation(station, shown) else OndaSettings.setNetworkAllowed(true)
                    },
                    onFavorite = { RadioFavorites.toggle(station) },
                )
            }
        }
    }
}

@Composable
private fun StationRow(
    station: RadioStation,
    playing: Boolean,
    favorite: Boolean,
    canPlay: Boolean,
    onPlay: () -> Unit,
    onFavorite: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onPlay).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(if (playing) OndaColors.Accent else OndaColors.Surface3),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (playing) OndaIcons.Wave else OndaIcons.Radio, null, Modifier.size(24.dp),
                tint = if (playing) OndaColors.AccentInk else OndaColors.AccentOnBg,
            )
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(station.name, style = OndaType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (playing) "Tocando agora · ${station.subtitle}" else station.subtitle,
                style = OndaType.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            if (favorite) OndaIcons.StarFilled else OndaIcons.Star,
            if (favorite) "Tirar das favoritas" else "Favoritar",
            Modifier.size(40.dp).clip(RoundedCornerShape(20.dp)).clickable(onClick = onFavorite).padding(9.dp),
            tint = if (favorite) OndaColors.AccentOnBg else OndaColors.Muted,
        )
    }
}
