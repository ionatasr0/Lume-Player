package com.interbus.ondaplayer.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.media3.common.Player
import com.interbus.ondaplayer.MainActivity
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.data.ThemeChoice
import com.interbus.ondaplayer.playback.Playback
import com.interbus.ondaplayer.playback.PlaybackService
import com.interbus.ondaplayer.ui.ArtCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** O que o widget mostra. Guardado num arquivo pequeno para sobreviver ao app fechado. */
internal data class WidgetNow(
    val has: Boolean,
    val title: String,
    val artist: String,
    val albumId: Long,
    val trackId: Long,
    val playing: Boolean,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
)

internal data class WidgetStats(
    val plays: Int,
    val topTitle: String,
    val topArtist: String,
    val topPlays: Int,
    val favorites: Int,
    val library: Int,
)

/** Ponte entre o player e o widget: o serviço chama [push] quando a música ou o play/pause mudam. */
object OndaWidgetBridge {
    private const val PREFS = "onda_widget"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun push(context: Context, player: Player) {
        val item = player.currentMediaItem
        val md = item?.mediaMetadata
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("has", item != null)
            .putString("title", md?.title?.toString().orEmpty())
            .putString("artist", md?.artist?.toString().orEmpty())
            .putLong("album", md?.extras?.getLong(Playback.EXTRA_ALBUM) ?: 0L)
            .putLong("track", item?.mediaId?.toLongOrNull() ?: 0L)
            .putBoolean("playing", player.isPlaying || (player.playWhenReady && player.playbackState == Player.STATE_BUFFERING))
            .putLong("pos", player.currentPosition.coerceAtLeast(0L))
            .putLong("dur", player.duration.takeIf { it > 0 } ?: 0L)
            .apply()
        bump()
        val app = context.applicationContext
        scope.launch {
            listOf(OndaMiniWidget(), OndaPlayerWidget(), OndaCoverWidget(), OndaLyricsWidget()).forEach { w -> runCatching { w.updateAll(app) } }
        }
        follow(context, player)
    }

    /**
     * Sobe a cada gravação. Os widgets observam isto DENTRO do provideContent: o Glance mantém a
     * sessão viva enquanto chegam atualizações, e o que foi lido fora da composição ficava congelado
     * (era por isso que letra, play/pause e capa paravam no primeiro valor).
     */
    private val _version = MutableStateFlow(0L)
    internal val version: StateFlow<Long> get() = _version
    private fun bump() { _version.value = _version.value + 1 }

    /** Redesenha todos os widgets (ex.: o tema mudou). */
    fun refresh(context: Context) {
        bump()
        val app = context.applicationContext
        scope.launch {
            allWidgets().forEach { w -> runCatching { w.updateAll(app) } }
        }
    }

    private fun allWidgets(): List<GlanceAppWidget> = listOf(
        OndaMiniWidget(), OndaPlayerWidget(), OndaCoverWidget(), OndaLyricsWidget(),
        OndaShortcutsWidget(), OndaShuffleWidget(), OndaStatsWidget(),
    )

    /** Resumo para o "Seu Lume" e o "Aleatório"; o app grava quando a biblioteca ou as contagens mudam. */
    fun saveStats(context: Context, totalPlays: Int, topTitle: String, topArtist: String, topPlays: Int, favorites: Int, library: Int) {
        val app = context.applicationContext
        val p = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val sig = "$totalPlays|$topTitle|$topPlays|$favorites|$library"
        if (p.getString("stats_sig", null) == sig) return
        p.edit().putString("stats_sig", sig).putInt("plays", totalPlays).putString("top_title", topTitle).putString("top_artist", topArtist)
            .putInt("top_plays", topPlays).putInt("favs", favorites).putInt("lib", library).apply()
        bump()
        scope.launch {
            runCatching { OndaStatsWidget().updateAll(app) }
            runCatching { OndaShuffleWidget().updateAll(app) }
        }
    }

    internal fun readStats(context: Context): WidgetStats {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return WidgetStats(
            p.getInt("plays", 0), p.getString("top_title", "").orEmpty(), p.getString("top_artist", "").orEmpty(),
            p.getInt("top_plays", 0), p.getInt("favs", 0), p.getInt("lib", 0),
        )
    }

    internal fun readLyric(context: Context): Pair<String, String> {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return p.getString("lyric_now", "").orEmpty() to p.getString("lyric_next", "").orEmpty()
    }

    private var followJob: kotlinx.coroutines.Job? = null

    /** Para o acompanhamento (o serviço chama ao ser destruído). */
    internal fun stopFollowingLyrics() {
        followJob?.cancel()
        followJob = null
    }

    internal fun followLyrics(context: Context, player: Player) = follow(context, player)

    /**
     * Enquanto toca: anda com o tempo (a cada segundo, se houver widget de player ou de letra) e
     * com a linha da letra. O laço lê o estado de verdade a cada volta, só para quando a música
     * para mesmo e dorme até o que muda primeiro (próxima linha ou próximo segundo), sem acordar à toa.
     */
    @OptIn(UnstableApi::class)
    private fun follow(context: Context, player: Player) {
        followJob?.cancel()
        val app = context.applicationContext
        val trackId = player.currentMediaItem?.mediaId?.toLongOrNull()
        val speed = player.playbackParameters.speed.coerceAtLeast(0.1f)
        val skipSilence = (player as? androidx.media3.exoplayer.ExoPlayer)?.skipSilenceEnabled == true
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        fun save(now: String, next: String) = prefs.edit().putString("lyric_now", now).putString("lyric_next", next).apply()
        followJob = scope.launch {
            val manager = androidx.glance.appwidget.GlanceAppWidgetManager(app)
            suspend fun has(k: Class<out GlanceAppWidget>) = runCatching { manager.getGlanceIds(k) }.getOrDefault(emptyList()).isNotEmpty()
            val wantLyrics = has(OndaLyricsWidget::class.java)
            val wantTime = has(OndaPlayerWidget::class.java) || wantLyrics
            if (!wantLyrics && !wantTime) return@launch

            var lines: List<com.interbus.ondaplayer.lyrics.LyricLine> = emptyList()
            if (wantLyrics) {
                if (trackId == null) {
                    save("", "")
                } else {
                    save("", "") // não mostra a letra da música anterior enquanto a nova carrega
                    com.interbus.ondaplayer.lyrics.LyricsRepository.init(app)
                    val track = (com.interbus.ondaplayer.data.LibraryRepository.state.value as? com.interbus.ondaplayer.data.LibraryState.Ready)?.library?.byId?.get(trackId)
                    val lyrics = com.interbus.ondaplayer.lyrics.LyricsRepository.peek(trackId)
                        ?: track?.let { runCatching { com.interbus.ondaplayer.lyrics.LyricsRepository.load(app, it) }.getOrNull() }
                    lines = lyrics?.synced.orEmpty().filter { it.text.isNotBlank() }
                    if (lines.isEmpty()) {
                        val first = lyrics?.plain?.lineSequence()?.firstOrNull { it.isNotBlank() }.orEmpty()
                        save(if (first.isNotEmpty()) first else "Sem letra para esta música", "")
                    }
                }
                bump()
                runCatching { OndaLyricsWidget().updateAll(app) }
            }

            var lastLine = -2
            var lastSecond = -1L
            while (true) {
                val (pos, dur, active) = withContext(Dispatchers.Main) {
                    Triple(
                        player.currentPosition.coerceAtLeast(0L),
                        player.duration.takeIf { it > 0 } ?: 0L,
                        player.isPlaying || (player.playWhenReady && player.playbackState == Player.STATE_BUFFERING),
                    )
                }
                var lyricChanged = false
                if (lines.isNotEmpty()) {
                    val i = lines.indexOfLast { it.timeMs <= pos }
                    if (i != lastLine) {
                        lastLine = i
                        if (i < 0) save("♪", lines.first().text) else save(lines[i].text, lines.getOrNull(i + 1)?.text.orEmpty())
                        lyricChanged = true
                    }
                }
                val second = pos / 1000
                val timeChanged = wantTime && second != lastSecond
                if (timeChanged) {
                    lastSecond = second
                    prefs.edit().putLong("pos", pos).putLong("dur", dur).putBoolean("playing", active).apply()
                }
                if (lyricChanged || timeChanged) {
                    bump()
                    if (wantLyrics) runCatching { OndaLyricsWidget().updateAll(app) }
                    if (timeChanged) runCatching { OndaPlayerWidget().updateAll(app) }
                }
                if (!active) break
                // Dorme só até o que muda primeiro: a próxima linha da letra ou o próximo segundo.
                val untilLine = lines.getOrNull(lastLine + 1)?.let { ((it.timeMs - pos) / speed).toLong() }
                val untilSecond = if (wantTime) ((1000 - pos % 1000) / speed).toLong() else null
                val wait = listOfNotNull(untilLine, untilSecond).minOrNull() ?: break
                // O sink pode adiantar o relógio em silêncio antes de publicar a descontinuidade.
                kotlinx.coroutines.delay((if (skipSilence) minOf(wait, 500) else wait).coerceAtLeast(16))
            }
        }
    }

    internal fun read(context: Context): WidgetNow {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return WidgetNow(
            has = p.getBoolean("has", false),
            title = p.getString("title", "").orEmpty(),
            artist = p.getString("artist", "").orEmpty(),
            albumId = p.getLong("album", 0L),
            trackId = p.getLong("track", 0L),
            playing = p.getBoolean("playing", false),
            positionMs = p.getLong("pos", 0L),
            durationMs = p.getLong("dur", 0L),
        )
    }
}

/** Cores do widget: as do tema Retrô (papel café) ou as do Onda normal (preto e verde). */
internal class WidgetColors(val retro: Boolean) {
    val bg = if (retro) Color(0xFFEFE4D0) else Color(0xFF121212)
    val text = if (retro) Color(0xFF3A2A1F) else Color(0xFFF4F2EC)
    val muted = if (retro) Color(0xFF6B5645) else Color(0xFFA3A39C)
    val accent = if (retro) Color(0xFFA8431F) else Color(0xFFC8F37A)
    val ink = if (retro) Color(0xFFEFE4D0) else Color(0xFF121A04)
    val lcd = Color(0xFF2C1F17)
    val amber = Color(0xFFF2B84B)
    val surface = if (retro) Color(0xFFE3D3B8) else Color(0xFF1F1F1F)
}

/** Ícones desenhados em bitmap (o widget não usa os vetores do Compose). */
private object WidgetIcons {
    private val cache = HashMap<String, Bitmap>()

    fun get(kind: String, color: Color, px: Int = 96): Bitmap = synchronized(cache) {
        cache.getOrPut("$kind-${color.toArgb()}-$px") { draw(kind, color.toArgb(), px) }
    }

    private fun draw(kind: String, c: Int, px: Int): Bitmap {
        val b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val cv = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c; style = Paint.Style.FILL }
        val s = px / 24f
        fun tri(x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float) {
            cv.drawPath(Path().apply { moveTo(x0 * s, y0 * s); lineTo(x1 * s, y1 * s); lineTo(x2 * s, y2 * s); close() }, p)
        }
        fun bar(l: Float, t: Float, r: Float, bt: Float) = cv.drawRoundRect(RectF(l * s, t * s, r * s, bt * s), s, s, p)
        when (kind) {
            "play" -> tri(7f, 4.5f, 20f, 12f, 7f, 19.5f)
            "pause" -> { bar(6f, 5f, 10f, 19f); bar(14f, 5f, 18f, 19f) }
            "next" -> { tri(5f, 5f, 16f, 12f, 5f, 19f); bar(16.5f, 5f, 19.5f, 19f) }
            "prev" -> { tri(19f, 5f, 8f, 12f, 19f, 19f); bar(4.5f, 5f, 7.5f, 19f) }
            "heart" -> cv.drawPath(Path().apply {
                moveTo(12f * s, 20f * s)
                cubicTo(4f * s, 14.5f * s, 2.5f * s, 11f * s, 2.5f * s, 8.5f * s)
                cubicTo(2.5f * s, 5.5f * s, 4.8f * s, 3.5f * s, 7.4f * s, 3.5f * s)
                cubicTo(9.3f * s, 3.5f * s, 11f * s, 4.6f * s, 12f * s, 6.2f * s)
                cubicTo(13f * s, 4.6f * s, 14.7f * s, 3.5f * s, 16.6f * s, 3.5f * s)
                cubicTo(19.2f * s, 3.5f * s, 21.5f * s, 5.5f * s, 21.5f * s, 8.5f * s)
                cubicTo(21.5f * s, 11f * s, 20f * s, 14.5f * s, 12f * s, 20f * s)
                close()
            }, p)
            "list" -> { bar(3f, 5f, 21f, 7.4f); bar(3f, 10.8f, 21f, 13.2f); bar(3f, 16.6f, 14f, 19f) }
            "search", "shuffle" -> {
                p.style = Paint.Style.STROKE; p.strokeWidth = 2.4f * s; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
                if (kind == "search") {
                    cv.drawCircle(10.5f * s, 10.5f * s, 6.5f * s, p)
                    cv.drawLine(15.5f * s, 15.5f * s, 20.5f * s, 20.5f * s, p)
                } else {
                    cv.drawPath(Path().apply { moveTo(3f * s, 7f * s); lineTo(7f * s, 7f * s); cubicTo(12f * s, 7f * s, 12f * s, 17f * s, 17f * s, 17f * s); lineTo(20f * s, 17f * s) }, p)
                    cv.drawPath(Path().apply { moveTo(3f * s, 17f * s); lineTo(7f * s, 17f * s); cubicTo(12f * s, 17f * s, 12f * s, 7f * s, 17f * s, 7f * s); lineTo(20f * s, 7f * s) }, p)
                    cv.drawPath(Path().apply { moveTo(17.5f * s, 4f * s); lineTo(20.5f * s, 7f * s); lineTo(17.5f * s, 10f * s) }, p)
                    cv.drawPath(Path().apply { moveTo(17.5f * s, 14f * s); lineTo(20.5f * s, 17f * s); lineTo(17.5f * s, 20f * s) }, p)
                }
            }
            "wave" -> {
                p.style = Paint.Style.STROKE; p.strokeWidth = 2.2f * s; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
                val pts = listOf(2f to 12f, 6f to 12f, 8.5f to 6f, 12f to 18f, 15f to 7f, 17.5f to 14f, 19f to 12f, 22f to 12f)
                cv.drawPath(Path().apply { moveTo(pts[0].first * s, pts[0].second * s); pts.drop(1).forEach { (x, y) -> lineTo(x * s, y * s) } }, p)
            }
        }
        return b
    }
}


private val CmdKey = ActionParameters.Key<String>("onda.cmd")

/** Botões do widget: comandam o player direto quando o serviço está vivo. */
@OptIn(UnstableApi::class)
class OndaWidgetAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val cmd = parameters[CmdKey] ?: return
        val exo = PlaybackService.exo
        if (exo != null) {
            withContext(Dispatchers.Main) {
                when (cmd) {
                    "toggle" -> if (exo.isPlaying) exo.pause() else {
                        if (exo.playbackState == Player.STATE_IDLE) exo.prepare()
                        exo.play()
                    }
                    "next" -> exo.seekToNext()
                    "prev" -> exo.seekToPrevious()
                }
            }
        } else {
            // App fechado: pede ao sistema para retomar a última fila (botão de mídia).
            val code = when (cmd) {
                "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
                "prev" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
                else -> KeyEvent.KEYCODE_MEDIA_PLAY
            }
            runCatching {
                context.sendBroadcast(
                    Intent(Intent.ACTION_MEDIA_BUTTON)
                        .setClass(context, androidx.media3.session.MediaButtonReceiver::class.java)
                        .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, code)),
                )
            }
        }
    }
}

/** Tudo o que um widget pode precisar, lido uma vez por atualização. */
internal class WidgetData(
    val now: WidgetNow,
    val cover: Bitmap?,
    val c: WidgetColors,
    val stats: WidgetStats,
    val lyricNow: String,
    val lyricNext: String,
)

/** Base dos widgets do Lume; cada modelo da lista do Android é uma subclasse. */
abstract class OndaBaseWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        OndaSettings.init(context)
        var coverKey = Long.MIN_VALUE to Long.MIN_VALUE
        var coverBmp: Bitmap? = null
        suspend fun load(): WidgetData {
            val now = OndaWidgetBridge.read(context)
            val retro = OndaSettings.appearance.value.theme == ThemeChoice.Retro
            // A capa só é decodificada de novo quando a música muda (o tempo atualiza toda hora).
            val key = (if (now.has) now.albumId else -1L) to now.trackId
            if (key != coverKey) {
                coverKey = key
                coverBmp = if (now.has) runCatching { ArtCache.load(context, now.albumId, now.trackId, false)?.asAndroidBitmap() }.getOrNull() else null
            }
            val (ln, lx) = OndaWidgetBridge.readLyric(context)
            return WidgetData(now, coverBmp, WidgetColors(retro), OndaWidgetBridge.readStats(context), ln, lx)
        }
        val first = load()
        provideContent {
            val version by OndaWidgetBridge.version.collectAsState()
            var data by remember { mutableStateOf(first) }
            LaunchedEffect(version) { data = load() }
            Body(data)
        }
    }

    @Composable
    internal abstract fun Body(d: WidgetData)
}

// ---------- pedaços comuns ----------

private fun cmd(name: String) = actionRunCallback<OndaWidgetAction>(actionParametersOf(CmdKey to name))

@Composable
private fun openApp(shortcut: String? = null) = androidx.glance.appwidget.action.actionStartActivity(
    Intent(androidx.glance.LocalContext.current, MainActivity::class.java).apply {
        if (shortcut != null) {
            putExtra(EXTRA_SHORTCUT, shortcut)
            data = android.net.Uri.parse("onda://atalho/$shortcut")
        }
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    },
)

/** Extra que os widgets mandam ao abrir o app: "shuffle", "favorites", "playlists", "search". */
const val EXTRA_SHORTCUT = "onda.shortcut"

private fun clock(ms: Long): String { val t = (ms / 1000).coerceAtLeast(0); return "%d:%02d".format(t / 60, t % 60) }
private fun fraction(now: WidgetNow) = if (now.durationMs > 0) (now.positionMs.toFloat() / now.durationMs).coerceIn(0f, 1f) else 0f

/** Tempo e barra: "1:23 ━━━━━━──── 3:45". */
@Composable
private fun TimeBar(now: WidgetNow, c: WidgetColors) {
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Txt(clock(now.positionMs), c.muted, 10, family = font(c))
        Spacer(GlanceModifier.width(8.dp))
        LinearProgressIndicator(
            progress = fraction(now),
            modifier = GlanceModifier.defaultWeight().height(4.dp).cornerRadius(2.dp),
            color = ColorProvider(c.accent),
            backgroundColor = ColorProvider(c.surface),
        )
        Spacer(GlanceModifier.width(8.dp))
        Txt(if (now.durationMs > 0) clock(now.durationMs) else "--:--", c.muted, 10, family = font(c))
    }
}

private fun title(now: WidgetNow) = if (now.has) now.title.ifBlank { "Sem título" } else "Nada tocando"
private fun artist(now: WidgetNow) = if (now.has) now.artist else "Toque para abrir o Lume Player"
private fun font(c: WidgetColors) = if (c.retro) FontFamily.Monospace else FontFamily.SansSerif
private fun display(c: WidgetColors) = if (c.retro) FontFamily.Serif else FontFamily.SansSerif

@Composable
private fun CoverImage(cover: Bitmap?, c: WidgetColors, size: androidx.compose.ui.unit.Dp, radius: androidx.compose.ui.unit.Dp) {
    if (cover != null) {
        Image(ImageProvider(cover), null, GlanceModifier.size(size).cornerRadius(radius), contentScale = ContentScale.Crop)
    } else {
        Box(GlanceModifier.size(size).cornerRadius(radius).background(c.surface), contentAlignment = Alignment.Center) {
            Image(ImageProvider(WidgetIcons.get("wave", c.accent)), null, GlanceModifier.size(size * 0.45f))
        }
    }
}

@Composable
private fun IconButton(kind: String, action: String, tint: Color, size: androidx.compose.ui.unit.Dp) {
    Box(GlanceModifier.size(size + 12.dp).cornerRadius(size).clickable(cmd(action)), contentAlignment = Alignment.Center) {
        Image(ImageProvider(WidgetIcons.get(kind, tint)), if (kind == "next") "Próxima" else "Anterior", GlanceModifier.size(size))
    }
}

@Composable
private fun PlayButton(playing: Boolean, c: WidgetColors, size: androidx.compose.ui.unit.Dp) {
    Box(
        GlanceModifier.size(size).cornerRadius(size / 2).background(c.accent).clickable(cmd("toggle")),
        contentAlignment = Alignment.Center,
    ) {
        Image(ImageProvider(WidgetIcons.get(if (playing) "pause" else "play", c.ink)), if (playing) "Pausar" else "Tocar", GlanceModifier.size(size * 0.45f))
    }
}

@Composable
private fun Txt(text: String, color: Color, size: Int, bold: Boolean = false, family: FontFamily = FontFamily.SansSerif, lines: Int = 1, modifier: GlanceModifier = GlanceModifier) {
    Text(
        text, modifier, maxLines = lines,
        style = TextStyle(color = ColorProvider(color), fontSize = size.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, fontFamily = family),
    )
}

// ---------- os 7 modelos ----------

/** Mini (4×1): capa, nome e os três botões numa faixa. */
class OndaMiniWidget : OndaBaseWidget() {
    @Composable
    override fun Body(d: WidgetData) {
        val c = d.c
        Row(
            GlanceModifier.fillMaxSize().cornerRadius(24.dp).background(c.bg).padding(8.dp).clickable(openApp()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CoverImage(d.cover, c, 46.dp, 14.dp)
            Spacer(GlanceModifier.width(10.dp))
            Column(GlanceModifier.defaultWeight()) {
                Txt(title(d.now), c.text, 14, bold = true, family = font(c))
                Txt(artist(d.now), c.muted, 12, family = font(c))
            }
            IconButton("prev", "prev", c.text, 20.dp)
            PlayButton(d.now.playing, c, 42.dp)
            IconButton("next", "next", c.text, 20.dp)
        }
    }
}

/** Player (4×2): capa e nome em cima, visor LCD no Retrô e os botões embaixo. */
class OndaPlayerWidget : OndaBaseWidget() {
    @Composable
    override fun Body(d: WidgetData) {
        val c = d.c
        Column(GlanceModifier.fillMaxSize().cornerRadius(26.dp).background(c.bg).padding(14.dp).clickable(openApp())) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                CoverImage(d.cover, c, 64.dp, 16.dp)
                Spacer(GlanceModifier.width(12.dp))
                Column(GlanceModifier.defaultWeight()) {
                    Txt(if (d.now.playing) "TOCANDO" else "LUME PLAYER", c.accent, 10, bold = true, family = font(c))
                    Txt(title(d.now), c.text, 16, bold = true, family = display(c))
                    Txt(artist(d.now), c.muted, 12, family = font(c))
                }
            }
            Spacer(GlanceModifier.defaultWeight())
            if (c.retro) {
                // Visor LCD: a onda anda junto com o tempo e mostra o relógio da música.
                val wave = "▂▃▅▇▆▄▃▅▇▅▃▂▃▅▆▄▂▃▅▇▆▄"
                val shift = ((d.now.positionMs / 1000) % wave.length).toInt()
                val moving = if (d.now.playing) (wave.substring(shift) + wave.substring(0, shift)).take(14) else "▂".repeat(14)
                Box(GlanceModifier.fillMaxWidth().cornerRadius(10.dp).background(c.lcd).padding(horizontal = 10.dp, vertical = 5.dp)) {
                    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Txt(clock(d.now.positionMs), c.amber, 12, bold = true, family = FontFamily.Monospace)
                        Spacer(GlanceModifier.width(8.dp))
                        Txt(moving, c.amber, 12, family = FontFamily.Monospace, modifier = GlanceModifier.defaultWeight())
                        Txt(if (d.now.durationMs > 0) clock(d.now.durationMs) else "--:--", Color(0xFFD9C3A0), 12, family = FontFamily.Monospace)
                    }
                }
                Spacer(GlanceModifier.height(8.dp))
            } else if (d.now.has) {
                TimeBar(d.now, c)
                Spacer(GlanceModifier.height(8.dp))
            }
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
                IconButton("prev", "prev", c.text, 24.dp)
                Spacer(GlanceModifier.width(18.dp))
                PlayButton(d.now.playing, c, 52.dp)
                Spacer(GlanceModifier.width(18.dp))
                IconButton("next", "next", c.text, 24.dp)
            }
        }
    }
}

/** Capa (2×2): a capa inteira, com o play no canto. */
class OndaCoverWidget : OndaBaseWidget() {
    @Composable
    override fun Body(d: WidgetData) {
        val c = d.c
        Box(GlanceModifier.fillMaxSize().cornerRadius(24.dp).background(c.bg).clickable(openApp()), contentAlignment = Alignment.BottomEnd) {
            if (d.cover != null) {
                Image(ImageProvider(d.cover), null, GlanceModifier.fillMaxSize().cornerRadius(24.dp), contentScale = ContentScale.Crop)
            } else {
                Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Image(ImageProvider(WidgetIcons.get("wave", c.accent)), null, GlanceModifier.size(48.dp))
                }
            }
            Box(GlanceModifier.padding(10.dp)) { PlayButton(d.now.playing, c, 46.dp) }
        }
    }
}

/** Letras (4×2): a linha que está sendo cantada e a próxima. */
class OndaLyricsWidget : OndaBaseWidget() {
    @Composable
    override fun Body(d: WidgetData) {
        val c = d.c
        Column(GlanceModifier.fillMaxSize().cornerRadius(26.dp).background(c.bg).padding(14.dp).clickable(openApp())) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                CoverImage(d.cover, c, 36.dp, 10.dp)
                Spacer(GlanceModifier.width(10.dp))
                Column(GlanceModifier.defaultWeight()) {
                    Txt(title(d.now), c.text, 13, bold = true, family = font(c))
                    Txt(artist(d.now), c.muted, 11, family = font(c))
                }
                PlayButton(d.now.playing, c, 36.dp)
            }
            Spacer(GlanceModifier.defaultWeight())
            val line = when {
                !d.now.has -> "Toque uma música para ver a letra aqui"
                d.lyricNow.isNotBlank() -> d.lyricNow
                else -> "♪"
            }
            if (c.retro) {
                // Marca-texto âmbar por trás da linha atual.
                Box(GlanceModifier.cornerRadius(6.dp).background(c.amber).padding(horizontal = 6.dp, vertical = 2.dp)) {
                    Txt(line, c.text, 17, bold = true, family = font(c), lines = 2)
                }
            } else {
                Txt(line, c.text, 18, bold = true, lines = 2)
            }
            if (d.lyricNext.isNotBlank()) {
                Spacer(GlanceModifier.height(6.dp))
                Txt(d.lyricNext, c.muted, 14, family = font(c), lines = 1)
            }
            Spacer(GlanceModifier.defaultWeight())
            if (d.now.has) TimeBar(d.now, c)
        }
    }
}

/** Atalhos (4×2): aleatório, favoritas, playlists e busca, cada um abre o app no lugar certo. */
class OndaShortcutsWidget : OndaBaseWidget() {
    @Composable
    override fun Body(d: WidgetData) {
        val c = d.c
        Column(GlanceModifier.fillMaxSize().cornerRadius(26.dp).background(c.bg).padding(12.dp)) {
            Row(GlanceModifier.fillMaxWidth().padding(start = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(ImageProvider(WidgetIcons.get("wave", c.accent)), null, GlanceModifier.size(20.dp))
                Spacer(GlanceModifier.width(6.dp))
                Txt("lume.", c.text, 16, bold = true, family = display(c))
            }
            Row(GlanceModifier.fillMaxWidth().defaultWeight()) {
                Tile("shuffle", "Aleatório", "shuffle", c, true, GlanceModifier.defaultWeight())
                Spacer(GlanceModifier.width(8.dp))
                Tile("heart", "Favoritas", "favorites", c, false, GlanceModifier.defaultWeight())
            }
            Spacer(GlanceModifier.height(8.dp))
            Row(GlanceModifier.fillMaxWidth().defaultWeight()) {
                Tile("list", "Playlists", "playlists", c, false, GlanceModifier.defaultWeight())
                Spacer(GlanceModifier.width(8.dp))
                Tile("search", "Buscar", "search", c, false, GlanceModifier.defaultWeight())
            }
        }
    }

    @Composable
    private fun Tile(icon: String, label: String, shortcut: String, c: WidgetColors, strong: Boolean, modifier: GlanceModifier) {
        val bg = if (strong) c.accent else c.surface
        val fg = if (strong) c.ink else c.text
        Row(
            modifier.fillMaxHeight().cornerRadius(18.dp).background(bg).padding(horizontal = 12.dp).clickable(openApp(shortcut)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(ImageProvider(WidgetIcons.get(icon, fg)), null, GlanceModifier.size(20.dp))
            Spacer(GlanceModifier.width(8.dp))
            Txt(label, fg, 13, bold = true, family = font(c))
        }
    }
}

/** Aleatório (2×2): um botão grande que toca a biblioteca toda embaralhada. */
class OndaShuffleWidget : OndaBaseWidget() {
    @Composable
    override fun Body(d: WidgetData) {
        val c = d.c
        Column(
            GlanceModifier.fillMaxSize().cornerRadius(24.dp).background(c.accent).padding(14.dp).clickable(openApp("shuffle")),
        ) {
            Image(ImageProvider(WidgetIcons.get("shuffle", c.ink)), "Tocar aleatório", GlanceModifier.size(34.dp))
            Spacer(GlanceModifier.defaultWeight())
            Txt("Tocar", c.ink, 13, family = font(c))
            Txt("aleatório", c.ink, 18, bold = true, family = display(c))
            if (d.stats.library > 0) Txt(com.interbus.ondaplayer.ui.plural(d.stats.library, "música", "músicas"), c.ink, 11, family = font(c))
        }
    }
}

/** Seu Lume (2×2): quantas vezes você deu play e a música mais ouvida. */
class OndaStatsWidget : OndaBaseWidget() {
    @Composable
    override fun Body(d: WidgetData) {
        val c = d.c
        val s = d.stats
        Column(GlanceModifier.fillMaxSize().cornerRadius(24.dp).background(if (c.retro) c.lcd else c.bg).padding(14.dp).clickable(openApp())) {
            val label = if (c.retro) c.amber else c.accent
            val strong = if (c.retro) c.amber else c.text
            val soft = if (c.retro) Color(0xFFD9C3A0) else c.muted
            Txt("SEU LUME", label, 10, bold = true, family = font(c))
            Spacer(GlanceModifier.defaultWeight())
            Txt("%,d".format(s.plays).replace(',', '.'), strong, 28, bold = true, family = font(c))
            Txt(if (s.plays == 1) "play" else "plays", soft, 11, family = font(c))
            Spacer(GlanceModifier.height(8.dp))
            if (s.topTitle.isNotBlank()) {
                Txt("Mais ouvida", soft, 10, family = font(c))
                Txt(s.topTitle, strong, 13, bold = true, family = font(c))
            } else {
                Txt("Ouça umas músicas e volte aqui", soft, 11, family = font(c), lines = 2)
            }
        }
    }
}

// ---------- receptores (um por modelo na lista de widgets) ----------

/** Mantém o nome antigo: quem já tinha posto o widget de player não perde. */
class OndaWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = OndaPlayerWidget() }
class OndaMiniWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = OndaMiniWidget() }
class OndaCoverWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = OndaCoverWidget() }
class OndaLyricsWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = OndaLyricsWidget() }
class OndaShortcutsWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = OndaShortcutsWidget() }
class OndaShuffleWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = OndaShuffleWidget() }
class OndaStatsWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = OndaStatsWidget() }
