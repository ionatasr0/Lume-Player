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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
            .putBoolean("playing", player.isPlaying)
            .apply()
        refresh(context)
    }

    /** Redesenha todos os widgets (ex.: o tema mudou). */
    fun refresh(context: Context) {
        val app = context.applicationContext
        scope.launch { runCatching { OndaWidget().updateAll(app) } }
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
        )
    }
}

/** Cores do widget: as do tema Retrô (papel café) ou as do Onda normal (preto e verde). */
private class WidgetColors(val retro: Boolean) {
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

class OndaWidget : GlanceAppWidget() {
    companion object {
        private val SMALL = DpSize(110.dp, 110.dp)
        private val WIDE = DpSize(250.dp, 60.dp)
        private val BIG = DpSize(250.dp, 140.dp)
    }

    override val sizeMode = SizeMode.Responsive(setOf(SMALL, WIDE, BIG))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        OndaSettings.init(context)
        val now = OndaWidgetBridge.read(context)
        val retro = OndaSettings.appearance.value.theme == ThemeChoice.Retro
        val cover = if (now.has) runCatching { ArtCache.load(context, now.albumId, now.trackId, false)?.asAndroidBitmap() }.getOrNull() else null
        provideContent { Content(now, cover, WidgetColors(retro)) }
    }

    @Composable
    private fun Content(now: WidgetNow, cover: Bitmap?, c: WidgetColors) {
        val size = LocalSize.current
        when {
            size.width < 200.dp -> Small(now, cover, c)
            size.height < 110.dp -> Wide(now, cover, c)
            else -> Big(now, cover, c)
        }
    }

    private val open get() = actionStartActivity<MainActivity>()
    private fun cmd(name: String) = actionRunCallback<OndaWidgetAction>(actionParametersOf(CmdKey to name))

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

    private fun title(now: WidgetNow) = if (now.has) now.title.ifBlank { "Sem título" } else "Nada tocando"
    private fun artist(now: WidgetNow) = if (now.has) now.artist else "Toque para abrir o Onda"
    private fun font(c: WidgetColors) = if (c.retro) FontFamily.Monospace else FontFamily.SansSerif

    /** 2×2: a capa inteira, com o play no canto. */
    @Composable
    private fun Small(now: WidgetNow, cover: Bitmap?, c: WidgetColors) {
        Box(GlanceModifier.fillMaxSize().cornerRadius(24.dp).background(c.bg).clickable(open), contentAlignment = Alignment.BottomEnd) {
            if (cover != null) {
                Image(ImageProvider(cover), null, GlanceModifier.fillMaxSize().cornerRadius(24.dp), contentScale = ContentScale.Crop)
            } else {
                Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Image(ImageProvider(WidgetIcons.get("wave", c.accent)), null, GlanceModifier.size(48.dp))
                }
            }
            Box(GlanceModifier.padding(10.dp)) { PlayButton(now.playing, c, 46.dp) }
        }
    }

    /** 4×1: capa, nome e os três botões numa faixa. */
    @Composable
    private fun Wide(now: WidgetNow, cover: Bitmap?, c: WidgetColors) {
        Row(
            GlanceModifier.fillMaxSize().cornerRadius(24.dp).background(c.bg).padding(8.dp).clickable(open),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CoverImage(cover, c, 46.dp, 14.dp)
            Spacer(GlanceModifier.width(10.dp))
            Column(GlanceModifier.defaultWeight()) {
                Text(title(now), maxLines = 1, style = TextStyle(color = ColorProvider(c.text), fontSize = 14.sp, fontWeight = FontWeight.Bold, fontFamily = font(c)))
                Text(artist(now), maxLines = 1, style = TextStyle(color = ColorProvider(c.muted), fontSize = 12.sp, fontFamily = font(c)))
            }
            IconButton("prev", "prev", c.text, 20.dp)
            PlayButton(now.playing, c, 42.dp)
            IconButton("next", "next", c.text, 20.dp)
        }
    }

    /** 4×2: capa e nome em cima, (visor LCD no Retrô) e os botões embaixo. */
    @Composable
    private fun Big(now: WidgetNow, cover: Bitmap?, c: WidgetColors) {
        Column(GlanceModifier.fillMaxSize().cornerRadius(26.dp).background(c.bg).padding(14.dp).clickable(open)) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                CoverImage(cover, c, 64.dp, 16.dp)
                Spacer(GlanceModifier.width(12.dp))
                Column(GlanceModifier.defaultWeight()) {
                    Text(
                        if (now.playing) "TOCANDO" else "ONDA",
                        style = TextStyle(color = ColorProvider(c.accent), fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = font(c)),
                    )
                    Text(title(now), maxLines = 1, style = TextStyle(color = ColorProvider(c.text), fontSize = 16.sp, fontWeight = FontWeight.Bold, fontFamily = if (c.retro) FontFamily.Serif else FontFamily.SansSerif))
                    Text(artist(now), maxLines = 1, style = TextStyle(color = ColorProvider(c.muted), fontSize = 12.sp, fontFamily = font(c)))
                }
            }
            Spacer(GlanceModifier.defaultWeight())
            if (c.retro) {
                Box(GlanceModifier.fillMaxWidth().cornerRadius(10.dp).background(c.lcd).padding(horizontal = 10.dp, vertical = 5.dp)) {
                    Text(
                        if (now.playing) "▂▃▅▇▆▄▃▅▇▅▃▂▃▅▆▄▂▃▅▇▆▄" else "▂▂▂▂▂▂▂▂▂▂▂▂▂▂▂▂▂▂▂▂▂▂",
                        maxLines = 1,
                        style = TextStyle(color = ColorProvider(c.amber), fontSize = 12.sp, fontFamily = FontFamily.Monospace),
                    )
                }
                Spacer(GlanceModifier.height(8.dp))
            }
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
                IconButton("prev", "prev", c.text, 24.dp)
                Spacer(GlanceModifier.width(18.dp))
                PlayButton(now.playing, c, 52.dp)
                Spacer(GlanceModifier.width(18.dp))
                IconButton("next", "next", c.text, 24.dp)
            }
        }
    }
}

class OndaWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = OndaWidget()
}
