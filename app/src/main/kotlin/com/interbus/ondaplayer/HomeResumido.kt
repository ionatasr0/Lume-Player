package com.interbus.ondaplayer

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.json.JSONObject

/**
 * Onda Resumido › Início: one card to continue, four ways into the library and the last songs played.
 * No floating miniplayer: the player lives in the hotbar (android-compose-settings.js).
 */
@Composable internal fun HomeResumido(data: JSONObject, palette: List<Color>, action: (String, String) -> Unit) {
    val text = palette[1]; val surface = palette[2]; val border = palette[4]; val brand = palette[5]; val onBrand = palette[6]; val chip = palette[7]; val muted = palette[9]
    val now = data.optJSONObject("current")
    val counts = data.optJSONObject("counts") ?: JSONObject()
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        // Continuar
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(surface).border(1.dp, border, RoundedCornerShape(26.dp))
            .clickable(role = Role.Button, onClickLabel = "Abrir o player") { action("resumido-player", "") }.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Cover(now?.optString("id").orEmpty(), 96, 18, chip)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                PlText(if (now != null) "CONTINUAR" else "COMEÇAR", muted, 11, FontWeight.Bold)
                PlText(now?.optString("title").orEmpty().ifBlank { "Escolha uma música" }, text, 20, title = true)
                PlText(now?.optString("artist").orEmpty().ifBlank { "Toque para tocar a última que você ouviu" }, muted, 14, FontWeight.Normal, lines = 2)
            }
            val playing = now?.optBoolean("playing") == true
            Box(Modifier.size(52.dp).clip(CircleShape).background(brand).clickable(role = Role.Button, onClickLabel = if (playing) "Pausar" else "Reproduzir") { action("resumido-resume", "") }
                .semantics { contentDescription = if (playing) "Pausar" else "Reproduzir" }, contentAlignment = Alignment.Center) {
                SettingsGlyph(if (playing) "pause" else "player", onBrand, 20.dp, 2.6f)
            }
        }
        // Quatro entradas
        val tiles = listOf(
            Triple("favorites", "Favoritas", counts.optInt("favorites").let { "$it ${if (it == 1) "música" else "músicas"}" }),
            Triple("playlists", "Playlists", counts.optInt("playlists").let { "$it ${if (it == 1) "playlist" else "playlists"}" }),
            Triple("pastas", "Pastas", "No aparelho"),
            Triple("albums", "Álbuns", counts.optInt("albums").let { "$it ${if (it == 1) "álbum" else "álbuns"}" }))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (row in tiles.chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for ((id, name, sub) in row) Row(Modifier.weight(1f).height(72.dp).clip(RoundedCornerShape(20.dp)).background(surface).border(1.dp, border, RoundedCornerShape(20.dp))
                    .clickable(role = Role.Button, onClickLabel = name) { action("resumido-$id", "") }.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(chip), contentAlignment = Alignment.Center) {
                        SettingsGlyph(when (id) { "favorites" -> "heart"; "playlists" -> "list"; "pastas" -> "pastas"; else -> "disc" }, brand, 18.dp)
                    }
                    Column { PlText(name, text, 15, FontWeight.Bold); PlText(sub, muted, 12, FontWeight.Normal) }
                }
            }
        }
        // Tocadas agora há pouco
        val recent = data.optJSONArray("recent")
        if (recent != null && recent.length() > 0) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            PlText("Tocadas agora há pouco", text, 22, title = true, modifier = Modifier.padding(bottom = 6.dp).semantics { heading() })
            for (i in 0 until recent.length()) {
                val t = recent.optJSONObject(i) ?: continue
                Row(Modifier.fillMaxWidth().height(60.dp).clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClickLabel = "Tocar ${t.optString("title")}") { action("resumido-recent", t.optString("id")) },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Cover(t.optString("id"), 48, 12, chip)
                    Column(Modifier.weight(1f)) { PlText(t.optString("title"), text, 15); PlText(t.optString("artist"), muted, 13, FontWeight.Normal) }
                }
            }
        }
    }
}

@Composable private fun Cover(id: String, size: Int, radius: Int, fallback: Color) {
    val context = LocalContext.current
    val art = if (MainActivity.validId(id)) rememberPreparedTrackArt(context, JSONObject().put("id", id), size * 3).art?.image else null
    Box(Modifier.size(size.dp).clip(RoundedCornerShape(radius.dp)).background(fallback)) {
        if (art != null) Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}
