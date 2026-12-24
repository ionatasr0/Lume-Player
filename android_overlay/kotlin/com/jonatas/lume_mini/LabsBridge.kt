package com.jonatas.lume_mini

import android.content.Context
import android.os.Build
import com.interbus.ondaplayer.data.EqPresets
import com.interbus.ondaplayer.data.HeadphoneDb
import com.interbus.ondaplayer.data.HeadphoneFit
import com.interbus.ondaplayer.data.LabsConfig
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.data.SavedEq
import com.interbus.ondaplayer.engine.OndaFx
import io.flutter.plugin.common.BinaryMessenger
import io.flutter.plugin.common.EventChannel
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Os ajustes do Labs para a tela do Flutter. Quem aplica no som é o PlaybackService do Lume, que escuta o OndaSettings. */
class LabsBridge(private val context: Context, messenger: BinaryMessenger) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val calls = MethodChannel(messenger, "lume/labs")
    private val states = EventChannel(messenger, "lume/labs/state")
    private var watching: Job? = null

    init {
        calls.setMethodCallHandler(::handle)
        states.setStreamHandler(object : EventChannel.StreamHandler {
            override fun onListen(arguments: Any?, sink: EventChannel.EventSink) {
                watching?.cancel()
                // O que não muda vai uma vez só: os estilos, nas 10 e nas 32 bandas.
                sink.success(
                    mapOf(
                        "sdk" to Build.VERSION.SDK_INT,
                        "presets" to EqPresets.all.map { (name, gains) -> mapOf("name" to name, "gains" to numbers(gains), "pro" to numbers(proGainsFor(name, gains))) },
                    ),
                )
                watching = scope.launch {
                    launch {
                        combine(OndaSettings.labs, OndaSettings.playback) { _, _ -> now() }
                            .collect { sink.success(mapOf("labs" to it)) }
                    }
                    launch {
                        OndaSettings.eqLibrary.collect { sink.success(mapOf("saved" to mapOf("simple" to pack(it.simple), "pro" to pack(it.pro)))) }
                    }
                }
            }

            override fun onCancel(arguments: Any?) {
                watching?.cancel()
            }
        })
    }

    fun close() {
        calls.setMethodCallHandler(null)
        states.setStreamHandler(null)
        scope.cancel()
    }

    private fun handle(call: MethodCall, result: MethodChannel.Result) {
        when (call.method) {
            "set" -> {
                @Suppress("UNCHECKED_CAST")
                val changes = call.arguments as Map<String, Any?>
                OndaSettings.updateLabs { merge(it, changes) }
                (changes["bitPerfect"] as? Boolean)?.let { on -> OndaSettings.updatePlayback { it.copy(bitPerfect = on) } }
                result.success(now())
            }
            "library" -> {
                val simple = saved(call.argument("simple"), 10)
                val pro = saved(call.argument("pro"), OndaFx.PRO_BANDS)
                OndaSettings.updateEqLibrary { it.copy(simple = simple, pro = pro) }
                result.success(null)
            }
            "phones" -> scope.launch {
                val all = HeadphoneDb.load(context)
                val query = call.argument<String>("query").orEmpty()
                val found = withContext(Dispatchers.Default) { HeadphoneDb.search(all, query) }
                val typical = if (query.isBlank()) all.filter { it.typical } else emptyList()
                result.success((typical + found).map { mapOf("name" to it.name, "type" to it.type, "source" to it.source) })
            }
            // As contas do perfil do fone: o resultado vai para as 32 bandas do Modo Pro.
            "phone" -> scope.launch {
                val all = HeadphoneDb.load(context)
                val mine = call.argument<String>("mine")!!
                val target = call.argument<String>("target").orEmpty()
                val amount = call.argument<Int>("amount")!!
                val entry = HeadphoneDb.find(all, mine)
                if (entry != null) {
                    val gains = HeadphoneDb.gains(entry, HeadphoneDb.find(all, target), amount)
                    OndaSettings.updateLabs {
                        it.copy(hpMine = mine, hpTarget = target, hpAmount = amount, proEq = true, proGains = gains, proPreset = "", hpNeutral = LabsConfig.HP_NEUTRAL_JM1)
                    }
                }
                result.success(entry != null)
            }
            "copyToPro" -> {
                OndaSettings.updateLabs { c ->
                    c.copy(proGains = OndaFx.proFreqs.map { hz -> c.gainAt(hz.toFloat()).coerceIn(-EqPresets.MAX_DB, EqPresets.MAX_DB) }, proPreset = "")
                }
                result.success(null)
            }
            else -> result.notImplemented()
        }
    }

    private fun now() = pack(OndaSettings.labs.value) + ("bitPerfect" to OndaSettings.playback.value.bitPerfect)

    private fun numbers(gains: List<Float>) = DoubleArray(gains.size) { gains[it].toDouble() }

    private fun floats(value: Any?): List<Float>? = when (value) {
        is DoubleArray -> value.map { it.toFloat() }
        is List<*> -> value.map { (it as Number).toFloat() }
        else -> null
    }

    private fun pack(items: List<SavedEq>) = items.map { mapOf("name" to it.name, "gains" to numbers(it.gains)) }

    private fun saved(items: List<Map<String, Any?>>?, bands: Int): List<SavedEq> =
        items.orEmpty().map { SavedEq(it["name"] as String, floats(it["gains"])!!) }.filter { it.gains.size == bands }

    private fun pack(c: LabsConfig): Map<String, Any?> = mapOf(
        "eqEnabled" to c.eqEnabled, "preset" to c.preset, "gains" to numbers(c.gains), "bass" to c.bass,
        "fadeOut" to c.fadeOut, "fadeSeconds" to c.fadeSeconds, "skipSilence" to c.skipSilence,
        "slowed" to c.slowed, "slowSpeed" to c.slowSpeed, "reverb" to c.reverb, "surround" to c.surround, "funMode" to c.funMode,
        "proEq" to c.proEq, "proGains" to numbers(c.proGains), "proPreset" to c.proPreset,
        "reverbSize" to c.reverbSize, "reverbDamp" to c.reverbDamp, "reverbPreDelay" to c.reverbPreDelay, "reverbType" to c.reverbType,
        "surroundSpeed" to c.surroundSpeed, "surroundDepth" to c.surroundDepth, "crossfeed" to c.crossfeed,
        "night" to c.night, "vintage" to c.vintage, "width" to c.width, "karaoke" to c.karaoke,
        "echo" to c.echo, "echoTime" to c.echoTime, "echoFeedback" to c.echoFeedback,
        "chorus" to c.chorus, "exciter" to c.exciter, "deEsser" to c.deEsser, "toneBass" to c.toneBass, "toneTreble" to c.toneTreble,
        "hpMine" to c.hpMine, "hpTarget" to c.hpTarget, "hpAmount" to c.hpAmount, "hpNeutral" to c.hpNeutral,
    )

    /** Só o que veio muda; o resto fica como está. */
    private fun merge(c: LabsConfig, m: Map<String, Any?>): LabsConfig {
        fun n(key: String, now: Int) = (m[key] as? Number)?.toInt() ?: now
        fun on(key: String, now: Boolean) = m[key] as? Boolean ?: now
        fun text(key: String, now: String) = m[key] as? String ?: now
        fun gains(key: String, now: List<Float>) = floats(m[key])?.takeIf { it.size == now.size } ?: now
        return c.copy(
            eqEnabled = on("eqEnabled", c.eqEnabled), preset = text("preset", c.preset), gains = gains("gains", c.gains), bass = n("bass", c.bass),
            fadeOut = on("fadeOut", c.fadeOut), fadeSeconds = n("fadeSeconds", c.fadeSeconds), skipSilence = on("skipSilence", c.skipSilence),
            slowed = on("slowed", c.slowed), slowSpeed = n("slowSpeed", c.slowSpeed), reverb = n("reverb", c.reverb), surround = on("surround", c.surround),
            funMode = n("funMode", c.funMode), proEq = on("proEq", c.proEq), proGains = gains("proGains", c.proGains), proPreset = text("proPreset", c.proPreset),
            reverbSize = n("reverbSize", c.reverbSize), reverbDamp = n("reverbDamp", c.reverbDamp), reverbPreDelay = n("reverbPreDelay", c.reverbPreDelay),
            reverbType = n("reverbType", c.reverbType), surroundSpeed = n("surroundSpeed", c.surroundSpeed), surroundDepth = n("surroundDepth", c.surroundDepth),
            crossfeed = n("crossfeed", c.crossfeed), night = n("night", c.night), vintage = n("vintage", c.vintage), width = n("width", c.width),
            karaoke = on("karaoke", c.karaoke), echo = n("echo", c.echo), echoTime = n("echoTime", c.echoTime), echoFeedback = n("echoFeedback", c.echoFeedback),
            chorus = n("chorus", c.chorus), exciter = n("exciter", c.exciter), deEsser = n("deEsser", c.deEsser),
            toneBass = n("toneBass", c.toneBass), toneTreble = n("toneTreble", c.toneTreble),
            hpMine = text("hpMine", c.hpMine), hpTarget = text("hpTarget", c.hpTarget), hpAmount = n("hpAmount", c.hpAmount),
        )
    }

    /** Os estilos de 10 bandas levados para as 32 do Pro: a mesma conta do ProEqExpanded do Lume. */
    private fun proGainsFor(name: String, ten: List<Float>): List<Float> = OndaFx.proFreqs.map { hz ->
        val refs = EqPresets.frequencies
        val f = hz.toFloat()
        val v = when {
            // A JM-1 vem da curva inteira: nas 32 bandas fica mais fiel que a interpolada das 10.
            name == "JM-1" -> HeadphoneFit.at(HeadphoneFit.JM1_FROM_HARMAN, hz)
            f <= refs.first() -> ten.first()
            f >= refs.last() -> ten.last()
            else -> {
                val i = refs.indexOfLast { it <= f }
                val t = (ln(f) - ln(refs[i])) / (ln(refs[i + 1]) - ln(refs[i]))
                ten[i] + (ten[i + 1] - ten[i]) * t
            }
        }
        ((v * 10f).roundToInt() / 10f).coerceIn(-EqPresets.MAX_DB, EqPresets.MAX_DB)
    }
}
