package com.interbus.ondaplayer.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.interbus.ondaplayer.R
import com.interbus.ondaplayer.data.AppearanceConfig
import com.interbus.ondaplayer.data.BlurLevel
import com.interbus.ondaplayer.data.LightMode
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.data.ThemeChoice
import kotlinx.coroutines.flow.combine

/** Cores de cada tema. O verde de destaque (preenchimentos) é o mesmo em todos. */
internal class Palette(
    val bg: Color, val surface: Color, val surface2: Color, val surface3: Color, val glass: Color, val dock: Color,
    val light: Boolean = false,
    val text: Color = Color(0xFFF4F3EE),
    val soft: Color = Color(0xFFB9B8B0),
    val muted: Color = Color(0xFF9C9B94),
    val faint: Color = Color(0xFF6E6D67),
    val line: Color = Color(0x14FFFFFF),
    /** Verde usado como texto/ícone sobre o fundo (no claro, mais escuro para dar leitura). */
    val accentOnBg: Color = Color(0xFFC9F27A),
    /** Cartão flutuante (miniplayer). */
    val float: Color = Color(0xF21C1C1B),
)

private val palettes = mapOf(
    ThemeChoice.Grafite to Palette(Color(0xFF0B0B0A), Color(0xFF161614), Color(0xFF1F1F1C), Color(0xFF262623), Color(0xEB18181A), Color(0xFF0F0F0E)),
    ThemeChoice.Amoled to Palette(Color(0xFF000000), Color(0xFF0F0F0E), Color(0xFF181816), Color(0xFF21211E), Color(0xEB111112), Color(0xFF070707)),
    ThemeChoice.Lodo to Palette(Color(0xFF10160D), Color(0xFF192214), Color(0xFF212C1B), Color(0xFF293522), Color(0xEB19221A), Color(0xFF141C11)),
    ThemeChoice.Claro to Palette(
        bg = Color(0xFFF6F5F0), surface = Color(0xFFFFFFFF), surface2 = Color(0xFFEDECE6), surface3 = Color(0xFFE0DFD8),
        glass = Color(0xEBFFFFFF), dock = Color(0xFFFFFFFF), light = true,
        text = Color(0xFF151513), soft = Color(0xFF45443F), muted = Color(0xFF6A6963), faint = Color(0xFF9B9A92),
        line = Color(0x1A000000), accentOnBg = Color(0xFF4E7F12), float = Color(0xF7FFFFFF),
    ),
)

/** Como o app se desenha agora (Ajustes › Aparência e Bateria). Estado do Compose: mudou, redesenha. */
object OndaLook {
    var theme by mutableStateOf(ThemeChoice.Grafite)
    var blur by mutableStateOf(BlurLevel.Medio)
    var animationsOn by mutableStateOf(true)
    var lightMode by mutableStateOf(LightMode.Auto)
    /** Economia de bateria do Android ligada. */
    var powerSave by mutableStateOf(false)

    /** Modo leve valendo agora. */
    val light: Boolean get() = lightMode == LightMode.Always || (lightMode == LightMode.Auto && powerSave)
    val animations: Boolean get() = animationsOn && !light

    fun sync(a: AppearanceConfig, mode: LightMode) {
        theme = a.theme
        blur = a.blur
        animationsOn = a.animations
        lightMode = mode
    }
}

object OndaColors {
    private val p: Palette get() = palettes.getValue(OndaLook.theme)
    val Bg: Color get() = p.bg
    val Surface: Color get() = p.surface
    val Surface2: Color get() = p.surface2
    val Surface3: Color get() = p.surface3
    val Line: Color get() = p.line
    val Text: Color get() = p.text
    val Soft: Color get() = p.soft
    val Muted: Color get() = p.muted
    val Faint: Color get() = p.faint
    val Accent = Color(0xFFC9F27A)
    val AccentInk = Color(0xFF121A04)
    val AccentOnBg: Color get() = p.accentOnBg
    val Glass: Color get() = p.glass
    /** Base fixa (abas): um tom acima do fundo. */
    val Dock: Color get() = p.dock
    val Float: Color get() = p.float
    val isLight: Boolean get() = p.light
}

/** Player, letras e fila: sempre escuros, porque o fundo é a própria capa desfocada. */
object DarkColors {
    private val p: Palette = palettes.getValue(ThemeChoice.Grafite)
    val Bg: Color get() = p.bg
    val Surface: Color get() = p.surface
    val Surface2: Color get() = p.surface2
    val Surface3: Color get() = p.surface3
    val Line: Color get() = p.line
    val Text: Color get() = p.text
    val Soft: Color get() = p.soft
    val Muted: Color get() = p.muted
    val Faint: Color get() = p.faint
    val Accent = Color(0xFFC9F27A)
    val AccentInk = Color(0xFF121A04)
    val AccentOnBg: Color get() = p.accentOnBg
    val Glass: Color get() = p.glass
    /** Base fixa (abas): um tom acima do fundo. */
    val Dock: Color get() = p.dock
    val Float: Color get() = p.float
    val isLight: Boolean get() = p.light
}

@OptIn(ExperimentalTextApi::class)
private fun interTight(w: Int) = Font(
    R.font.inter_tight, FontWeight(w),
    variationSettings = FontVariation.Settings(FontVariation.weight(w)),
)

@OptIn(ExperimentalTextApi::class)
private fun inter(w: Int) = Font(
    R.font.inter, FontWeight(w),
    variationSettings = FontVariation.Settings(FontVariation.weight(w)),
)

@OptIn(ExperimentalTextApi::class)
private fun bricolage(w: Int) = Font(
    R.font.bricolage_grotesque, FontWeight(w),
    variationSettings = FontVariation.Settings(FontVariation.weight(w)),
)

@OptIn(ExperimentalTextApi::class)
private fun sora(w: Int) = Font(
    R.font.sora, FontWeight(w),
    variationSettings = FontVariation.Settings(FontVariation.weight(w)),
)

val InterTight = FontFamily(interTight(500), interTight(600), interTight(700))
val Inter = FontFamily(inter(400), inter(500), inter(600), inter(700))

/** Títulos: logo, nome das telas, nome da música no player e as letras. Tem um quê torto, de revista. */
val Bricolage = FontFamily(bricolage(600), bricolage(700), bricolage(800))

/** Nomes nas listas, botões e números. Redonda e firme. */
val Sora = FontFamily(sora(500), sora(600), sora(700), sora(800))

/**
 * Três fontes, cada uma com um papel:
 * Bricolage Grotesque nos títulos, Sora nos nomes, botões e números, Inter no texto pequeno.
 */
class TypeSet internal constructor(c: Palette) {
    val Display = TextStyle(fontFamily = Bricolage, fontWeight = FontWeight.ExtraBold, fontSize = 36.sp, letterSpacing = (-0.03).em, lineHeight = 40.sp, color = c.text)
    val Hero = TextStyle(fontFamily = Bricolage, fontWeight = FontWeight.ExtraBold, fontSize = 38.sp, letterSpacing = (-0.03).em, lineHeight = 42.sp, color = c.text)
    val Title = TextStyle(fontFamily = Bricolage, fontWeight = FontWeight.ExtraBold, fontSize = 23.sp, letterSpacing = (-0.02).em, color = c.text)
    val CardTitle = TextStyle(fontFamily = Sora, fontWeight = FontWeight.Bold, fontSize = 16.sp, letterSpacing = (-0.01).em, color = c.text)
    val Body = TextStyle(fontFamily = Sora, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp, letterSpacing = (-0.005).em, color = c.text)
    val Small = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 13.sp, color = c.muted)
    val Tiny = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 12.sp, color = c.muted)
    val Label = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, letterSpacing = 0.14.em, color = c.muted)
    val Button = TextStyle(fontFamily = Sora, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = c.text)

    /** Números que mudam (tempo, contagens): algarismos de mesma largura, para não ficarem pulando. */
    val Numbers = TextStyle(fontFamily = Sora, fontWeight = FontWeight.Medium, fontSize = 12.sp, fontFeatureSettings = "tnum", color = c.muted)
}

object OndaType {
    private val cache = HashMap<ThemeChoice, TypeSet>()
    private val cur: TypeSet get() = OndaLook.theme.let { t -> cache.getOrPut(t) { TypeSet(palettes.getValue(t)) } }
    val Display: TextStyle get() = cur.Display
    val Hero: TextStyle get() = cur.Hero
    val Title: TextStyle get() = cur.Title
    val CardTitle: TextStyle get() = cur.CardTitle
    val Body: TextStyle get() = cur.Body
    val Small: TextStyle get() = cur.Small
    val Tiny: TextStyle get() = cur.Tiny
    val Label: TextStyle get() = cur.Label
    val Button: TextStyle get() = cur.Button
    val Numbers: TextStyle get() = cur.Numbers
}

/** Os mesmos estilos, com as cores do tema escuro (player, letras, fila). */
val PlayerType = TypeSet(palettes.getValue(ThemeChoice.Grafite))

@Composable
fun OndaTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        combine(OndaSettings.appearance, OndaSettings.lightMode) { a, m -> a to m }.collect { (a, m) -> OndaLook.sync(a, m) }
    }
    DisposableEffect(context) {
        val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        OndaLook.powerSave = power?.isPowerSaveMode == true
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                OndaLook.powerSave = power?.isPowerSaveMode == true
            }
        }
        val filter = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        // Aviso do próprio sistema: no Android 13+ basta marcar como não exportado.
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            else context.registerReceiver(receiver, filter)
        }
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    val scheme = if (OndaColors.isLight) androidx.compose.material3.lightColorScheme(
            primary = OndaColors.AccentOnBg,
            onPrimary = Color.White,
            secondary = OndaColors.AccentOnBg,
            background = OndaColors.Bg,
            onBackground = OndaColors.Text,
            surface = OndaColors.Surface,
            onSurface = OndaColors.Text,
            surfaceVariant = OndaColors.Surface2,
            onSurfaceVariant = OndaColors.Soft,
            surfaceContainer = OndaColors.Surface,
            surfaceContainerHigh = OndaColors.Surface2,
            surfaceContainerLow = OndaColors.Surface,
            outline = OndaColors.Line,
        ) else darkColorScheme(
            primary = OndaColors.Accent,
            onPrimary = OndaColors.AccentInk,
            secondary = OndaColors.Accent,
            background = OndaColors.Bg,
            onBackground = OndaColors.Text,
            surface = OndaColors.Surface,
            onSurface = OndaColors.Text,
            surfaceVariant = OndaColors.Surface2,
            onSurfaceVariant = OndaColors.Soft,
            surfaceContainer = OndaColors.Surface,
            surfaceContainerHigh = OndaColors.Surface2,
            surfaceContainerLow = OndaColors.Surface,
            outline = OndaColors.Line,
        )
    MaterialTheme(
        colorScheme = scheme,
        content = content,
    )
}

/** Cor de fundo e de cartão de um tema, para os cartões de escolha em Ajustes › Aparência. */
internal fun themeSwatch(t: ThemeChoice): Pair<Color, Color> = palettes.getValue(t).let { it.bg to it.surface2 }
