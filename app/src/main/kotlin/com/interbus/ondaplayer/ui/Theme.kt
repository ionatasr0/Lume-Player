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
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.addOutline
import com.interbus.ondaplayer.R
import com.interbus.ondaplayer.data.AppearanceConfig
import com.interbus.ondaplayer.data.BlurLevel
import com.interbus.ondaplayer.data.LightMode
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.data.ThemeChoice
import com.interbus.ondaplayer.data.ACCENT_DEFAULT
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import kotlinx.coroutines.flow.combine

/** Cores de cada tema. O verde de destaque (preenchimentos) é o mesmo em todos. */
internal class Palette(
    val bg: Color, val surface: Color, val surface2: Color, val surface3: Color,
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
    /** Cor de preenchimento do destaque (botões, chaves, barra de progresso) e o texto sobre ela. */
    val accent: Color = Color(0xFFC9F27A),
    val accentInk: Color = Color(0xFF121A04),
    /** Tema Retrô: troca as fontes (Shrikhand nos títulos, Space Mono no resto). */
    val retro: Boolean = false,
    /** Temas Glass: superfícies translúcidas, luzes no fundo e a lágrima nas peças em destaque. */
    val glass: Boolean = false,
    /** Cor sólida para diálogos e menus (no Glass a [surface] é translúcida). */
    val solid: Color? = null,
    /** Aba ativa, pílula das abas (no Glass ganha um vidro próprio). */
    val on: Color? = null,
)

private val palettes = mapOf(
    ThemeChoice.Amoled to Palette(Color(0xFF000000), Color(0xFF0F0F0E), Color(0xFF181816), Color(0xFF21211E)),
    ThemeChoice.Claro to Palette(
        bg = Color(0xFFF6F5F0), surface = Color(0xFFFFFFFF), surface2 = Color(0xFFEDECE6), surface3 = Color(0xFFE0DFD8),
        light = true,
        text = Color(0xFF151513), soft = Color(0xFF45443F), muted = Color(0xFF6A6963), faint = Color(0xFF9B9A92),
        line = Color(0x1A000000), accentOnBg = Color(0xFF4E7F12), float = Color(0xF7FFFFFF),
    ),
    // Retrô: branco café, espresso no texto e ferrugem no destaque (contraste do texto ≥ 4,5:1 no fundo).
    ThemeChoice.Retro to Palette(
        bg = Color(0xFFEFE4D0), surface = Color(0xFFF6EEDD), surface2 = Color(0xFFE3D3B8), surface3 = Color(0xFFD5C2A2),
        light = true,
        text = Color(0xFF3A2A1F), soft = Color(0xFF5A4433), muted = Color(0xFF6B5645), faint = Color(0xFF8A7560),
        line = Color(0x333A2A1F), accentOnBg = Color(0xFFA8431F), float = Color(0xF2F6EEDD),
        accent = Color(0xFFA8431F), accentInk = Color(0xFFEFE4D0), retro = true,
    ),
)

/** Como o app se desenha agora (Ajustes › Aparência e Bateria). Estado do Compose: mudou, redesenha. */
object OndaLook {
    var theme by mutableStateOf(ThemeChoice.Amoled)
    /** Cor de destaque escolhida (Preto e Claro). */
    var accent by mutableStateOf(Color(ACCENT_DEFAULT))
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
        accent = Color(a.accent)
        blur = a.blur
        animationsOn = a.animations
        lightMode = mode
    }
}

/** Tinta sobre a cor de destaque: escura nas cores claras, branca nas escuras. */
internal fun accentInkFor(accent: Color): Color =
    if (accent == Color(ACCENT_DEFAULT)) Color(0xFF121A04)
    else if (accent.luminance() > 0.35f) Color(0xFF141414) else Color.White

/** Destaque usado como texto ou ícone sobre o fundo: no tema claro escurece para dar leitura. */
internal fun accentOnBgFor(accent: Color, p: Palette): Color =
    if (accent == Color(ACCENT_DEFAULT)) p.accentOnBg
    else if (p.light) lerp(accent, Color.Black, 0.5f) else accent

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
    val Accent: Color get() = if (p.retro) p.accent else OndaLook.accent
    val AccentInk: Color get() = if (p.retro) p.accentInk else accentInkFor(OndaLook.accent)
    val AccentOnBg: Color get() = if (p.retro) p.accentOnBg else accentOnBgFor(OndaLook.accent, p)
    val Float: Color get() = p.float
    val isLight: Boolean get() = p.light
    val isRetro: Boolean get() = p.retro
    val isGlass: Boolean get() = p.glass
    /** Superfície opaca (diálogos e menus do Material). Igual à [Surface] fora do Glass. */
    val Solid: Color get() = p.solid ?: p.surface
    /** Fundo da aba ativa. */
    val On: Color get() = p.on ?: p.surface2
}

/**
 * Fundo das telas. No Glass, duas luzes suaves (verde e azul) por baixo do vidro: são só degradês
 * radiais pintados uma vez, sem blur de verdade, para não pesar na bateria.
 */
fun androidx.compose.ui.Modifier.ondaBackground(): androidx.compose.ui.Modifier {
    val bg = OndaColors.Bg
    if (!OndaColors.isGlass) return this.then(androidx.compose.ui.Modifier.background(bg))
    val light = OndaColors.isLight
    val a = if (light) 0.30f else 0.50f
    val green = Color(0xFF2D8A66).copy(alpha = a)
    val blue = Color(0xFF1F6F8A).copy(alpha = a * 0.9f)
    return this.drawBehind {
        drawRect(bg)
        val r1 = size.minDimension * 0.75f
        drawCircle(
            androidx.compose.ui.graphics.Brush.radialGradient(listOf(green, Color.Transparent), center = androidx.compose.ui.geometry.Offset(size.width * 1.02f, size.height * 0.34f), radius = r1),
            radius = r1, center = androidx.compose.ui.geometry.Offset(size.width * 1.02f, size.height * 0.34f),
        )
        val r2 = size.minDimension * 0.85f
        drawCircle(
            androidx.compose.ui.graphics.Brush.radialGradient(listOf(blue, Color.Transparent), center = androidx.compose.ui.geometry.Offset(-size.width * 0.05f, size.height * 0.78f), radius = r2),
            radius = r2, center = androidx.compose.ui.geometry.Offset(-size.width * 0.05f, size.height * 0.78f),
        )
    }
}

/**
 * Aro de vidro do Glass: uma borda de luz forte no alto que some para baixo e um brilho bem leve
 * no topo. Vai em todo cartão, botão, chip e barra do Glass; fora do Glass não faz nada.
 */
fun androidx.compose.ui.Modifier.glassRim(
    shape: androidx.compose.ui.graphics.Shape,
    on: Boolean = OndaColors.isGlass,
    light: Boolean = OndaColors.isLight,
): androidx.compose.ui.Modifier {
    if (!on) return this
    return this.drawWithCache {
        val path = androidx.compose.ui.graphics.Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
        val rim = androidx.compose.ui.graphics.Brush.verticalGradient(
            0f to Color.White.copy(alpha = if (light) 0.95f else 0.32f),
            0.45f to Color.White.copy(alpha = if (light) 0.35f else 0.06f),
            1f to (if (light) Color.Black.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.10f)),
        )
        val sheen = androidx.compose.ui.graphics.Brush.verticalGradient(
            0f to Color.White.copy(alpha = if (light) 0.45f else 0.07f),
            0.35f to Color.Transparent,
        )
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx())
        onDrawWithContent {
            drawContent()
            clipPath(path) { drawRect(sheen) }
            drawPath(path, rim, style = stroke)
        }
    }
}

/**
 * A "lágrima" do Glass: um brilho curvo no alto à esquerda e uma borda de luz por dentro, como
 * uma gota de vidro. Só vale no Glass (e só onde é chamada: aba ativa, miniplayer e botão play).
 */
fun androidx.compose.ui.Modifier.lagrima(
    shape: androidx.compose.ui.graphics.Shape,
    on: Boolean = OndaColors.isGlass,
    light: Boolean = OndaColors.isLight,
): androidx.compose.ui.Modifier {
    if (!on) return this
    return this.drawWithCache {
        val path = androidx.compose.ui.graphics.Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
        val spot = androidx.compose.ui.geometry.Offset(size.width * 0.28f, size.height * 0.10f)
        val hi = androidx.compose.ui.graphics.Brush.radialGradient(
            listOf(Color.White.copy(alpha = if (light) 0.75f else 0.30f), Color.Transparent),
            center = spot, radius = size.maxDimension * 0.55f,
        )
        val rim = androidx.compose.ui.graphics.Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = if (light) 0.95f else 0.45f),
                Color.White.copy(alpha = if (light) 0.25f else 0.06f),
                (if (light) Color.Black.copy(alpha = 0.10f) else Color(0xFFC9F27A).copy(alpha = 0.22f)),
            ),
        )
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx())
        onDrawWithContent {
            // O brilho fica por baixo do conteúdo: capa, ícones e texto por cima não ficam "lavados".
            clipPath(path) { drawRect(hi) }
            drawContent()
            drawPath(path, rim, style = stroke)
        }
    }
}

/**
 * Cores do player, das letras e da fila. Escuras por cima da capa em todos os temas, menos no
 * Retrô: lá o player também é de papel café, com tinta espresso e destaque ferrugem.
 */
object DarkColors {
    private val retro: Boolean get() = OndaLook.theme == ThemeChoice.Retro
    private val p: Palette get() = palettes.getValue(if (retro) ThemeChoice.Retro else ThemeChoice.Amoled)
    val Bg: Color get() = p.bg
    val Surface: Color get() = p.surface
    val Surface2: Color get() = p.surface2
    val Surface3: Color get() = p.surface3
    val Line: Color get() = p.line
    val Text: Color get() = p.text
    val Soft: Color get() = p.soft
    val Muted: Color get() = p.muted
    val Faint: Color get() = p.faint
    val Accent: Color get() = if (retro) p.accent else OndaLook.accent
    val AccentInk: Color get() = if (retro) p.accentInk else accentInkFor(OndaLook.accent)
    val AccentOnBg: Color get() = if (retro) p.accentOnBg else accentOnBgFor(OndaLook.accent, p)
    val Float: Color get() = p.float
    val isLight: Boolean get() = p.light
}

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

@OptIn(ExperimentalTextApi::class)
private fun outfit(w: Int) = Font(
    R.font.outfit, FontWeight(w),
    variationSettings = FontVariation.Settings(FontVariation.weight(w)),
)

@OptIn(ExperimentalTextApi::class)
private fun unbounded(w: Int) = Font(
    R.font.unbounded, FontWeight(w),
    variationSettings = FontVariation.Settings(FontVariation.weight(w)),
)

/** Retrô: títulos em Shrikhand (só tem o peso normal) e o resto em Space Mono. Baixadas pelo CI. */
val Shrikhand = FontFamily(Font(R.font.shrikhand, FontWeight.Normal))
val SpaceMono = FontFamily(
    Font(R.font.space_mono_regular, FontWeight.Normal),
    Font(R.font.space_mono_bold, FontWeight.Bold),
)

val Inter = FontFamily(inter(400), inter(500), inter(600), inter(700))

/** Fonte nova do Lume: redonda, geométrica e simpática. Nomes, botões, títulos menores e números. */
val Outfit = FontFamily(outfit(400), outfit(500), outfit(600), outfit(700), outfit(800))

@OptIn(ExperimentalTextApi::class)
private fun fredoka(w: Int) = Font(
    R.font.fredoka, FontWeight(w),
    variationSettings = FontVariation.Settings(FontVariation.weight(w)),
)

/** Gordinha e redonda: títulos e letras (LRC). */
val Fredoka = FontFamily(fredoka(400), fredoka(500), fredoka(600), fredoka(700))

/** Só nos títulos de página: larga e cheia de personalidade, combina com o "lume.". */
val Unbounded = FontFamily(unbounded(600), unbounded(700), unbounded(800))

/** Títulos: logo, nome das telas, nome da música no player e as letras. Tem um quê torto, de revista. */
val Bricolage = FontFamily(bricolage(600), bricolage(700), bricolage(800))

/** Nomes nas listas, botões e números. Redonda e firme. */
val Sora = FontFamily(sora(500), sora(600), sora(700), sora(800))

/**
 * Três fontes, cada uma com um papel (fora do Retrô):
 * Unbounded nos títulos de página, Outfit nos nomes, botões, títulos menores e números, Inter no texto pequeno.
 */
class TypeSet internal constructor(c: Palette) {
    // No Retrô: Shrikhand (só tem um peso, sem negrito falso) e Space Mono. Nos demais, como sempre.
    private val title = if (c.retro) Shrikhand else Fredoka
    private val display = if (c.retro) Shrikhand else Fredoka
    private val name = if (c.retro) SpaceMono else Outfit
    private val small = if (c.retro) SpaceMono else Inter
    private val titleWeight = if (c.retro) FontWeight.Normal else FontWeight.Bold
    private val titleSpacing = if (c.retro) 0.em else (-0.01).em
    private val k = if (c.retro) 0.84f else 1f // Shrikhand é larga: títulos um pouco menores
    private val synth = if (c.retro) FontSynthesis.None else FontSynthesis.All

    val Display = TextStyle(
        fontFamily = display, fontWeight = if (c.retro) titleWeight else FontWeight.Bold, fontSynthesis = synth,
        fontSize = if (c.retro) (36 * k).sp else 30.sp, letterSpacing = if (c.retro) titleSpacing else (-0.01).em,
        lineHeight = if (c.retro) (40 * k).sp else 34.sp, color = c.text,
    )
    /** Título de toda página (Faixas, Álbuns, Pastas, Ajustes, Labs…): um tamanho só, mude aqui. */
    val PageTitle = Display
    val Hero = TextStyle(fontFamily = title, fontWeight = titleWeight, fontSynthesis = synth, fontSize = (38 * k).sp, letterSpacing = titleSpacing, lineHeight = (42 * k).sp, color = c.text)
    val Title = TextStyle(fontFamily = title, fontWeight = titleWeight, fontSynthesis = synth, fontSize = (23 * k).sp, letterSpacing = if (c.retro) 0.em else (-0.02).em, color = c.text)
    val CardTitle = TextStyle(fontFamily = name, fontWeight = FontWeight.Bold, fontSynthesis = synth, fontSize = if (c.retro) 15.sp else 16.sp, letterSpacing = if (c.retro) 0.em else (-0.01).em, color = c.text)
    val Body = TextStyle(fontFamily = name, fontWeight = if (c.retro) FontWeight.Bold else FontWeight.SemiBold, fontSynthesis = synth, fontSize = if (c.retro) 13.5.sp else 14.5.sp, letterSpacing = if (c.retro) 0.em else (-0.005).em, color = c.text)
    val Small = TextStyle(fontFamily = small, fontWeight = FontWeight.Normal, fontSynthesis = synth, fontSize = if (c.retro) 12.sp else 13.sp, color = c.muted)
    val Tiny = TextStyle(fontFamily = small, fontWeight = FontWeight.Normal, fontSynthesis = synth, fontSize = if (c.retro) 11.sp else 12.sp, color = c.muted)
    val Label = TextStyle(fontFamily = small, fontWeight = if (c.retro) FontWeight.Bold else FontWeight.SemiBold, fontSynthesis = synth, fontSize = if (c.retro) 11.sp else 12.sp, letterSpacing = 0.14.em, color = c.muted)
    val Button = TextStyle(fontFamily = name, fontWeight = FontWeight.Bold, fontSynthesis = synth, fontSize = if (c.retro) 13.sp else 14.sp, color = c.text)

    /** Números que mudam (tempo, contagens): algarismos de mesma largura, para não ficarem pulando. */
    val Numbers = TextStyle(fontFamily = name, fontWeight = FontWeight.Medium, fontSynthesis = synth, fontSize = if (c.retro) 11.sp else 12.sp, fontFeatureSettings = "tnum", color = c.muted)
}

object OndaType {
    private val cache = HashMap<ThemeChoice, TypeSet>()
    private val cur: TypeSet get() = OndaLook.theme.let { t -> cache.getOrPut(t) { TypeSet(palettes.getValue(t)) } }
    val Display: TextStyle get() = cur.Display
    val PageTitle: TextStyle get() = cur.PageTitle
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
private val darkPlayerType by lazy { TypeSet(palettes.getValue(ThemeChoice.Amoled)) }
private val retroPlayerType by lazy { TypeSet(palettes.getValue(ThemeChoice.Retro)) }

/** Tipografia sempre escura (texto claro), para cabeçalhos por cima de capas. */
val DarkType: TypeSet get() = darkPlayerType

/** Tipografia do player: clara por cima da capa; no Retrô, Shrikhand e Space Mono em espresso. */
val PlayerType: TypeSet get() = if (OndaLook.theme == ThemeChoice.Retro) retroPlayerType else darkPlayerType

/**
 * Tinta do player para tons translúcidos: branca por cima da capa escura, espresso no papel do
 * Retrô. [veil] é o fundo de botões e seletores (preto translúcido ou papel torrado).
 */
object PlayerInk {
    val retro: Boolean get() = OndaLook.theme == ThemeChoice.Retro
    fun on(alpha: Float): Color = (if (retro) Color(0xFF3A2A1F) else Color.White).copy(alpha = alpha)
    fun veil(alpha: Float): Color = if (retro) Color(0xFFE3D3B8) else Color.Black.copy(alpha = alpha)
    /** Fundo inteiro do player. */
    val bg: Color get() = PlayerTint.base
}

/**
 * Degradê do player, tirado do tema ativo: [top] tinge o alto da tela e [base] é o fundo.
 * Nos temas escuros vai por cima da capa desfocada; no Retrô, é o próprio papel.
 */
object PlayerTint {
    val top: Color get() = when (OndaLook.theme) {
        ThemeChoice.Amoled -> Color(0xFF1E211E)
        ThemeChoice.Claro -> Color(0xFF4A4A44)
        ThemeChoice.Retro -> Color(0xFFD9C49F)
    }
    val base: Color get() = when (OndaLook.theme) {
        ThemeChoice.Amoled -> Color(0xFF000000)
        ThemeChoice.Claro -> Color(0xFF121211)
        ThemeChoice.Retro -> Color(0xFFEFE4D0)
    }
}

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
            onPrimary = if (OndaColors.isRetro) OndaColors.AccentInk else Color.White,
            secondary = OndaColors.AccentOnBg,
            background = OndaColors.Bg,
            onBackground = OndaColors.Text,
            surface = OndaColors.Solid,
            onSurface = OndaColors.Text,
            surfaceVariant = OndaColors.Surface2,
            onSurfaceVariant = OndaColors.Soft,
            surfaceContainer = OndaColors.Solid,
            surfaceContainerHigh = OndaColors.Solid,
            surfaceContainerLow = OndaColors.Solid,
            outline = OndaColors.Line,
        ) else darkColorScheme(
            primary = OndaColors.Accent,
            onPrimary = OndaColors.AccentInk,
            secondary = OndaColors.Accent,
            background = OndaColors.Bg,
            onBackground = OndaColors.Text,
            surface = OndaColors.Solid,
            onSurface = OndaColors.Text,
            surfaceVariant = OndaColors.Surface2,
            onSurfaceVariant = OndaColors.Soft,
            surfaceContainer = OndaColors.Solid,
            surfaceContainerHigh = OndaColors.Solid,
            surfaceContainerLow = OndaColors.Solid,
            outline = OndaColors.Line,
        )
    MaterialTheme(
        colorScheme = scheme,
        content = content,
    )
}

/** Cor de fundo e de cartão de um tema, para os cartões de escolha em Ajustes › Aparência. */
internal fun themeSwatch(t: ThemeChoice): Pair<Color, Color> = palettes.getValue(t).let { it.bg to it.surface2 }

/** Cor do destaque de um tema, para o ponto do cartão de escolha em Ajustes › Aparência. */
internal fun themeAccent(t: ThemeChoice): Color = palettes.getValue(t).accent
