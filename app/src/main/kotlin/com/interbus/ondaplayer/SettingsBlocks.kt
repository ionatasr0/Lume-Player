package com.interbus.ondaplayer

import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** The custom pieces of Configurações 2.0 (home styles, icons, hotbar editor, widget preview, scan, storage, about). */
@Composable internal fun SettingsBlock(kind: String, s: SettingsUiState, a: SettingsActions, t: SettingsText) {
    val c = s.colors
    when (kind) {
        "home-styles" -> Column(Modifier.fillMaxWidth().semantics { contentDescription = t("Estilo do Início", "Home style", "Estilo de inicio") }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
          for (pair in OndaSettings.HOME_STYLE.options.chunked(2)) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (id in pair) {
                val on = s.choice(OndaSettings.HOME_STYLE) == id
                Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(c.surface).border(2.dp, if (on) c.brand else c.border, RoundedCornerShape(16.dp))
                    .selectable(on, role = Role.RadioButton) { a.set(OndaSettings.HOME_STYLE.name, id) }.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Column(Modifier.fillMaxWidth().height(110.dp).clip(RoundedCornerShape(12.dp)).background(c.bg).padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val accent = if (on) c.brand else c.dashed
                        val block = c.border
                        when (id) {
                            "pastas" -> { MiniBar(8, .6f, accent); MiniPair(22, block); MiniPair(22, block); MiniBar(18, 1f, block) }
                            "classico" -> { MiniBar(34, 1f, block); MiniBar(7, .5f, accent); MiniPair(14, block); MiniBar(7, .4f, accent); MiniPair(14, block) }
                            "agora" -> { MiniBar(7, .4f, block); MiniBar(12, .8f, block); MiniBar(4, 1f, accent); MiniBar(16, 1f, block); MiniPair(34, accent) }
                            else -> { MiniBar(7, .5f, accent); MiniBar(13, 1f, block); MiniBar(13, 1f, block); MiniBar(13, 1f, block); Spacer(Modifier.weight(1f)); MiniBar(11, 1f, accent) }
                        }
                    }
                    PlText(SettingsPages.homeStyleName(id, t), c.text, 13, FontWeight.Bold)
                    PlText(when (id) {
                        "pastas" -> t("Pastas e Labs no Início (atual).", "Folders and Labs on Home (current).", "Carpetas y Labs en Inicio (actual).")
                        "classico" -> t("Cards grandes, músicas, playlists e pastas favoritas.", "Big cards, songs, playlists and favorite folders.", "Tarjetas grandes, canciones, listas y carpetas favoritas.")
                        "agora" -> t("Seus momentos e cartões coloridos para navegar. Sem biblioteca.", "Your moments and colored cards to get around. No library.", "Tus momentos y tarjetas de colores para navegar. Sin biblioteca.")
                        else -> t("Player e Labs na hotbar, sem miniplayer.", "Player and Labs in the hotbar, no mini player.", "Reproductor y Labs en la barra, sin minirreproductor.")
                    }, c.muted, 11, FontWeight.Normal, lines = 4)
                }
            }
          }
        }
        "app-icons" -> Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (id in AppIcons.IDS) {
                val on = s.choice(OndaSettings.APP_ICON) == id
                Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).selectable(on, role = Role.RadioButton) { a.set(OndaSettings.APP_ICON.name, id) }.padding(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(76.dp).border(if (on) 3.dp else 1.dp, if (on) c.brand else c.border, RoundedCornerShape(22.dp)).padding(5.dp)) {
                        Image(painterResource(AppIcons.preview(id)), null, Modifier.fillMaxSize().clip(RoundedCornerShape(18.dp)))
                    }
                    PlText(when (id) { "smile" -> "Onda Smile"; "flow" -> "Onda Flow"; else -> "Original" }, if (on) c.text else c.muted, 13, if (on) FontWeight.Bold else FontWeight.SemiBold)
                }
            }
        }
        "hotbar" -> Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val bar = s.hotbar
            // Live preview of the bar itself.
            Row(Modifier.fillMaxWidth().height(60.dp).clip(RoundedCornerShape(22.dp)).background(c.bg).border(1.dp, c.border, RoundedCornerShape(22.dp)).padding(horizontal = 8.dp).semantics(mergeDescendants = true) {
                contentDescription = t("Prévia da hotbar: ", "Hotbar preview: ", "Vista previa de la barra: ") + bar.joinToString(", ") { SettingsPages.hotbarName(it, t) }
            }, horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.CenterVertically) {
                for (id in bar) Box(Modifier.size(48.dp, 42.dp).clip(RoundedCornerShape(14.dp)).background(if (id == "settings") c.chip else Color.Transparent), contentAlignment = Alignment.Center) { SettingsGlyph(id, if (id == "settings" || id == "sua") c.brand else c.text, 22.dp) }
            }
            Spacer(Modifier.height(6.dp))
            bar.forEachIndexed { i, id ->
                val fixed = id == "settings"; val name = SettingsPages.hotbarName(id, t)
                Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(c.chip), contentAlignment = Alignment.Center) { SettingsGlyph(id, c.brand, 18.dp) }
                    PlText(name, c.text, 15, modifier = Modifier.weight(1f))
                    IconAction(t("Mover $name para a esquerda", "Move $name left", "Mover $name a la izquierda"), "up", c, i > 0) {
                        val n = s.hotbar.toMutableList(); n[i] = n[i - 1]; n[i - 1] = id; a.set(OndaSettings.HOTBAR, org.json.JSONArray(n))
                    }
                    IconAction(if (fixed) t("Configurações fica sempre na hotbar", "Settings always stays in the hotbar", "Ajustes siempre queda en la barra") else t("Tirar $name da hotbar", "Remove $name from the hotbar", "Quitar $name de la barra"), "close", c, !fixed) {
                        a.set(OndaSettings.HOTBAR, org.json.JSONArray(s.hotbar.filter { it != id }))
                    }
                }
            }
            val available = OndaSettings.HOTBAR_ITEMS.filter { it !in bar }
            val full = bar.size >= OndaSettings.HOTBAR_MAX
            PlText(if (full) t("A hotbar tem no máximo 5 atalhos. Tire um para adicionar outro.", "The hotbar holds up to 5 shortcuts. Remove one to add another.", "La barra tiene como máximo 5 accesos. Quita uno para añadir otro.") else t("Adicionar à hotbar:", "Add to the hotbar:", "Añadir a la barra:"), c.muted, 12, FontWeight.Normal, lines = 2, modifier = Modifier.padding(top = 6.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (id in available) Pill("+ " + SettingsPages.hotbarName(id, t), Color.Transparent, if (full) c.muted.copy(alpha = .6f) else c.text, 36.dp, enabled = !full, border = c.dashed, click = {
                    val n = s.hotbar.filter { it != "settings" } + id; a.set(OndaSettings.HOTBAR, org.json.JSONArray(n + "settings"))
                })
                Pill(t("Restaurar padrão", "Restore default", "Restaurar estándar"), Color.Transparent, c.text.copy(alpha = .85f), 36.dp, border = c.dashed, click = { a.set(OndaSettings.HOTBAR, org.json.JSONArray(OndaSettings.HOTBAR_DEFAULT)) })
            }
        }
        "widget-preview" -> Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val light = when (s.choice(OndaSettings.WIDGET_THEME)) { "claro" -> true; "escuro" -> false; else -> s.webValue("theme", "dark") == "light" }
            val alpha = 1f - s.number(OndaSettings.WIDGET_ALPHA) / 100f
            val adaptive = s.flag(OndaSettings.WIDGET_ADAPTIVE)
            val bg = if (adaptive) Brush.linearGradient(listOf(Color(0xFF405C7A).copy(alpha = alpha), Color(0xFF16202E).copy(alpha = alpha)))
                else Brush.linearGradient(listOf((if (light) Color(0xFFF4F4F5) else Color(0xFF161618)).copy(alpha = alpha), (if (light) Color(0xFFF4F4F5) else Color(0xFF161618)).copy(alpha = alpha)))
            val ink = if (light && !adaptive) Color(0xFF111111) else Color(0xFFF2F2F2)
            val ink2 = ink.copy(alpha = .7f)
            val kind = s.widgetKind
            val width = if (kind == "pequeno") 170.dp else 310.dp
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Brush.linearGradient(listOf(Color(0xFF3A3F55), Color(0xFF1E2230)))).padding(vertical = 22.dp), contentAlignment = Alignment.Center) {
                Column(Modifier.width(width).clip(RoundedCornerShape(24.dp)).background(bg).padding(12.dp).semantics(mergeDescendants = true) { contentDescription = t("Prévia do widget", "Widget preview", "Vista previa del widget") }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (kind != "playlists") Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(if (kind == "pequeno") 40.dp else 48.dp).clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(listOf(Color(0xFF5C80A4), Color(0xFF1A283A)))))
                        Column(Modifier.weight(1f)) { PlText(t("Sua música", "Your song", "Tu canción"), ink, 14, FontWeight.Bold); if (kind != "pequeno") PlText(t("Artista", "Artist", "Artista"), ink2, 12, FontWeight.Normal) }
                        Box(Modifier.size(34.dp).clip(CircleShape).background(ink), contentAlignment = Alignment.Center) { SettingsGlyph("player", if (ink == Color(0xFF111111)) Color.White else Color.Black, 14.dp) }
                    }
                    if (kind == "grande" || kind == "avancado") Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(ink.copy(alpha = .2f))) { Box(Modifier.fillMaxWidth(.35f).height(3.dp).background(ink)) }
                    if (kind == "avancado") Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        PlText(t("A SEGUIR", "UP NEXT", "A CONTINUACIÓN"), ink2, 11, FontWeight.Bold)
                        PlText(t("Próxima faixa · Artista", "Next track · Artist", "Siguiente pista · Artista"), ink, 12, FontWeight.Normal)
                        PlText(t("Depois dela · Artista", "After that · Artist", "Después · Artista"), ink, 12, FontWeight.Normal)
                    }
                    if (kind == "playlists") Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (row in listOf(listOf(t("Playlist", "Playlist", "Lista"), t("Pasta favorita", "Favorite folder", "Carpeta favorita")), listOf(t("Playlist", "Playlist", "Lista"), t("Pasta favorita", "Favorite folder", "Carpeta favorita"))))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { for (name in row) Box(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(ink.copy(alpha = .1f)).padding(10.dp)) { PlText(name, ink, 12) } }
                    }
                }
            }
            PlText(t("Prévia · ", "Preview · ", "Vista previa · ") + widgetName(kind, t), c.muted, 12, FontWeight.Normal)
        }
        "widget-kinds" -> Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 12.dp).semantics { contentDescription = t("Modelo do widget", "Widget model", "Modelo del widget") }, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (id in listOf("pequeno", "medio", "grande", "avancado", "playlists")) {
                val on = s.widgetKind == id
                Box(Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(20.dp)).background(if (on) c.chip else Color.Transparent).border(1.dp, if (on) c.brand else c.dashed, RoundedCornerShape(20.dp))
                    .selectable(on, role = Role.RadioButton) { s.widgetKind = id }.padding(horizontal = 14.dp, vertical = 10.dp), contentAlignment = Alignment.Center) { PlText(widgetName(id, t), if (on) c.text else c.muted, 13) }
            }
        }
        "scan" -> {
            val lib = s.web.optJSONObject("library") ?: org.json.JSONObject()
            val busy = lib.optBoolean("busy")
            Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        PlText(if (busy) t("Verificando a biblioteca…", "Checking the library…", "Revisando la biblioteca…") else t("Atualizar biblioteca", "Update library", "Actualizar biblioteca"), c.text, 15)
                        PlText(lib.optString("message").ifBlank { lib.optString("last").ifBlank { t("Procura músicas novas, alteradas e removidas nas pastas autorizadas.", "Looks for new, changed and removed songs in the authorized folders.", "Busca canciones nuevas, cambiadas y eliminadas en las carpetas autorizadas.") } },
                            c.muted, 13, FontWeight.Normal, lines = 4, modifier = Modifier.semantics { stateDescription = if (busy) "busy" else "idle" })
                    }
                    Pill(if (busy) t("Cancelar", "Cancel", "Cancelar") else t("Atualizar", "Update", "Actualizar"), if (busy) c.chip else c.brand, if (busy) c.text else c.onBrand, 40.dp, click = { a.click(if (busy) "library-engine-cancel" else "library-engine-sync") })
                }
                if (busy) {
                    val shift by rememberInfiniteTransition(label = "scan").animateFloat(0f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "scan")
                    BoxWithConstraints(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(c.border)) {
                        Box(Modifier.offset(x = maxWidth * (shift * 1.4f - .4f)).fillMaxWidth(.4f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(c.brand))
                    }
                }
                if (lib.optString("summary").isNotBlank()) PlText(lib.optString("summary"), c.muted, 12, FontWeight.Normal)
            }
        }
        "storage" -> {
            val st = s.storage
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(c.surface).border(1.dp, c.border, RoundedCornerShape(22.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PlText(st?.let { SettingsText.bytes(it.total, s.lang) } ?: "…", c.text, 32, title = true)
                    PlText(t("usados pelo Onda", "used by Onda", "usados por Onda"), c.muted, 14, FontWeight.Normal, modifier = Modifier.padding(bottom = 6.dp))
                }
                if (st != null) {
                    val parts = listOf(t("Cache", "Cache", "Caché") to st.cache, t("Letras", "Lyrics", "Letras") to st.lyrics, "Onda Vault" to st.vault, t("Cópias antigas", "Old copies", "Copias antiguas") to st.legacy, t("Dados do app", "App data", "Datos de la app") to st.data)
                    val colors = listOf(c.brand, Color(0xFF93C5FD), Color(0xFFFCD34D), Color(0xFFF0ABFC), c.muted)
                    val total = st.total.coerceAtLeast(1)
                    Row(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(c.border), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        parts.forEachIndexed { i, (_, v) -> if (v > 0) Box(Modifier.weight(maxOf(v.toFloat() / total, .015f)).fillMaxHeight().background(colors[i])) }
                    }
                    parts.chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            row.forEach { (name, v) -> val i = parts.indexOfFirst { it.first == name }
                                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Box(Modifier.size(10.dp).clip(CircleShape).background(colors[i])); PlText(name, c.text.copy(alpha = .85f), 13, FontWeight.Normal, modifier = Modifier.weight(1f)); PlText(SettingsText.bytes(v, s.lang), c.text, 13)
                                }
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        "about" -> Column(Modifier.fillMaxWidth().padding(vertical = 18.dp).semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Image(painterResource(AppIcons.preview(s.choice(OndaSettings.APP_ICON))), null, Modifier.size(84.dp).clip(RoundedCornerShape(26.dp)))
            PlText("Onda Player", c.text, 26, title = true)
            PlText(t("Versão ", "Version ", "Versión ") + s.version + " · build " + s.build, c.muted, 14, FontWeight.Normal)
            Box(Modifier.clip(CircleShape).background(c.chip).padding(horizontal = 12.dp, vertical = 6.dp)) { PlText(t("Feito por JoojDevs", "Made by JoojDevs", "Hecho por JoojDevs"), c.text, 12) }
        }
    }
}

internal fun widgetName(id: String, t: SettingsText) = when (id) {
    "pequeno" -> t("Pequeno", "Small", "Pequeño"); "medio" -> t("Médio", "Medium", "Mediano"); "grande" -> t("Grande", "Large", "Grande")
    "avancado" -> t("Avançado", "Advanced", "Avanzado"); else -> t("Playlists e pastas", "Playlists and folders", "Listas y carpetas")
}

@Composable private fun IconAction(label: String, glyph: String, c: PlaylistColors, enabled: Boolean, click: () -> Unit) =
    Box(Modifier.size(40.dp).clip(CircleShape).clickable(enabled = enabled, role = Role.Button, onClickLabel = label, onClick = click).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        SettingsGlyph(glyph, if (enabled) c.text.copy(alpha = .85f) else c.dashed, 16.dp, 2.2f)
    }

@Composable private fun MiniBar(h: Int, w: Float, color: Color) = Box(Modifier.fillMaxWidth(w).height(h.dp).clip(RoundedCornerShape(4.dp)).background(color))
@Composable private fun MiniPair(h: Int, color: Color) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
    Box(Modifier.weight(1f).height(h.dp).clip(RoundedCornerShape(4.dp)).background(color)); Box(Modifier.weight(1f).height(h.dp).clip(RoundedCornerShape(4.dp)).background(color))
}
