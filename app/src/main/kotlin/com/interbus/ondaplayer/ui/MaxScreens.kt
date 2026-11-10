package com.interbus.ondaplayer.ui

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import com.interbus.ondaplayer.data.AccountState
import com.interbus.ondaplayer.data.AccountStore
import com.interbus.ondaplayer.data.Library
import com.interbus.ondaplayer.data.OnlineStore
import com.interbus.ondaplayer.data.UserData
import com.interbus.ondaplayer.online.AccountLibrary
import com.interbus.ondaplayer.online.CatalogItem
import com.interbus.ondaplayer.online.CatalogKind
import com.interbus.ondaplayer.online.CatalogPage
import com.interbus.ondaplayer.online.OnlineCatalog
import com.interbus.ondaplayer.online.OnlineTrack
import com.interbus.ondaplayer.playback.CoverRef
import com.interbus.ondaplayer.playback.Playback
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

// ───────────────────────── Aparelho: o offline num lugar só ─────────────────────────

private enum class DeviceSection(val label: String) { Inicio("Início"), Pastas("Pastas"), Albuns("Álbuns"), Artistas("Artistas"), Playlists("Playlists") }

/**
 * A aba Aparelho reúne as telas do Onda Player original (Início local, Pastas, Álbuns, Artistas e
 * Playlists). Cada uma continua sendo a mesma tela; aqui só ganham um seletor em cima.
 */
@Composable
fun DeviceHubScreen(lib: Library, user: UserData, needsPermission: Boolean, loading: Boolean, onRequestPermission: () -> Unit) {
    var section by rememberSaveable { mutableStateOf(DeviceSection.Inicio) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DeviceSection.entries.forEach { s -> Chip(s.label, section == s) { section = s } }
        }
        // As telas abaixo já aplicam a barra de status: aqui ela já foi descontada.
        Box(Modifier.weight(1f).fillMaxWidth().consumeWindowInsets(WindowInsets.statusBars)) {
            when {
                needsPermission -> DevicePermission(onRequestPermission)
                loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = OndaColors.Accent) }
                else -> when (section) {
                    DeviceSection.Inicio -> HomeScreen(lib, user, onSeeAllFolders = { section = DeviceSection.Pastas })
                    DeviceSection.Pastas -> FoldersScreen(lib, user)
                    DeviceSection.Albuns -> AlbumsScreen(lib)
                    DeviceSection.Artistas -> ArtistsScreen(lib, user)
                    DeviceSection.Playlists -> PlaylistsScreen(lib, user)
                }
            }
        }
    }
}

@Composable
private fun DevicePermission(onRequest: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(OndaIcons.Folder, null, Modifier.size(44.dp), tint = OndaColors.Faint)
        Text("Suas músicas do aparelho", style = OndaType.CardTitle, modifier = Modifier.padding(top = 14.dp))
        Text(
            "Para tocar os arquivos guardados no celular, o Onda precisa de acesso às músicas. O streaming funciona sem isso.",
            style = OndaType.Small, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp),
        )
        PillButton("Permitir acesso às músicas", null, onRequest, Modifier.padding(top = 22.dp), background = OndaColors.Accent, content = OndaColors.AccentInk)
    }
}

// ───────────────────────── Biblioteca ─────────────────────────

@Composable
fun MaxLibraryScreen() {
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val account by AccountStore.state.collectAsState()
    val library by AccountLibrary.state.collectAsState()
    val online by OnlineStore.data.collectAsState()
    var creating by remember { mutableStateOf(false) }
    var showAccount by remember { mutableStateOf(false) }
    val signedIn = account is AccountState.SignedIn || account is AccountState.Checking
    LaunchedEffect(signedIn) { if (signedIn) AccountLibrary.refresh() }
    val accountPlaylists = when (val s = library) {
        is AccountLibrary.State.Ready -> s.playlists
        is AccountLibrary.State.Loading -> s.previous
        is AccountLibrary.State.Error -> s.previous
        AccountLibrary.State.Idle -> emptyList()
    }

    LazyColumn(Modifier.fillMaxSize().statusBarsPadding()) {
        enterItem(0) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("biblioteca.", style = OndaType.Display.copy(fontSize = OndaType.Title.fontSize * 1.22f), modifier = Modifier.weight(1f))
                CircleButton(OndaIcons.Plus, "Criar playlist", { creating = true }, size = 40.dp, iconSize = 18.dp)
                Spacer(Modifier.width(8.dp))
                when (val a = account) {
                    is AccountState.SignedIn -> Box(Modifier.size(40.dp).clip(CircleShape).clickable(onClickLabel = "Conta") { showAccount = true }) {
                        Cover(CoverRef(0L, 0L, a.account.avatarUrl), Modifier.fillMaxSize(), CircleShape)
                    }
                    else -> Unit
                }
            }
        }
        // ── Conta ──
        when (val a = account) {
            AccountState.SignedOut -> enterItem(1) {
                AccountCard(
                    title = "Entre com sua conta",
                    text = "Veja e crie suas playlists do YouTube Music, suas músicas curtidas e álbuns salvos. Sem conta, o Onda continua funcionando.",
                    action = "Entrar com Google",
                ) { nav.open(Route.Login) }
            }
            AccountState.Expired -> enterItem(1) {
                AccountCard(
                    title = "Sua sessão expirou",
                    text = "O Google encerrou o acesso desta conta no Onda. Entre de novo para ver suas playlists.",
                    action = "Entrar de novo",
                ) { nav.open(Route.Login) }
            }
            else -> {
                enterItem(1) {
                    Column {
                        SectionLabel("Sua conta", Modifier.padding(start = 20.dp, top = 18.dp, bottom = 6.dp))
                        LibraryLink(OndaIcons.HeartFilled, "Músicas curtidas", "No YouTube Music") {
                            nav.open(Route.OnlineBrowse(AccountLibrary.LIKED, CatalogKind.PLAYLIST.name, "Músicas curtidas"))
                        }
                        LibraryLink(OndaIcons.Disc, "Álbuns salvos", null) { nav.open(Route.AccountCollection(AccountLibrary.ALBUMS, "Álbuns salvos")) }
                        LibraryLink(OndaIcons.Mic, "Artistas", null) { nav.open(Route.AccountCollection(AccountLibrary.ARTISTS, "Artistas")) }
                    }
                }
                item(key = "acc_playlists_label") {
                    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        SectionLabel("Playlists da conta", Modifier.weight(1f))
                        if (library is AccountLibrary.State.Loading) CircularProgressIndicator(color = OndaColors.Accent, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    }
                }
                if (library is AccountLibrary.State.Error && accountPlaylists.isEmpty()) {
                    item(key = "acc_error") { OnlineError("Não foi possível carregar suas playlists.", { scope.launch { AccountLibrary.refresh(force = true) } }) }
                }
                if (library is AccountLibrary.State.Ready && accountPlaylists.isEmpty()) {
                    item(key = "acc_empty") { Text("Nenhuma playlist na conta ainda. Toque em + para criar.", style = OndaType.Small, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) }
                }
                itemsIndexed(accountPlaylists, key = { _, p -> "acc:${p.id}" }) { i, p ->
                    OnlineItemRow(CatalogItem(p.id, CatalogKind.PLAYLIST, p.title, p.subtitle, p.artUrl), i) {
                        nav.open(Route.OnlineBrowse(p.id, CatalogKind.PLAYLIST.name, p.title, p.subtitle, p.artUrl))
                    }
                }
            }
        }
        // ── Do Onda (no aparelho, com ou sem conta) ──
        item(key = "onda_label") { SectionLabel("Playlists do Onda", Modifier.padding(start = 20.dp, top = 22.dp, bottom = 6.dp)) }
        if (online.playlists.isEmpty()) {
            item(key = "onda_empty") {
                Text("Playlists guardadas no aparelho, com músicas online. Toque em + para criar.", style = OndaType.Small, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            }
        }
        items(online.playlists, key = { "onda:${it.id}" }) { p ->
            val first = p.videoIds.firstOrNull()?.let(online::track)
            OnlineItemRow(CatalogItem(p.id, CatalogKind.PLAYLIST, p.name, plural(p.videoIds.size, "música", "músicas"), first?.artUrl), 20) {
                nav.open(Route.OndaPlaylist(p.id))
            }
        }
        item(key = "mine_label") { SectionLabel("No Onda", Modifier.padding(start = 20.dp, top = 22.dp, bottom = 6.dp)) }
        item(key = "favs") { LibraryLink(OndaIcons.Heart, "Favoritas", plural(online.favorites.size, "música", "músicas")) { nav.open(Route.OnlineLibrary) } }
        item(key = "hist") { LibraryLink(OndaIcons.History, "Histórico", plural(online.recent.size, "música", "músicas")) { nav.open(Route.OnlineHistory) } }
        item { Spacer(Modifier.height(LocalBottomSpace.current)) }
    }

    if (creating) {
        NewPlaylistDialog(onAccount = signedIn, onDismiss = { creating = false }) { name, inAccount ->
            creating = false
            if (inAccount) scope.launch { AccountLibrary.create(name) } else OnlineStore.createPlaylist(name)
        }
    }
    if (showAccount) {
        val a = account as? AccountState.SignedIn
        Dialog(onDismissRequest = { showAccount = false }) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(OndaColors.Surface2).padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Cover(CoverRef(0L, 0L, a?.account?.avatarUrl), Modifier.size(72.dp), CircleShape)
                Text(a?.account?.name.orEmpty(), style = OndaType.CardTitle, modifier = Modifier.padding(top = 12.dp))
                a?.account?.handle?.let { Text(it, style = OndaType.Small) }
                Text(
                    "A sessão fica guardada só neste aparelho. Sair apaga a sessão e os cookies do login.",
                    style = OndaType.Tiny, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 12.dp),
                )
                PillButton("Sair da conta", null, { showAccount = false; AccountLibrary.signOut() }, Modifier.padding(top = 18.dp),
                    background = Color(0x26FFFFFF), content = OndaColors.Text, height = 46.dp)
            }
        }
    }
}

@Composable
private fun AccountCard(title: String, text: String, action: String, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp).clip(RoundedCornerShape(24.dp))
            .background(OndaColors.Surface).border(1.dp, OndaColors.Line, RoundedCornerShape(24.dp)).padding(20.dp),
    ) {
        Text(title, style = OndaType.CardTitle)
        Text(text, style = OndaType.Small, modifier = Modifier.padding(top = 6.dp))
        PillButton(action, OndaIcons.Globe, onClick, Modifier.padding(top = 16.dp), background = OndaColors.Accent, content = OndaColors.AccentInk, height = 46.dp)
    }
}

@Composable
private fun LibraryLink(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)).background(OndaColors.Surface2), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(20.dp), tint = OndaColors.Accent)
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(title, style = OndaType.Body)
            if (subtitle != null) Text(subtitle, style = OndaType.Tiny)
        }
        Icon(OndaIcons.ChevronRight, null, Modifier.size(18.dp), tint = OndaColors.Faint)
    }
}

// ───────────────────────── Login ─────────────────────────

/**
 * Login na página do próprio Google, dentro do app. Ao chegar no YouTube Music, o Onda lê os
 * cookies da sessão (só deste domínio), guarda no aparelho e fecha. Nenhum script nosso roda
 * na página e nada da sessão vai para log.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LoginScreen() {
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    var finishing by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(OndaColors.Bg).statusBarsPadding()) {
        BackHeader("Entrar com Google", nav.back)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    CookieManager.getInstance().apply { setAcceptCookie(true); removeAllCookies(null) }
                    WebView(context).apply {
                        // A página de login do Google precisa de JavaScript; o Onda não injeta nada nela.
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView, url: String?) {
                                if (finishing || url == null || !url.startsWith("https://music.youtube.com")) return
                                val cookie = CookieManager.getInstance().getCookie("https://music.youtube.com") ?: return
                                if (!AccountStore.hasSession(cookie)) return
                                finishing = true
                                CookieManager.getInstance().flush()
                                scope.launch {
                                    val ok = try { AccountLibrary.completeSignIn(cookie) } catch (c: CancellationException) { throw c } catch (_: Exception) { false }
                                    if (ok) nav.back() else { finishing = false; failed = true }
                                }
                            }
                        }
                        loadUrl(LOGIN_URL)
                    }
                },
                onRelease = { it.stopLoading(); it.destroy() },
            )
            if (finishing) {
                Box(Modifier.fillMaxSize().background(Color(0xCC0B0B0A)), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = OndaColors.Accent)
                        Text("Conectando sua conta…", style = OndaType.Body, modifier = Modifier.padding(top = 14.dp))
                    }
                }
            }
        }
        if (failed) Text("Não foi possível confirmar a conta. Tente de novo.", style = OndaType.Small, modifier = Modifier.padding(16.dp))
    }
}

private const val LOGIN_URL = "https://accounts.google.com/ServiceLogin?ltmpl=music&service=youtube&continue=https%3A%2F%2Fmusic.youtube.com%2F"

// ───────────────────────── Playlist do Onda ─────────────────────────

@Composable
fun OndaPlaylistScreen(id: String) {
    val nav = LocalNav.current
    val online by OnlineStore.data.collectAsState()
    val playlist = online.playlist(id)
    var renaming by remember { mutableStateOf(false) }
    if (playlist == null) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            BackHeader("Playlist", nav.back)
            Text("Esta playlist foi apagada.", style = OndaType.Small, modifier = Modifier.padding(20.dp))
        }
        return
    }
    val tracks = remember(playlist, online.tracks) { online.playlistTracks(id) }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding()) {
        item(key = "header") {
            BackHeader(null, nav.back) {
                CircleButton(OndaIcons.Edit, "Renomear", { renaming = true }, size = 40.dp, iconSize = 18.dp)
            }
            Column(Modifier.padding(horizontal = 20.dp)) {
                Text(playlist.name, style = OndaType.Hero, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("Playlist do Onda · ${plural(tracks.size, "música", "músicas")}", style = OndaType.Small, modifier = Modifier.padding(top = 6.dp))
            }
            if (tracks.isNotEmpty()) Row(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Tocar", OndaIcons.Play, { Playback.playOnline(tracks, 0, from = playlist.name) }, height = 46.dp)
                PillButton("Aleatório", OndaIcons.Shuffle, { Playback.playOnline(tracks, shuffle = true, from = playlist.name) }, background = Color(0x1AFFFFFF), content = OndaColors.Text, height = 46.dp)
            }
        }
        if (tracks.isEmpty()) item(key = "empty") {
            Text("Vazia por enquanto. No menu ⋮ de qualquer música online, use “Adicionar a uma playlist”.", style = OndaType.Small, modifier = Modifier.padding(20.dp))
        }
        itemsIndexed(tracks, key = { _, t -> t.videoId }) { i, t ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { OnlineRow(t, tracks, i, playlist.name) }
                CircleButton(OndaIcons.Close, "Tirar da playlist", { OnlineStore.removeFromPlaylist(id, t.videoId) },
                    background = Color.Transparent, border = false, tint = OndaColors.Muted, iconSize = 16.dp)
                Spacer(Modifier.width(8.dp))
            }
        }
        item(key = "delete") {
            Text(
                "Apagar playlist",
                style = OndaType.Small.copy(color = OndaColors.Muted),
                modifier = Modifier.padding(20.dp).clickable { OnlineStore.deletePlaylist(id); nav.back() },
            )
        }
        item { Spacer(Modifier.height(LocalBottomSpace.current)) }
    }
    if (renaming) {
        NameDialog("Renomear playlist", playlist.name, "Salvar", onDismiss = { renaming = false }) { name ->
            renaming = false
            OnlineStore.renamePlaylist(id, name)
        }
    }
}

// ───────────────────────── Coleções da conta (álbuns, artistas) ─────────────────────────

@Composable
fun AccountCollectionScreen(id: String, title: String) {
    val nav = LocalNav.current
    var page by remember(id) { mutableStateOf<CatalogPage?>(null) }
    var error by remember(id) { mutableStateOf(false) }
    var attempt by remember(id) { mutableStateOf(0) }
    LaunchedEffect(id, attempt) {
        error = false
        page = try { OnlineCatalog.library(id) } catch (c: CancellationException) { throw c } catch (_: Exception) { error = true; null }
    }
    val items = page?.items.orEmpty().filter { it.kind != CatalogKind.SONG }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding()) {
        item(key = "header") { BackHeader(title, nav.back) }
        when {
            error -> item(key = "error") { OnlineError("Não foi possível abrir “$title”.", { attempt++ }) }
            page == null -> item(key = "loading") { OnlineLoading() }
            items.isEmpty() -> item(key = "empty") { Text("Nada salvo aqui na sua conta.", style = OndaType.Small, modifier = Modifier.padding(20.dp)) }
        }
        itemsIndexed(items, key = { _, it -> "${it.kind}:${it.id}" }) { i, item -> OnlineItemRow(item, i) { nav.openCatalogItem(item) } }
        item { Spacer(Modifier.height(LocalBottomSpace.current)) }
    }
}

// ───────────────────────── Diálogos ─────────────────────────

@Composable
internal fun NameDialog(title: String, initial: String, confirm: String, onDismiss: () -> Unit, extra: @Composable () -> Unit = {}, onConfirm: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(OndaColors.Surface2).padding(22.dp)) {
            Text(title, style = OndaType.CardTitle)
            Box(
                Modifier.padding(top = 16.dp).fillMaxWidth().height(50.dp).clip(RoundedCornerShape(16.dp)).background(OndaColors.Surface)
                    .border(1.dp, OndaColors.Line, RoundedCornerShape(16.dp)).padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (name.isEmpty()) Text("Nome da playlist", style = OndaType.Body.copy(color = OndaColors.Faint, fontWeight = FontWeight.Normal))
                BasicTextField(
                    value = name, onValueChange = { name = it.take(150) }, singleLine = true,
                    textStyle = OndaType.Body.copy(fontWeight = FontWeight.Normal), cursorBrush = SolidColor(OndaColors.Accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (name.isNotBlank()) onConfirm(name.trim()) }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
            extra()
            Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
                PillButton("Cancelar", null, onDismiss, background = Color.Transparent, content = OndaColors.Soft, height = 44.dp)
                PillButton(confirm, null, { if (name.isNotBlank()) onConfirm(name.trim()) }, background = OndaColors.Accent, content = OndaColors.AccentInk, height = 44.dp, enabled = name.isNotBlank())
            }
        }
    }
}

/** Nova playlist: na conta (quando conectada) ou no Onda. */
@Composable
private fun NewPlaylistDialog(onAccount: Boolean, onDismiss: () -> Unit, onCreate: (String, Boolean) -> Unit) {
    var inAccount by remember { mutableStateOf(onAccount) }
    NameDialog("Nova playlist", "", "Criar", onDismiss, extra = {
        if (onAccount) Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Na conta", inAccount) { inAccount = true }
            Chip("No Onda", !inAccount) { inAccount = false }
        }
    }) { name -> onCreate(name, inAccount) }
}

/** Escolher a playlist para uma música online: as da conta (editáveis) e as do Onda. */
@Composable
internal fun AddToPlaylistDialog(track: OnlineTrack, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val account by AccountStore.state.collectAsState()
    val library by AccountLibrary.state.collectAsState()
    val online by OnlineStore.data.collectAsState()
    var creating by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    val signedIn = account is AccountState.SignedIn || account is AccountState.Checking
    LaunchedEffect(signedIn) { if (signedIn) AccountLibrary.refresh() }
    val accountLists = AccountLibrary.playlists.filter { it.editable }
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).clip(RoundedCornerShape(26.dp)).background(OndaColors.Surface2).padding(vertical = 18.dp)) {
            Text("Adicionar a uma playlist", style = OndaType.CardTitle, modifier = Modifier.padding(horizontal = 22.dp))
            Text(track.title, style = OndaType.Small, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 22.dp, vertical = 4.dp))
            status?.let { Text(it, style = OndaType.Small.copy(color = OndaColors.Accent), modifier = Modifier.padding(horizontal = 22.dp, vertical = 6.dp)) }
            LazyColumn(Modifier.weight(1f, fill = false)) {
                item(key = "new") { LibraryLink(OndaIcons.Plus, "Nova playlist", null) { creating = true } }
                if (signedIn) {
                    item(key = "acc") { SectionLabel("Na conta", Modifier.padding(start = 22.dp, top = 12.dp, bottom = 4.dp)) }
                    if (library is AccountLibrary.State.Loading && accountLists.isEmpty()) item(key = "accl") { OnlineLoading() }
                    items(accountLists, key = { "a:${it.id}" }) { p ->
                        LibraryLink(OndaIcons.Playlist, p.title, null) {
                            scope.launch {
                                status = if (AccountLibrary.add(p.id, track)) "Adicionada a “${p.title}”." else "O YouTube Music recusou. Tente de novo."
                            }
                        }
                    }
                }
                item(key = "onda") { SectionLabel("No Onda", Modifier.padding(start = 22.dp, top = 12.dp, bottom = 4.dp)) }
                items(online.playlists, key = { "o:${it.id}" }) { p ->
                    val already = track.videoId in p.videoIds
                    LibraryLink(OndaIcons.Playlist, p.name, if (already) "Já está nela" else plural(p.videoIds.size, "música", "músicas")) {
                        if (!already) { OnlineStore.addToPlaylist(p.id, track); status = "Adicionada a “${p.name}”." }
                    }
                }
            }
            PillButton("Fechar", null, onDismiss, Modifier.padding(start = 22.dp, top = 10.dp), background = Color(0x1AFFFFFF), content = OndaColors.Text, height = 44.dp)
        }
    }
    if (creating) {
        NewPlaylistDialog(onAccount = signedIn, onDismiss = { creating = false }) { name, inAccount ->
            creating = false
            if (inAccount) scope.launch {
                val id = AccountLibrary.create(name)
                status = if (id != null && AccountLibrary.add(id, track)) "Criada “$name” com a música." else "Não foi possível criar na conta."
            } else {
                val id = OnlineStore.createPlaylist(name)
                OnlineStore.addToPlaylist(id, track)
                status = "Criada “$name” com a música."
            }
        }
    }
}
