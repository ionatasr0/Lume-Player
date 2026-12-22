package com.interbus.ondaplayer.ui

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.interbus.ondaplayer.data.LabsConfig
import com.interbus.ondaplayer.data.NormalizeMode
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.data.PlaybackConfig
import com.interbus.ondaplayer.data.Track
import com.interbus.ondaplayer.data.lossless
import com.interbus.ondaplayer.engine.EngineStatus
import com.interbus.ondaplayer.engine.OndaEngine
import com.interbus.ondaplayer.engine.WmaNative
import com.interbus.ondaplayer.playback.OutputRoute
import com.interbus.ondaplayer.playback.Playback
import com.interbus.ondaplayer.playback.ReplayGain
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Ícones do caminho do som, no mesmo traço do [OndaIcons]. */
internal object SoundIcons {
    private fun icon(name: String, vararg paths: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            paths.forEach { d ->
                addPath(
                    pathData = addPathNodes(d),
                    stroke = SolidColor(Color.White),
                    strokeLineWidth = 1.8f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()

    val Headphones = icon("headphones", "M4,15 v-3 a8,8 0 0 1 16,0 v3", "M4,14 h3 v6 H4 Z", "M17,14 h3 v6 h-3 Z")
    val Speaker = icon("speaker", "M4,9.5 h3.5 l4.5,-4 v13 l-4.5,-4 H4 Z", "M15.5,9 a4.2,4.2 0 0 1 0,6", "M18,6.5 a7.8,7.8 0 0 1 0,11")
    val File = icon("file", "M6,3 h8 l4,4 v14 H6 Z", "M14,3 v4 h4")
    val Chip = icon("chip", "M7,7 h10 v10 H7 Z", "M10,3 v4", "M14,3 v4", "M10,17 v4", "M14,17 v4", "M3,10 h4", "M3,14 h4", "M17,10 h4", "M17,14 h4")
}

// ───────────────────────── O que se sabe do arquivo ─────────────────────────

/**
 * Faixa que já saiu do motor. Logo depois de pular (ou com a música pausada) o [OndaEngine] ainda
 * guarda os números da faixa anterior: eles só valem para a atual quando o [id] é o dela.
 */
internal object HeardTrack {
    var id by mutableStateOf<Long?>(null)
    var watched = false
}

/** Marca a faixa como aberta pelo motor assim que a posição anda. Uma vez por faixa, depois para. */
@Composable
internal fun WatchHeardTrack(trackId: Long?, isPlaying: Boolean) {
    // Com o player fechado ninguém confere: a faixa pode mudar e os números deixam de ser dela.
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { HeardTrack.id = null } }
    LaunchedWhileStarted(trackId, isPlaying) {
        val first = !HeardTrack.watched
        HeardTrack.watched = true
        if (trackId == null || HeardTrack.id == trackId) return@LaunchedWhileStarted
        HeardTrack.id = null
        if (!isPlaying) {
            // Player aberto pela primeira vez com a música pausada no meio: os números já são dela.
            if (first && Playback.position() > 0L && OndaEngine.status.value.active) HeardTrack.id = trackId
            return@LaunchedWhileStarted
        }
        var last = Playback.position()
        while (true) {
            delay(60)
            val p = Playback.position()
            if (p > last) break
            last = p
        }
        // O relógio do player publica os números em até 40 ms.
        delay(100)
        HeardTrack.id = trackId
    }
}

/** O arquivo em palavras. Campo nulo é o que ninguém confirmou: não aparece na tela. */
internal data class SoundFile(
    val label: String,
    /** "16 bits, 44,1 kHz" ou "44,1 kHz". */
    val numbers: String?,
    val lossless: Boolean?,
    /** Nome que o motor deu; nulo antes de ele abrir a faixa. */
    val codec: String?,
    val bits: Int,
    val rate: Int,
) {
    /** Linha de baixo no player. */
    val detail: String?
        get() = when (lossless) {
            true -> numbers ?: "Sem perdas"
            false -> if (numbers != null) "Comprimido, $numbers" else "Com compressão"
            null -> numbers
        }

    /** Tudo numa frase: "FLAC, 16 bits, 44,1 kHz". */
    val line: String
        get() = listOfNotNull(
            label,
            numbers ?: when (lossless) { true -> "sem perdas"; false -> "com compressão"; null -> null },
        ).joinToString(", ")

    /** Versão curta, para quando o nome do fone é comprido: "FLAC 16/44,1". */
    val shortLine: String
        get() = if (lossless != false && bits > 0 && rate > 0 && numbers != null) "$label $bits/${khzText(rate).removeSuffix(" kHz")}" else line

    /** O motor entrega em 16 bits ou float: até 24 bits inteiros (ou 32 em float) passam sem arredondar. */
    val exact: Boolean
        get() = lossless == true && codec != null && (bits in 1..24 || (codec == "WAV float" && bits == 32))
}

private val lossyFormats = setOf("MP3", "AAC", "OGG", "WMA", "OPUS")

private fun khzText(rate: Int): String =
    "%.3f".format(rate / 1000f).replace('.', ',').trimEnd('0').trimEnd(',') + " kHz"

/** [engine] só pode vir quando os números são desta faixa (ver [HeardTrack]). */
internal fun soundFileOf(track: Track, engine: EngineStatus?): SoundFile {
    if (engine == null || !engine.active || engine.sampleRate <= 0) {
        // Um M4A pode ser AAC ou ALAC: antes de abrir, não dá para dizer se tem compressão.
        val m4a = track.format == "AAC" && (track.mimeType.contains("mp4") || track.mimeType.contains("m4a"))
        return SoundFile(
            label = if (m4a) "M4A" else track.format.ifBlank { "Áudio" },
            numbers = null,
            lossless = when {
                m4a -> null
                track.lossless -> true
                track.format in lossyFormats -> false
                else -> null
            },
            codec = null, bits = 0, rate = 0,
        )
    }
    val codec = engine.codec
    val bits = engine.bitsPerSample
    val rate = engine.sampleRate
    val lossless: Boolean? = when (codec) {
        "FLAC", "ALAC", "APE", "WMA Lossless", "WAV float" -> true
        // WAV de 8 bits pode ser de telefonia (comprimido): o motor não diz qual é.
        "WAV" -> if (bits > 8) true else null
        else -> false
    }
    // A taxa do motor é a do arquivo, menos no Opus (sempre abre em 48 kHz) e no HE-AAC, avisado ou
    // não no cabeçalho (o motor abre só a base, na metade da taxa).
    val rateKnown = codec != "Opus" && codec != "HE-AAC" && !(codec == "AAC" && rate <= 24000)
    val numbers = listOfNotNull(
        if (lossless != false && bits > 0) "$bits bits" else null,
        if (rateKnown) khzText(rate) else null,
    ).joinToString(", ").ifEmpty { null }
    val label = when {
        codec == "WAV float" -> "WAV"
        codec.startsWith("MP3") -> "MP3"
        codec.startsWith("WMA v") -> "WMA"
        codec == "Vorbis" -> "OGG"
        else -> codec
    }
    return SoundFile(label, numbers, lossless, codec, bits, rate)
}

@Composable
internal fun rememberSoundFile(track: Track): SoundFile {
    val engine by OndaEngine.status.collectAsState()
    val heard = HeardTrack.id == track.id
    return remember(track, engine, heard) { soundFileOf(track, if (heard) engine else null) }
}

// ───────────────────────── Saída ─────────────────────────

internal val OutputRoute.Route.title: String
    get() = if (kind == OutputRoute.Kind.Speaker) "Alto-falante" else name

/** Marcas que vêm na frente do nome do fone ("HUAWEI FreeBuds SE 5 MAX"): na linha do player, só o modelo. */
private val headphoneBrands = setOf("huawei", "samsung", "xiaomi", "redmi", "sony", "motorola", "philips", "edifier", "soundcore", "lenovo", "realme", "oppo", "baseus")

/** Nome curto da saída para a linha do player. O nome inteiro continua no Caminho do som. */
internal val OutputRoute.Route.shortTitle: String
    get() {
        val full = title
        if (full.length <= 18) return full
        val first = full.substringBefore(' ')
        val rest = full.substringAfter(' ', "").trim()
        return if (first.lowercase() in headphoneBrands && rest.length >= 4) rest else full
    }

internal val OutputRoute.Route.kindText: String
    get() = when (kind) {
        OutputRoute.Kind.Bluetooth -> "Bluetooth"
        OutputRoute.Kind.Wired -> "Com fio"
        OutputRoute.Kind.Usb -> "USB"
        OutputRoute.Kind.Speaker -> "Do celular"
    }

internal val OutputRoute.Route.icon: ImageVector
    get() = if (kind == OutputRoute.Kind.Speaker) SoundIcons.Speaker else SoundIcons.Headphones

private fun outputText(route: OutputRoute.Route, wanted: Boolean, bitPerfect: Boolean): String {
    if (bitPerfect) return "Bit perfect confirmado: o Android entrega o som sem converter."
    val base = if (route.kind == OutputRoute.Kind.Bluetooth) "Comprimido para viajar sem fio."
        else "O Android pode converter a taxa no caminho até aqui."
    if (!wanted) return base
    return base + " " + when {
        Build.VERSION.SDK_INT < 34 -> "O bit perfect está ligado, mas precisa do Android 14 ou mais novo."
        route.kind == OutputRoute.Kind.Usb -> "O bit perfect está ligado, mas o Android não confirmou neste aparelho USB."
        else -> "O bit perfect está ligado, mas só funciona com DAC ou fone USB."
    }
}

// ───────────────────────── Ajustes ligados ─────────────────────────

/** O que muda o som agora. [gain]: volume da normalização (1 = não mexe). Com bit perfect, nada vale. */
private fun activeAdjustments(c: LabsConfig, play: PlaybackConfig, gain: Float, bitPerfect: Boolean): List<String> = buildList {
    if (bitPerfect) return@buildList
    if (c.proEq) add(if (c.hpMine.isNotBlank()) "Perfil do fone (32 bandas)" else "Equalizador de 32 bandas")
    else if (c.eqEnabled && c.gains.any { it != 0f }) add("Equalizador (${c.preset})")
    if (c.eqEnabled && c.bass > 0) add("Graves reforçados")
    if (c.toneBass != 0 || c.toneTreble != 0) add("Tom")
    // Nightcore manda na velocidade; senão vale o slowed.
    if (c.funMode == 1) add("Nightcore, 1,25×")
    else if (c.slowed && c.slowSpeed < 100) add("Slowed, ${"%.2f".format(c.slowSpeed.coerceAtLeast(50) / 100f).replace('.', ',')}×")
    when (c.funMode) { 2 -> add("Festa ao lado"); 3 -> add("Imersivo") }
    if (c.reverb > 0) add("Reverb")
    if (c.echo > 0) add("Eco")
    if (c.surround) add("Surround 8D")
    if (c.chorus > 0) add("Chorus")
    if (c.exciter > 0) add("Brilho")
    if (c.deEsser > 0) add("Menos \"S\"")
    when (c.vintage) { 1 -> add("Vinil"); 2 -> add("Fita cassete"); 3 -> add("Rádio AM") }
    if (c.crossfeed > 0) add("Crossfeed")
    if (c.width != 100) add(if (c.width == 0) "Mono" else "Largura do som")
    if (c.karaoke) add("Karaokê")
    if (c.night > 0) add("Volume noturno")
    if (gain < 0.999f) add("Normalização de volume")
    if (play.fadeIn) add("Fade de entrada")
    if (c.fadeOut) add("Fade de saída")
    if (c.skipSilence) add("Pular silêncios")
}

/** O que só o arquivo responde: quanto a normalização abaixa e quantos canais ele tem (0 = não deu para ler). */
private class FileCheck(val gain: Float, val channels: Int)

private suspend fun checkFile(context: Context, track: Track, mode: NormalizeMode): FileCheck = withContext(Dispatchers.IO) {
    val channels = runCatching {
        if (track.format == "APE" || track.format == "WMA") {
            WmaNative.meta(context.contentResolver, track.uri, track.sizeBytes)?.channels ?: 0
        } else {
            val ex = MediaExtractor()
            try {
                ex.setDataSource(context, track.uri, null)
                (0 until ex.trackCount).map { ex.getTrackFormat(it) }
                    .firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
                    ?.getInteger(MediaFormat.KEY_CHANNEL_COUNT) ?: 0
            } finally {
                ex.release()
            }
        }
    }.getOrDefault(0)
    FileCheck(ReplayGain.factor(context, track.uri, mode), channels)
}

// ───────────────────────── O aviso do topo ─────────────────────────

private class Verdict(val title: String, val text: String, val good: Boolean = false)

/** Um aviso só, o que mais pesa no som; os passos explicam o resto. */
private fun verdictOf(file: SoundFile, route: OutputRoute.Route, adjustments: List<String>, check: FileCheck?, bitPerfect: Boolean): Verdict = when {
    adjustments.isNotEmpty() -> Verdict("Seus ajustes mudam o som", "É de propósito. Desligue os ajustes se quiser ouvir como está no arquivo.")
    route.kind == OutputRoute.Kind.Bluetooth -> Verdict(
        "O Bluetooth comprime o som",
        "É normal e quase não se nota." + when (file.lossless) {
            true -> " Para ouvir o arquivo inteiro, use um fone com fio."
            false -> " O arquivo também já tem compressão."
            null -> ""
        },
    )
    file.lossless == false -> Verdict(
        "O arquivo já tem compressão",
        "Parte do som foi descartada quando ele foi criado, para ocupar menos espaço. Nenhum ajuste está mexendo no som.",
    )
    file.codec == null -> Verdict("Toque a música para conferir", "O caminho completo aparece depois que o Lume abre o arquivo.")
    check == null -> Verdict("Conferindo o arquivo", "Só um instante.")
    file.lossless == null -> Verdict("Nenhum ajuste mexe no som", "Só não dá para saber se este arquivo já veio com compressão.")
    check.channels > 2 -> Verdict("Som juntado em dois canais", "O arquivo tem ${check.channels} canais e o Lume toca em estéreo.")
    !file.exact -> Verdict("Quase igual ao arquivo", "O Lume trabalha com até 24 bits de precisão, e este arquivo tem ${file.bits}.")
    bitPerfect -> Verdict("Nada se perdeu até a saída", "A música sai do app igual ao arquivo original e segue sem conversão.", good = true)
    else -> Verdict("Nada se perdeu até aqui", "A música sai do app igual ao arquivo original.", good = true)
}

private fun fileText(file: SoundFile): String = when {
    file.lossless == false -> "Ocupa menos espaço, com parte do som descartada."
    file.lossless == null -> "O Lume não sabe dizer se este arquivo tem compressão."
    file.codec == null -> "Guarda o som inteiro, sem perdas."
    file.bits == 16 && file.rate == 44100 -> "A mesma qualidade de um CD."
    file.bits > 16 || (file.bits == 16 && file.rate > 44100) -> "Guarda mais detalhe que um CD, sem perdas."
    else -> "Guarda o som inteiro, sem perdas."
}

private fun decoderText(file: SoundFile, channels: Int): String = when {
    file.codec == null -> "Ainda não abriu esta faixa."
    channels > 2 -> "Abre o arquivo e junta os $channels canais em estéreo."
    file.codec == "HE-AAC" -> "Abre a parte principal do HE-AAC. Os agudos extras desse formato ficam de fora."
    file.lossless == false -> "Descomprime o ${file.label} para tocar."
    file.exact -> "Abre o arquivo sem mudar a taxa nem os bits."
    else -> "Abre o arquivo sem mudar a taxa."
}

// ───────────────────────── A folha ─────────────────────────

/** Caminho do som: do arquivo até a saída, em quatro passos. Voltar, arrastar ou tocar fora fecha. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoundPathSheet(track: Track, onOpenLabs: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val route by OutputRoute.route.collectAsState()
    val bitPerfect by OutputRoute.bitPerfectActive.collectAsState()
    val labs by OndaSettings.labs.collectAsState()
    val play by OndaSettings.playback.collectAsState()
    val file = rememberSoundFile(track)
    val check by produceState<FileCheck?>(null, track.id, play.normalize) {
        value = null
        value = checkFile(context.applicationContext, track, play.normalize)
    }
    val adjustments = remember(labs, play, check, bitPerfect) { activeAdjustments(labs, play, check?.gain ?: 1f, bitPerfect) }
    val verdict = remember(file, route, adjustments, check, bitPerfect) { verdictOf(file, route, adjustments, check, bitPerfect) }

    ModalBottomSheet(
        onDismissRequest = onDismiss, sheetState = sheet,
        shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp), containerColor = OndaColors.Bg,
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 24.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Caminho do som", style = OndaType.Title.copy(fontSize = 26.sp, color = OndaColors.Text), modifier = Modifier.weight(1f))
                IconAction(OndaIcons.Close, "Fechar", onDismiss, Modifier.offset(x = 10.dp))
            }
            Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Cover(track.albumId, Modifier.size(52.dp), OndaShapes.coverSmall, track.id)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(track.title, style = OndaType.Body.copy(color = OndaColors.Text), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(track.artist, style = OndaType.Small, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                }
            }
            Column(
                Modifier.padding(top = 20.dp, bottom = 24.dp).fillMaxWidth().clip(OndaShapes.control).background(OndaColors.Surface).padding(16.dp),
            ) {
                Text(verdict.title, style = OndaType.CardTitle.copy(color = if (verdict.good) OndaColors.AccentOnBg else OndaColors.Text))
                Text(verdict.text, style = OndaType.Small.copy(lineHeight = 20.sp), modifier = Modifier.padding(top = 4.dp))
            }

            PathStep(SoundIcons.File, "Arquivo", file.line, fileText(file))
            PathStep(SoundIcons.Chip, "Decodificador", "Motor Lume", decoderText(file, check?.channels ?: 0))
            PathStep(
                OndaIcons.Sliders, "Ajustes de som",
                when (adjustments.size) { 0 -> "Nenhum ligado"; 1 -> "1 ligado"; else -> "${adjustments.size} ligados" },
                when {
                    bitPerfect -> "O bit perfect deixa equalizador e efeitos de fora."
                    adjustments.isEmpty() -> "Equalizador e efeitos mudariam o som aqui."
                    else -> adjustments.joinToString(", ") + "."
                },
            ) {
                TextAction("Abrir o Labs", onOpenLabs, Modifier.offset(x = (-8).dp), color = OndaColors.AccentOnBg)
            }
            PathStep(route.icon, "Saída", route.name, outputText(route, play.bitPerfect, bitPerfect), last = true)
        }
    }
}

/** Um passo: ícone à esquerda, com um fio ligando ao próximo, e as três linhas de texto. */
@Composable
private fun PathStep(
    icon: ImageVector,
    label: String,
    value: String,
    desc: String,
    last: Boolean = false,
    action: (@Composable () -> Unit)? = null,
) {
    val line = OndaColors.Surface3
    Row(
        Modifier.fillMaxWidth()
            .drawBehind {
                if (!last) {
                    val top = 44.dp.toPx()
                    drawRect(line, Offset(21.dp.toPx(), top), Size(2.dp.toPx(), (size.height - top).coerceAtLeast(0f)))
                }
            },
    ) {
        Box(Modifier.size(44.dp).clip(OndaShapes.control).background(OndaColors.Surface), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(22.dp), tint = OndaColors.AccentOnBg)
        }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(label, style = OndaType.Tiny)
            Text(value, style = OndaType.Body.copy(color = OndaColors.Text), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            Text(desc, style = OndaType.Small.copy(lineHeight = 19.sp), modifier = Modifier.padding(top = 2.dp))
            action?.invoke()
            if (!last) Spacer(Modifier.height(if (action != null) 10.dp else 22.dp))
        }
    }
}
