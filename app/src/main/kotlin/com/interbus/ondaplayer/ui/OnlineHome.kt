package com.interbus.ondaplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.interbus.ondaplayer.data.OnlineStore
import com.interbus.ondaplayer.online.OnlineTrack
import com.interbus.ondaplayer.playback.Playback

/** Home do Onda Online: a mesma linguagem do Início, com o que é do usuário primeiro. */
@Composable
fun OnlineHomeScreen() {
    val nav = LocalNav.current
    val online by OnlineStore.data.collectAsState()
    val resume = online.resume?.let { r -> online.track(r.videoId)?.let { it to r.positionMs } }
    val recent = online.recentTracks.take(20)
    val favorites = online.favoriteTracks.take(20)

    LazyColumn(Modifier.fillMaxSize().statusBarsPadding()) {
        enterItem(0) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(OndaIcons.Globe, null, Modifier.size(28.dp), tint = OndaColors.Accent)
                    Spacer(Modifier.width(8.dp))
                    Text("online.", style = OndaType.Display.copy(fontSize = OndaType.Title.fontSize * 1.22f))
                }
                Spacer(Modifier.weight(1f))
                CircleButton(OndaIcons.Heart, "Biblioteca online", { nav.open(Route.OnlineLibrary) })
            }
        }
        enterItem(1) {
            // O campo abre a busca de verdade: aqui ele é só o convite.
            Box(Modifier.padding(horizontal = 20.dp, vertical = 6.dp).clickable(onClickLabel = "Pesquisar no catálogo") { nav.open(Route.OnlineSearch()) }) {
                OnlineSearchField("", {}, {}, Modifier.fillMaxWidth(), hint = "Pesquisar músicas, artistas, álbuns…")
                // Camada transparente por cima: o toque vai para a navegação, não para o campo.
                Box(Modifier.matchParentSize().clickable(onClickLabel = "Pesquisar no catálogo") { nav.open(Route.OnlineSearch()) })
            }
        }
        if (resume != null && Playback.now?.onlineId != resume.first.videoId) {
            enterItem(2) { ContinueOnlineCard(resume.first, resume.second) }
        }
        if (recent.isNotEmpty()) {
            enterItem(3) {
                OnlineSectionHeader("Tocadas recentemente", "Ver todas") { nav.open(Route.OnlineLibrary) }
                OnlineTrackShelf(recent, "Recentes")
            }
        }
        if (favorites.isNotEmpty()) {
            enterItem(4) {
                OnlineSectionHeader("Favoritas online", "Ver todas") { nav.open(Route.OnlineLibrary) }
                OnlineTrackShelf(favorites, "Favoritas online")
            }
        }
        if (recent.isEmpty() && favorites.isEmpty() && resume == null) {
            enterItem(5) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(OndaIcons.Globe, null, Modifier.size(44.dp), tint = OndaColors.Faint)
                    Text("Seu Onda, agora online", style = OndaType.CardTitle, modifier = Modifier.padding(top = 14.dp))
                    Text(
                        "Pesquise uma música ou cole um link. O que você tocar aparece aqui, no mesmo player e na mesma fila das suas músicas.",
                        style = OndaType.Small, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
        item { Spacer(Modifier.height(LocalBottomSpace.current)) }
    }
}

@Composable
internal fun OnlineSectionHeader(title: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 26.dp), verticalAlignment = Alignment.Bottom) {
        Text(title, style = OndaType.Title, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (action != null && onAction != null) {
            Text(action, style = OndaType.Small.copy(color = OndaColors.Soft), modifier = Modifier.clickable(onClick = onAction))
        }
    }
}

/** Prateleira horizontal de músicas online (capa quadrada + título + artista). */
@Composable
internal fun OnlineTrackShelf(tracks: List<OnlineTrack>, origin: String) {
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 14.dp)) {
        items(tracks, key = { it.videoId }) { t ->
            val index = tracks.indexOf(t)
            Column(Modifier.width(112.dp).clickable { Playback.playOnline(tracks, index, from = origin) }) {
                Cover(t.coverRef(), Modifier.size(112.dp), RoundedCornerShape(18.dp))
                Text(t.title, style = OndaType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
                Text(t.artist, style = OndaType.Small, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** "Continuar ouvindo": a última música online, do ponto em que parou. */
@Composable
private fun ContinueOnlineCard(track: OnlineTrack, positionMs: Long) {
    val nav = LocalNav.current
    Box(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp).height(150.dp).clip(RoundedCornerShape(26.dp))
            .border(1.dp, OndaColors.Line, RoundedCornerShape(26.dp))
            .clickable {
                Playback.playOnline(listOf(track), 0, from = "Continuar ouvindo")
                Playback.controller?.let { if (positionMs > 5000) it.seekTo(positionMs) }
                nav.openPlayer()
            },
    ) {
        BlurredBackdrop(track.coverRef(), Modifier.fillMaxSize(), radius = 60.dp, alpha = 0.9f)
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Color(0xCC0B0B0A), 0.6f to Color(0x660B0B0A), 1f to Color(0x1A0B0B0A))))
        Row(Modifier.fillMaxSize().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(track.coverRef(), Modifier.size(118.dp), RoundedCornerShape(20.dp))
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                SectionLabel("Continuar ouvindo")
                Text(track.title, style = OndaType.CardTitle, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                Text(track.artist, style = OndaType.Small.copy(color = OndaColors.Soft), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (track.durationMs > 0) {
                    Box(Modifier.padding(top = 12.dp).fillMaxWidth().height(3.dp).clip(RoundedCornerShape(50)).background(Color(0x33FFFFFF))) {
                        Box(Modifier.fillMaxWidth((positionMs.toFloat() / track.durationMs).coerceIn(0.02f, 1f)).height(3.dp).background(OndaColors.Accent))
                    }
                    Text("${formatDuration(positionMs)} de ${formatDuration(track.durationMs)}", style = OndaType.Tiny, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
    }
}

/** Favoritas e histórico online. */
@Composable
fun OnlineLibraryScreen() {
    val nav = LocalNav.current
    val online by OnlineStore.data.collectAsState()
    var tab by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(0) }
    val favorites = online.favoriteTracks
    val recent = online.recentTracks
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        BackHeader("Biblioteca online", nav.back)
        Row(Modifier.padding(start = 20.dp, top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Favoritas (${favorites.size})", tab == 0) { tab = 0 }
            Chip("Histórico (${recent.size})", tab == 1) { tab = 1 }
        }
        val list = if (tab == 0) favorites else recent
        val origin = if (tab == 0) "Favoritas online" else "Histórico online"
        LazyColumn(Modifier.fillMaxSize().padding(top = 10.dp)) {
            if (list.isNotEmpty()) {
                item("actions") {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PillButton("Tocar", OndaIcons.Play, { Playback.playOnline(list, 0, from = origin) }, height = 44.dp)
                        PillButton("Aleatório", OndaIcons.Shuffle, { Playback.playOnline(list, shuffle = true, from = origin) }, background = Color(0x1AFFFFFF), content = OndaColors.Text, height = 44.dp)
                        if (tab == 1) PillButton("Limpar", null, { OnlineStore.clearHistory() }, background = Color.Transparent, content = OndaColors.Muted, height = 44.dp)
                    }
                }
                itemsIndexed(list, key = { _, t -> t.videoId }) { i, t -> OnlineRow(t, list, i, origin) }
            } else {
                item("empty") {
                    Text(
                        if (tab == 0) "Toque no coração de uma música online para guardá-la aqui." else "O que você ouvir online aparece aqui.",
                        style = OndaType.Small, modifier = Modifier.padding(24.dp),
                    )
                }
            }
            item { Spacer(Modifier.height(LocalBottomSpace.current)) }
        }
    }
}
