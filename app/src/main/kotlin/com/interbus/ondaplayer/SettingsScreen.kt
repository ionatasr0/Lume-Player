package com.interbus.ondaplayer

import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** Configurações 2.0: the whole screen state. Values come from OndaSettings (native) and the WebView settings. */
internal class SettingsUiState(colors: PlaylistColors, motion: Boolean, val flavor: String = OndaFlavor.NAME) {
    var colors by mutableStateOf(colors)
    var motion by mutableStateOf(motion)
    var page by mutableStateOf("hub")
    var query by mutableStateOf("")
    val v2 = mutableStateMapOf<String, Any>()
    var hotbar by mutableStateOf(OndaSettings.HOTBAR_DEFAULT)
    /** WebView settings and library status (see android-compose-settings.js). */
    var web by mutableStateOf(JSONObject())
    var storage by mutableStateOf<SettingsStorage?>(null)
    var output by mutableStateOf<List<Pair<String, String>>>(emptyList())
    var removedFolders by mutableStateOf<List<Pair<String, String>>>(emptyList())
    var version by mutableStateOf("")
    var build by mutableStateOf(0L)
    var permission by mutableStateOf(true)
    var speedLabel by mutableStateOf("1,00×")
    var widgetKind by mutableStateOf("medio")
    var confirmReset by mutableStateOf(false)
    var copied by mutableStateOf(false)
    var outputOpen by mutableStateOf(false)
    var engineOpen by mutableStateOf(false)
    /** Bumped each time the person comes into Configurações from another tab (plays the entry animation). */
    var enterTick by mutableStateOf(0)

    fun load(snapshot: JSONObject) {
        for (key in OndaSettings.KEYS) if (snapshot.has(key.name)) v2[key.name] = snapshot.get(key.name)
        snapshot.optJSONArray(OndaSettings.HOTBAR)?.let { a -> hotbar = (0 until a.length()).map { a.optString(it) } }
    }
    fun flag(k: OndaSettings.Key.Flag) = v2[k.name] as? Boolean ?: k.default
    fun choice(k: OndaSettings.Key.Choice) = OndaSettings.clean(k, v2[k.name] as? String)
    fun number(k: OndaSettings.Key.Number) = (v2[k.name] as? Number)?.toInt() ?: k.default
    fun webFlag(key: String, default: Boolean = false) = web.optJSONObject("values")?.optBoolean(key, default) ?: default
    fun webValue(key: String, default: String = "") = web.optJSONObject("values")?.optString(key, default) ?: default
    val lang: String get() = SettingsText.resolve(choice(OndaSettings.LANGUAGE))
}

internal data class SettingsStorage(val cache: Long, val lyrics: Long, val vault: Long, val legacy: Long, val data: Long) {
    val total get() = cache + lyrics + vault + legacy + data
}

internal interface SettingsActions {
    fun set(name: String, value: Any)
    fun web(key: String, value: Any)
    fun click(id: String)
    fun open(target: String)
    fun copyDiagnostics()
    fun clearCache()
    fun reset()
    fun removeFolder(uri: String)
    fun restoreFolder(uri: String)
    fun pinWidget(kind: String)
}

/** Strings in three languages, chosen by Configurações › Idioma. Only this screen follows it for now. */
internal class SettingsText(val lang: String) {
    operator fun invoke(pt: String, en: String, es: String) = when (lang) { "en" -> en; "es" -> es; else -> pt }
    companion object {
        fun resolve(choice: String): String = if (choice != "system") choice else Locale.getDefault().language.let { if (it == "en" || it == "es") it else "pt" }
        fun bytes(value: Long, lang: String): String {
            val mb = value / 1048576.0
            val text = if (mb >= 1024) String.format(Locale.US, "%.1f GB", mb / 1024) else if (mb >= 10) "${mb.toLong()} MB" else String.format(Locale.US, "%.1f MB", mb)
            return if (lang == "en") text else text.replace('.', ',')
        }
        fun seconds(ms: Int, lang: String) = String.format(Locale.US, "%.1f s", ms / 1000.0).let { if (lang == "en") it else it.replace('.', ',') }
    }
}

// ── Items: data first, so the search can look through every page ──
internal sealed class SItem(open val title: String, open val sub: String = "") {
    class Toggle(override val title: String, override val sub: String, val on: Boolean, val enabled: Boolean = true, val change: (Boolean) -> Unit) : SItem(title, sub)
    class Seg(override val title: String, override val sub: String, val options: List<Pair<String, String>>, val selected: String, val pick: (String) -> Unit) : SItem(title, sub)
    class Slider(override val title: String, override val sub: String, val value: Double, val min: Double, val max: Double, val step: Double, val label: (Double) -> String, val done: (Double) -> Unit) : SItem(title, sub)
    class Link(override val title: String, override val sub: String, val value: String = "", val click: () -> Unit) : SItem(title, sub)
    class Act(override val title: String, override val sub: String, val label: String, val tone: String = "", val click: () -> Unit) : SItem(title, sub)
    class Info(override val title: String, val value: String) : SItem(title)
    class Radio(override val title: String, override val sub: String, val on: Boolean, val pick: () -> Unit) : SItem(title, sub)
    class Field(override val title: String, override val sub: String, val value: String, val done: (String) -> Unit) : SItem(title, sub)
    class Block(val kind: String, override val title: String = "", override val sub: String = "") : SItem(title, sub)
}
internal class SSection(val title: String, val items: List<SItem>, val plain: Boolean = false, val note: String = "")

internal object SettingsPages {
    val ORDER = listOf("audio", "fones", "aparencia", "widgets", "biblioteca", "comportamento", "idioma", "labs", "dados", "sobre")
    val SUBPAGES = mapOf("licencas" to "sobre", "creditos" to "sobre")

    fun title(page: String, t: SettingsText) = when (page) {
        "audio" -> t("Áudio e reprodução", "Audio and playback", "Audio y reproducción")
        "fones" -> t("Fones e alto-falantes", "Headphones and speakers", "Auriculares y altavoces")
        "aparencia" -> t("Aparência", "Appearance", "Apariencia")
        "widgets" -> t("Widgets", "Widgets", "Widgets")
        "biblioteca" -> t("Biblioteca e pastas", "Library and folders", "Biblioteca y carpetas")
        "comportamento" -> t("Comportamento", "Behavior", "Comportamiento")
        "idioma" -> t("Idioma", "Language", "Idioma")
        "labs" -> t("Onda Labs", "Onda Labs", "Onda Labs")
        "dados" -> t("Dados e armazenamento", "Data and storage", "Datos y almacenamiento")
        "sobre" -> t("Sobre o Onda", "About Onda", "Acerca de Onda")
        "licencas" -> t("Licenças de código aberto", "Open source licenses", "Licencias de código abierto")
        "creditos" -> t("Créditos", "Credits", "Créditos")
        else -> t("Configurações", "Settings", "Ajustes")
    }

    fun summary(page: String, s: SettingsUiState, t: SettingsText): String = when (page) {
        "audio" -> listOf(
            if (s.flag(OndaSettings.PAUSE_FADE)) "Fade " + SettingsText.seconds(s.number(OndaSettings.PAUSE_FADE_MS), s.lang) else t("Sem fade", "No fade", "Sin fundido"),
            when (s.choice(OndaSettings.EQUALIZER)) { "lab" -> "Onda AudioLab"; "android" -> t("EQ do Android", "Android EQ", "EQ de Android"); else -> t("Sem EQ", "No EQ", "Sin EQ") },
            if (s.flavor == "labs" && s.choice(OndaSettings.DECODER) == "pulse") "Pulse Engine" else "Media3"
        ).joinToString(" · ")
        "fones" -> (if (s.flag(OndaSettings.PAUSE_ON_DISCONNECT)) t("Pausa ao desconectar", "Pauses on disconnect", "Pausa al desconectar") else t("Continua ao desconectar", "Keeps playing on disconnect", "Sigue al desconectar")) +
            (if (s.flag(OndaSettings.RESUME_BLUETOOTH)) t(" · Bluetooth retoma", " · Bluetooth resumes", " · Bluetooth reanuda") else "")
        "aparencia" -> listOf(homeStyleName(s.choice(OndaSettings.HOME_STYLE), t), themeName(s.webValue("theme", "dark"), t), t("${s.hotbar.size} atalhos", "${s.hotbar.size} shortcuts", "${s.hotbar.size} accesos")).joinToString(" · ")
        "widgets" -> t("Pequeno, médio, grande, avançado e playlists", "Small, medium, large, advanced and playlists", "Pequeño, mediano, grande, avanzado y listas")
        "biblioteca" -> s.web.optJSONObject("library")?.optString("summary").orEmpty().ifBlank { t("Pastas, atualização e permissões", "Folders, updates and permissions", "Carpetas, actualización y permisos") }
        "comportamento" -> (if (s.flag(OndaSettings.RESUME_LAST)) t("Retoma a última música", "Resumes the last song", "Reanuda la última canción") else t("Começa do zero", "Starts fresh", "Empieza de cero")) +
            " · " + t("segundo plano ", "background ", "segundo plano ") + onOff(s.flag(OndaSettings.BACKGROUND), t)
        "idioma" -> languageName(s.choice(OndaSettings.LANGUAGE), t)
        "labs" -> t("AudioLab Pro, Labs Tempo e diagnóstico", "AudioLab Pro, Labs Tempo and diagnostics", "AudioLab Pro, Labs Tempo y diagnóstico")
        "dados" -> (s.storage?.let { SettingsText.bytes(it.total, s.lang) + t(" usados", " used", " usados") } ?: t("Calculando…", "Calculating…", "Calculando…")) + t(" · cache, Vault e restaurar", " · cache, Vault and reset", " · caché, Vault y restaurar")
        "sobre" -> t("Versão ", "Version ", "Versión ") + s.version + " · JoojDevs"
        else -> ""
    }
    fun onOff(on: Boolean, t: SettingsText) = if (on) t("ligado", "on", "activado") else t("desligado", "off", "desactivado")
    fun homeStyleName(id: String, t: SettingsText) = when (id) { "classico" -> t("Onda Clássico", "Onda Classic", "Onda Clásico"); "resumido" -> t("Onda Resumido", "Onda Compact", "Onda Resumido"); else -> "Onda Pastas" }
    fun themeName(id: String, t: SettingsText) = when (id) { "light" -> t("Branco", "White", "Blanco"); "classic" -> t("Clássico", "Classic", "Clásico"); else -> t("Escuro OLED", "OLED dark", "Oscuro OLED") }
    fun languageName(id: String, t: SettingsText) = when (id) { "pt" -> "Português (Brasil)"; "en" -> "English"; "es" -> "Español"; else -> t("Seguir o sistema", "Follow the system", "Seguir el sistema") }
    fun hotbarName(id: String, t: SettingsText) = when (id) {
        "sua" -> "Sua Onda"; "home" -> t("Início", "Home", "Inicio"); "pastas" -> t("Pastas", "Folders", "Carpetas"); "files" -> t("Biblioteca", "Library", "Biblioteca")
        "player" -> "Player"; "labs" -> "Labs"; else -> t("Configurações", "Settings", "Ajustes")
    }

    fun build(page: String, s: SettingsUiState, a: SettingsActions, t: SettingsText): List<SSection> {
        fun flag(k: OndaSettings.Key.Flag, title: String, sub: String, enabled: Boolean = true) = SItem.Toggle(title, sub, s.flag(k), enabled) { a.set(k.name, it) }
        fun web(key: String, title: String, sub: String, default: Boolean = false, enabled: Boolean = true) = SItem.Toggle(title, sub, s.webFlag(key, default), enabled) { a.web(key, it) }
        val lib = s.web.optJSONObject("library") ?: JSONObject()
        return when (page) {
            "audio" -> listOf(
                SSection(t("FADE", "FADE", "FUNDIDO"), listOfNotNull(
                    flag(OndaSettings.PAUSE_FADE, t("Fade ao pausar e retomar", "Fade on pause and resume", "Fundido al pausar y reanudar"),
                        t("O volume desce ao pausar e sobe ao retomar, sem corte seco.", "Volume eases out when pausing and back in when resuming.", "El volumen baja al pausar y sube al reanudar, sin cortes.")),
                    if (s.flag(OndaSettings.PAUSE_FADE)) SItem.Slider(t("Duração do fade", "Fade length", "Duración del fundido"), t("De 0,1 a 2 s.", "From 0.1 to 2 s.", "De 0,1 a 2 s."),
                        s.number(OndaSettings.PAUSE_FADE_MS).toDouble(), 100.0, 2000.0, 100.0, { SettingsText.seconds(it.toInt(), s.lang) }) { a.set(OndaSettings.PAUSE_FADE_MS.name, it.toInt()) } else null,
                    SItem.Link(t("Fade no fim da música", "Fade at the end of a song", "Fundido al final de la canción"), t("Fica no Onda Labs", "Lives in Onda Labs", "Está en Onda Labs"), "") { a.open("labs") }
                )),
                SSection(t("PROCESSAMENTO", "PROCESSING", "PROCESAMIENTO"), listOfNotNull(
                    SItem.Seg(t("Equalizador", "Equalizer", "Ecualizador"), when (s.choice(OndaSettings.EQUALIZER)) {
                        "off" -> t("Som do arquivo, sem equalização.", "The file's sound, no equalization.", "El sonido del archivo, sin ecualización.")
                        "android" -> t("O equalizador do sistema, quando o aparelho tem um.", "The system equalizer, when the device has one.", "El ecualizador del sistema, si el dispositivo tiene uno.")
                        else -> t("O Audio Lab do Onda, também no FLAC de 24 bits.", "Onda's Audio Lab, including 24-bit FLAC.", "El Audio Lab de Onda, también en FLAC de 24 bits.")
                    }, listOf("off" to t("Desligado", "Off", "Apagado"), "android" to "Android", "lab" to "Onda AudioLab"), s.choice(OndaSettings.EQUALIZER)) { a.set(OndaSettings.EQUALIZER.name, it) },
                    when (s.choice(OndaSettings.EQUALIZER)) {
                        "lab" -> SItem.Link(t("Ajustar o equalizador", "Adjust the equalizer", "Ajustar el ecualizador"), s.webValue("eq"), "") { a.open("labs") }
                        "android" -> SItem.Link(t("Abrir o equalizador do sistema", "Open the system equalizer", "Abrir el ecualizador del sistema"), "", "") { a.open("system-eq") }
                        else -> null
                    },
                    web("normalize", t("Normalização de volume", "Volume normalization", "Normalización de volumen"), t("Músicas altas e baixas num nível parecido, sem mexer na qualidade.", "Loud and quiet songs at a similar level, quality untouched.", "Canciones altas y bajas a un nivel parecido, sin tocar la calidad."), true),
                    if (s.flavor == "labs") SItem.Seg(t("Decodificador", "Decoder", "Decodificador"),
                        (if (s.choice(OndaSettings.DECODER) == "pulse") t("FLAC decodificado no aparelho e enviado direto ao AudioTrack, em 16 ou 24 bits. Os outros formatos usam o Media3.", "FLAC decoded on the device and sent straight to AudioTrack, 16 or 24-bit. Other formats use Media3.", "FLAC decodificado en el dispositivo y enviado directo a AudioTrack, en 16 o 24 bits. Los demás formatos usan Media3.")
                        else t("Media3 (ExoPlayer) para todos os formatos.", "Media3 (ExoPlayer) for every format.", "Media3 (ExoPlayer) para todos los formatos.")) + t(" Vale na próxima vez que o Onda abrir.", " Applies the next time Onda opens.", " Se aplica la próxima vez que Onda se abra."),
                        listOf("media3" to "Standard (Media3)", "pulse" to "Onda Pulse Engine"), s.choice(OndaSettings.DECODER)) { a.set(OndaSettings.DECODER.name, it) } else null,
                    SItem.Link(t("Saída de áudio", "Audio output", "Salida de audio"), t("Para onde o som está indo agora", "Where the sound is going now", "Adónde va el sonido ahora"), if (s.outputOpen) t("Fechar", "Close", "Cerrar") else t("Ver", "View", "Ver")) { s.outputOpen = !s.outputOpen; if (s.outputOpen) a.open("output") }
                ) + (if (s.outputOpen) s.output.map { SItem.Info(it.first, it.second) } + SItem.Link(t("Diagnóstico completo", "Full diagnostics", "Diagnóstico completo"), "", "") { a.open("diagnostics") } else emptyList())),
                SSection(t("TOQUE PROLONGADO EM AVANÇAR E VOLTAR", "LONG PRESS ON NEXT AND PREVIOUS", "PULSACIÓN LARGA EN SIGUIENTE Y ANTERIOR"), listOf(
                    SItem.Seg(t("Segurar \"próxima\"", "Holding \"next\"", "Mantener \"siguiente\""),
                        if (s.choice(OndaSettings.HOLD_MODE) == "speed") t("A música toca em 2× enquanto o dedo estiver no botão.", "The song plays at 2× while your finger is on the button.", "La canción suena a 2× mientras el dedo esté en el botón.")
                        else t("Pula ${s.number(OndaSettings.HOLD_SECONDS)} s para a frente.", "Jumps ${s.number(OndaSettings.HOLD_SECONDS)} s ahead.", "Salta ${s.number(OndaSettings.HOLD_SECONDS)} s hacia adelante."),
                        listOf("speed" to t("2× enquanto segura", "2× while held", "2× mientras mantiene"), "seek" to t("Pular segundos", "Jump seconds", "Saltar segundos")), s.choice(OndaSettings.HOLD_MODE)) { a.set(OndaSettings.HOLD_MODE.name, it) },
                    SItem.Slider(t("Quanto pular", "How far to jump", "Cuánto saltar"), t("Segurar \"anterior\" sempre volta esse tempo.", "Holding \"previous\" always goes back this much.", "Mantener \"anterior\" siempre retrocede este tiempo."),
                        s.number(OndaSettings.HOLD_SECONDS).toDouble(), 5.0, 30.0, 5.0, { "${it.toInt()} s" }) { a.set(OndaSettings.HOLD_SECONDS.name, it.toInt()) }
                ))
            )
            "fones" -> listOf(
                SSection(t("AO DESCONECTAR", "ON DISCONNECT", "AL DESCONECTAR"), listOf(
                    flag(OndaSettings.PAUSE_ON_DISCONNECT, t("Pausar ao desconectar", "Pause on disconnect", "Pausar al desconectar"), t("Fone com fio ou Bluetooth.", "Wired or Bluetooth headphones.", "Auriculares con cable o Bluetooth.")),
                    flag(OndaSettings.NO_SPEAKER, t("Não tocar pelo alto-falante", "Don't play on the speaker", "No sonar por el altavoz"), t("Ignora o \"play\" que alguns carros e fones mandam logo depois de desconectar.", "Ignores the \"play\" some cars and headphones send right after disconnecting.", "Ignora el \"play\" que algunos autos y auriculares envían justo después de desconectar."), s.flag(OndaSettings.PAUSE_ON_DISCONNECT))
                )),
                SSection(t("AO CONECTAR", "ON CONNECT", "AL CONECTAR"), listOf(
                    flag(OndaSettings.RESUME_BLUETOOTH, t("Retomar com fone Bluetooth", "Resume with Bluetooth headphones", "Reanudar con auriculares Bluetooth"), t("A música continua de onde parou.", "The song continues where it stopped.", "La canción sigue donde se detuvo.")),
                    flag(OndaSettings.RESUME_WIRED, t("Retomar com fone com fio", "Resume with wired headphones", "Reanudar con auriculares con cable"), t("A música continua de onde parou.", "The song continues where it stopped.", "La canción sigue donde se detuvo.")),
                    flag(OndaSettings.ONLY_IF_CAUSED, t("Só se a pausa foi pela desconexão", "Only if the disconnect caused the pause", "Solo si la pausa fue por la desconexión"), t("Se você pausou de propósito, conectar o fone não retoma.", "If you paused on purpose, connecting won't resume.", "Si pausaste a propósito, conectar no reanuda."),
                        s.flag(OndaSettings.RESUME_BLUETOOTH) || s.flag(OndaSettings.RESUME_WIRED))
                ), note = t("Funciona enquanto o Onda está tocando ou aberto em segundo plano.", "Works while Onda is playing or open in the background.", "Funciona mientras Onda está sonando o abierto en segundo plano."))
            )
            "aparencia" -> listOf(
                SSection(t("ESTILO DO INÍCIO", "HOME STYLE", "ESTILO DE INICIO"), listOf(SItem.Block("home-styles", t("Estilo do Início", "Home style", "Estilo de inicio"), "Onda Pastas Clássico Resumido")), plain = true),
                SSection(t("TEMA", "THEME", "TEMA"), listOf(
                    SItem.Seg(t("Tema", "Theme", "Tema"), when (s.webValue("theme", "dark")) { "light" -> t("Fundo claro, para o dia.", "Light background, for the day.", "Fondo claro, para el día."); "classic" -> t("O verde original do Onda.", "Onda's original green.", "El verde original de Onda."); else -> t("Preto puro: economiza bateria em telas OLED.", "Pure black: saves battery on OLED screens.", "Negro puro: ahorra batería en pantallas OLED.") },
                        listOf("light" to t("Branco", "White", "Blanco"), "dark" to t("Escuro OLED", "OLED dark", "Oscuro OLED"), "classic" to t("Clássico", "Classic", "Clásico")), s.webValue("theme", "dark")) { a.web("theme", it) },
                    SItem.Seg(t("Capa no player", "Cover in the player", "Portada en el reproductor"), "", listOf("cover" to t("Capa do álbum", "Album cover", "Portada"), "vinyl" to t("Vinil", "Vinyl", "Vinilo")), s.webValue("coverStyle", "cover")) { a.web("coverStyle", it) },
                    SItem.Seg(t("Fundo do player", "Player background", "Fondo del reproductor"), when (s.webValue("background", "dynamic")) {
                        "reduced" -> t("A cor da capa, quase sólida.", "The cover's color, nearly solid.", "El color de la portada, casi sólido.")
                        "off" -> t("A cor do tema, sem a capa.", "The theme color, no cover.", "El color del tema, sin portada.")
                        else -> t("A capa desfocada atrás do player.", "The blurred cover behind the player.", "La portada desenfocada detrás del reproductor.")
                    }, listOf("dynamic" to t("Dinâmico", "Dynamic", "Dinámico"), "reduced" to t("Reduzido", "Reduced", "Reducido"), "off" to t("Desligado", "Off", "Apagado")), s.webValue("background", "dynamic")) { a.web("background", it) }
                )),
                SSection(t("ÍCONE DO APP", "APP ICON", "ICONO DE LA APP"), listOf(SItem.Block("app-icons", t("Ícone do app", "App icon", "Icono de la app"), "Original Smile Flow")),
                    note = t("A tela inicial pode levar alguns segundos para mostrar o ícone novo.", "The home screen may take a few seconds to show the new icon.", "La pantalla de inicio puede tardar unos segundos en mostrar el icono nuevo.")),
                SSection(t("HOTBAR", "HOTBAR", "BARRA"), listOf(
                    SItem.Block("hotbar", t("Atalhos da hotbar", "Hotbar shortcuts", "Accesos de la barra"), t("adicionar remover reordenar restaurar padrão", "add remove reorder restore default", "añadir quitar ordenar restaurar")),
                    flag(OndaSettings.SUA_ONDA_HOME, t("Sua Onda no Início", "Sua Onda on Home", "Sua Onda en Inicio"),
                        if ("sua" !in s.hotbar) t("Sua Onda saiu da hotbar: um cartão no Início leva até ela.", "Sua Onda left the hotbar: a card on Home takes you there.", "Sua Onda salió de la barra: una tarjeta en Inicio lleva hasta ella.")
                        else t("Quando Sua Onda sair da hotbar, um cartão aparece no Início.", "When Sua Onda leaves the hotbar, a card shows up on Home.", "Cuando Sua Onda salga de la barra, aparece una tarjeta en Inicio.")),
                    web("swipe", t("Deslizar entre as abas", "Swipe between tabs", "Deslizar entre pestañas"), t("Deslize entre as telas da hotbar.", "Swipe between the hotbar screens.", "Desliza entre las pantallas de la barra."), true)
                ), note = if (s.choice(OndaSettings.HOME_STYLE) == "resumido") t("No Onda Resumido a hotbar é fixa: Início, Biblioteca, o player, Labs e Configurações. Seus atalhos voltam ao trocar de estilo.", "In Onda Compact the hotbar is fixed: Home, Library, the player, Labs and Settings. Your shortcuts return when you switch styles.", "En Onda Resumido la barra es fija: Inicio, Biblioteca, el reproductor, Labs y Ajustes. Tus accesos vuelven al cambiar de estilo.") else ""),
                SSection(t("MOVIMENTO", "MOTION", "MOVIMIENTO"), listOf(
                    web("animations", t("Animações e gracejos", "Animations and flourishes", "Animaciones y detalles"), t("A ondinha dá um oi ao entrar no app.", "The little wave says hi when you open the app.", "La olita saluda al abrir la app."), true),
                    web("launch", t("Abertura animada", "Animated opening", "Apertura animada"), t("A logo e a onda ao abrir o Onda.", "The logo and the wave when Onda opens.", "El logo y la ola al abrir Onda."), true, s.webFlag("animations", true)),
                    web("cascade", t("Entrada dos ícones", "Icons cascade in", "Entrada de los iconos"), t("A barra e o Início aparecem em cascata.", "The bar and Home appear in a cascade.", "La barra y el Inicio aparecen en cascada."), true, s.webFlag("animations", true))
                ), note = if (s.webFlag("systemMotion")) t("O aparelho pediu menos movimento. O Onda respeita essa escolha.", "The device asked for less motion. Onda respects that.", "El dispositivo pidió menos movimiento. Onda lo respeta.") else ""),
                SSection(t("VOCÊ", "YOU", "TÚ"), listOfNotNull(
                    SItem.Field(t("Seu nome", "Your name", "Tu nombre"), t("Como o Onda chama você.", "What Onda calls you.", "Cómo te llama Onda."), s.webValue("name")) { a.web("name", it) },
                    web("welcome", t("Boas-vindas", "Welcome", "Bienvenida"), t("Saudação com seu nome no Início e a recepção do Onda.", "A greeting with your name on Home and Onda's welcome.", "Saludo con tu nombre en Inicio y la recepción de Onda.")),
                    if (s.webFlag("welcome")) SItem.Link(t("Abrir a recepção", "Open the welcome", "Abrir la recepción"), t("Nome, onde estão suas músicas e o visual.", "Name, where your music is and the look.", "Nombre, dónde está tu música y el aspecto."), "") { a.click("settings-welcome-open") } else null
                ))
            )
            "widgets" -> listOf(
                SSection("", listOf(SItem.Block("widget-preview")), plain = true),
                SSection(t("MODELO", "MODEL", "MODELO"), listOf(
                    SItem.Block("widget-kinds", t("Modelo do widget", "Widget model", "Modelo del widget"), t("pequeno médio grande avançado próximas faixas playlists pastas favoritas", "small medium large advanced next tracks playlists favorite folders", "pequeño mediano grande avanzado próximas listas carpetas favoritas")),
                    SItem.Act(t("Adicionar à tela inicial", "Add to the home screen", "Añadir a la pantalla de inicio"), t("O Android pergunta onde colocar.", "Android asks where to put it.", "Android pregunta dónde ponerlo."), t("Adicionar", "Add", "Añadir"), "accent") { a.pinWidget(s.widgetKind) }
                )),
                SSection(t("VISUAL", "LOOK", "ASPECTO"), listOfNotNull(
                    flag(OndaSettings.WIDGET_ADAPTIVE, t("Cores adaptativas", "Adaptive colors", "Colores adaptativos"), t("O fundo acompanha as cores da capa que está tocando.", "The background follows the playing cover's colors.", "El fondo sigue los colores de la portada que suena.")),
                    SItem.Seg(t("Tema do widget", "Widget theme", "Tema del widget"), if (s.flag(OndaSettings.WIDGET_ADAPTIVE)) t("Com cores adaptativas, o tema vale para os textos.", "With adaptive colors, the theme applies to the text.", "Con colores adaptativos, el tema vale para los textos.") else "",
                        listOf("app" to t("Seguir o app", "Follow the app", "Seguir la app"), "claro" to t("Claro", "Light", "Claro"), "escuro" to t("Escuro", "Dark", "Oscuro")), s.choice(OndaSettings.WIDGET_THEME)) { a.set(OndaSettings.WIDGET_THEME.name, it) },
                    SItem.Slider(t("Transparência", "Transparency", "Transparencia"), t("Mostra um pouco do papel de parede por trás. No Android 12 ou mais novo.", "Shows some of the wallpaper behind. Android 12 or newer.", "Muestra un poco del fondo de pantalla. Android 12 o superior."),
                        s.number(OndaSettings.WIDGET_ALPHA).toDouble(), 0.0, 80.0, 5.0, { "${it.toInt()}%" }) { a.set(OndaSettings.WIDGET_ALPHA.name, it.toInt()) }
                ))
            )
            "biblioteca" -> {
                val folders = lib.optJSONArray("folders") ?: JSONArray()
                listOf(
                    SSection(t("ATUALIZAR", "UPDATE", "ACTUALIZAR"), listOfNotNull(
                        SItem.Block("scan", t("Atualizar biblioteca", "Update library", "Actualizar biblioteca"), t("buscar músicas novas arquivos removidos metadados capas", "find new songs removed files metadata covers", "buscar canciones nuevas archivos eliminados metadatos portadas")),
                        if (lib.optBoolean("removedVisible")) SItem.Link(t("Músicas removidas", "Removed songs", "Canciones eliminadas"), lib.optString("removedSummary"), "") { a.click("settings-removed") } else null,
                        web("libAuto", t("Atualização automática", "Automatic updates", "Actualización automática"), t("Ao abrir e ao voltar ao app, no máximo a cada cinco minutos.", "When opening and returning to the app, at most every five minutes.", "Al abrir y volver a la app, como máximo cada cinco minutos."), true),
                        web("recursive", t("Incluir subpastas", "Include subfolders", "Incluir subcarpetas"), t("Procura também dentro das subpastas.", "Also looks inside subfolders.", "Busca también dentro de las subcarpetas."), true),
                        web("autoAdd", t("Adicionar músicas novas sozinho", "Add new songs automatically", "Añadir canciones nuevas solo"), t("Desligado, nada entra sem você escolher em Pastas › No aparelho.", "Off, nothing comes in unless you pick it in Folders › On device.", "Apagado, nada entra sin que elijas en Carpetas › En el dispositivo.")),
                        SItem.Seg(t("Onde procurar", "Where to look", "Dónde buscar"), "", listOf("folders" to t("Pastas escolhidas", "Chosen folders", "Carpetas elegidas"), "device" to t("Todo o aparelho", "Whole device", "Todo el dispositivo")), s.webValue("scope", "folders")) { a.web("scope", it) }
                    )),
                    SSection(t("PASTAS AUTORIZADAS", "AUTHORIZED FOLDERS", "CARPETAS AUTORIZADAS"), (0 until folders.length()).mapNotNull { folders.optJSONObject(it) }.map { f ->
                        SItem.Act(f.optString("name").ifBlank { t("Pasta de músicas", "Music folder", "Carpeta de música") }, f.optString("detail"), t("Excluir", "Exclude", "Excluir")) { a.removeFolder(f.optString("uri")) }
                    } + SItem.Act(t("Adicionar pasta", "Add folder", "Añadir carpeta"), t("No aparelho ou no cartão SD.", "On the device or the SD card.", "En el dispositivo o la tarjeta SD."), t("Adicionar", "Add", "Añadir"), "accent") { a.click("library-engine-add") },
                        note = t("Excluir uma pasta só para de procurar nela. As músicas, playlists e favoritos ficam.", "Excluding a folder only stops looking there. Songs, playlists and favorites stay.", "Excluir una carpeta solo deja de buscar en ella. Canciones, listas y favoritos se quedan.")),
                    SSection(t("PASTAS EXCLUÍDAS", "EXCLUDED FOLDERS", "CARPETAS EXCLUIDAS"), if (s.removedFolders.isEmpty()) listOf(SItem.Info(t("Nenhuma pasta excluída", "No excluded folders", "Ninguna carpeta excluida"), ""))
                        else s.removedFolders.map { (uri, name) -> SItem.Act(name, t("Fora da biblioteca", "Out of the library", "Fuera de la biblioteca"), t("Restaurar", "Restore", "Restaurar")) { a.restoreFolder(uri) } } +
                            (if (s.removedFolders.size > 1) listOf(SItem.Act(t("Restaurar todas", "Restore all", "Restaurar todas"), t("${s.removedFolders.size} pastas voltam para a biblioteca.", "${s.removedFolders.size} folders return to the library.", "${s.removedFolders.size} carpetas vuelven a la biblioteca."), t("Restaurar todas", "Restore all", "Restaurar todas")) { a.restoreFolder("*") }) else emptyList())),
                    SSection(t("ACESSO", "ACCESS", "ACCESO"), listOf(
                        SItem.Link(t("Permissões", "Permissions", "Permisos"), t("Músicas e áudios, notificações", "Music and audio, notifications", "Música y audio, notificaciones"), if (s.permission) t("Tudo certo", "All set", "Todo bien") else t("Falta permitir", "Needs access", "Falta permitir")) { a.open("app-settings") },
                        SItem.Link(t("Originais de versões anteriores", "Originals from older versions", "Originales de versiones anteriores"), t("Vincular os arquivos e liberar cópias antigas.", "Link the files and free old copies.", "Vincular los archivos y liberar copias antiguas."), "") { a.click("android-link-originals") }
                    ))
                )
            }
            "comportamento" -> listOf(
                SSection(t("AO ABRIR O ONDA", "WHEN ONDA OPENS", "AL ABRIR ONDA"), listOf(
                    flag(OndaSettings.AUTOPLAY, t("Tocar ao abrir", "Play on open", "Reproducir al abrir"), t("A última música volta a tocar assim que o app abre.", "The last song starts playing as soon as the app opens.", "La última canción vuelve a sonar en cuanto se abre la app."), s.flag(OndaSettings.RESUME_LAST)),
                    flag(OndaSettings.RESUME_LAST, t("Retomar a última música", "Resume the last song", "Reanudar la última canción"), t("Volta na mesma faixa e no mesmo ponto.", "Comes back to the same track and spot.", "Vuelve a la misma pista y al mismo punto."))
                )),
                SSection(t("FORA DO APP", "OUTSIDE THE APP", "FUERA DE LA APP"), listOf(
                    flag(OndaSettings.BACKGROUND, t("Tocar em segundo plano", "Play in the background", "Reproducir en segundo plano"), t("A música continua ao ir para a tela inicial ou para outro app.", "Music keeps going on the home screen or in another app.", "La música sigue en la pantalla de inicio o en otra app.")),
                    flag(OndaSettings.KEEP_LOCKED, t("Continuar com a tela bloqueada", "Keep playing when locked", "Seguir con la pantalla bloqueada"), t("Bloquear o celular não interrompe a música.", "Locking the phone doesn't stop the music.", "Bloquear el teléfono no detiene la música.")),
                    flag(OndaSettings.STOP_ON_RECENTS, t("Parar ao fechar nos recentes", "Stop when closed from recents", "Detener al cerrar en recientes"), t("Arrastar o Onda para fora dos apps recentes encerra a música.", "Swiping Onda away from recent apps stops the music.", "Deslizar Onda fuera de las apps recientes detiene la música."))
                ))
            )
            "idioma" -> listOf(SSection("", listOf("system", "pt", "en", "es").map { id ->
                SItem.Radio(languageName(id, t), when (id) { "system" -> t("O idioma do aparelho", "The device language", "El idioma del dispositivo"); "pt" -> t("Português", "Portuguese", "Portugués"); "en" -> t("Inglês", "English", "Inglés"); else -> t("Espanhol", "Spanish", "Español") },
                    s.choice(OndaSettings.LANGUAGE) == id) { a.set(OndaSettings.LANGUAGE.name, id) }
            }, note = t("Por enquanto só as Configurações trocam de idioma. O resto do Onda continua em português.", "For now only Settings changes language. The rest of Onda stays in Portuguese.", "Por ahora solo Ajustes cambia de idioma. El resto de Onda sigue en portugués.")))
            "labs" -> listOf(
                SSection(t("FERRAMENTAS", "TOOLS", "HERRAMIENTAS"), listOfNotNull(
                    SItem.Link("Onda Labs", t("Equalizador, graves, perfis e fade", "Equalizer, bass, profiles and fade", "Ecualizador, graves, perfiles y fundido"), "") { a.open("labs") },
                    SItem.Link("Onda AudioLab Pro", t("16, 31 ou 64 bandas, paramétrico e A/B", "16, 31 or 64 bands, parametric and A/B", "16, 31 o 64 bandas, paramétrico y A/B"), "") { a.open("pro") },
                    SItem.Link("Labs Tempo", t("Slowed e Speed Up, com o tom mantido ou acompanhando", "Slowed and Speed Up, pitch kept or following", "Slowed y Speed Up, con el tono mantenido o acompañando"), s.speedLabel) { a.open("pro") },
                    if (s.flavor == "labs") SItem.Link("Onda Pulse Engine", t("O motor que toca o FLAC", "The engine that plays FLAC", "El motor que reproduce el FLAC"), if (s.engineOpen) t("Fechar", "Close", "Cerrar") else if (s.choice(OndaSettings.DECODER) == "pulse") t("Ativo", "Active", "Activo") else t("Desligado", "Off", "Apagado")) { s.engineOpen = !s.engineOpen } else null
                ) + (if (s.engineOpen && s.flavor == "labs") listOf(
                    SItem.Info(t("Decodificação", "Decoding", "Decodificación"), t("libFLAC no aparelho", "libFLAC on the device", "libFLAC en el dispositivo")),
                    SItem.Info(t("Saída", "Output", "Salida"), "AudioTrack · PCM 16 / float 32"),
                    SItem.Info(t("Formatos", "Formats", "Formatos"), "FLAC 16 / 24 bits")) else emptyList())),
                SSection(t("AVANÇADO", "ADVANCED", "AVANZADO"), listOf(
                    SItem.Link(t("Diagnóstico de reprodução", "Playback diagnostics", "Diagnóstico de reproducción"), t("Caminho do áudio, buffers e o que está sendo aplicado", "Audio path, buffers and what is applied", "Ruta del audio, búferes y lo que se aplica"), "") { a.open("diagnostics") },
                    SItem.Link(t("Configurações avançadas de áudio", "Advanced audio settings", "Ajustes avanzados de audio"), t("Pré-amplificação, reverb, crossfeed e filtros", "Preamp, reverb, crossfeed and filters", "Preamplificación, reverb, crossfeed y filtros"), "") { a.open("pro") }
                ))
            )
            "dados" -> listOf(
                SSection(t("ESPAÇO", "SPACE", "ESPACIO"), listOf(SItem.Block("storage")), plain = true),
                SSection(t("LIMPEZA E CÓPIAS", "CLEANUP AND COPIES", "LIMPIEZA Y COPIAS"), listOf(
                    SItem.Act(t("Limpar cache", "Clear cache", "Borrar caché"), if ((s.storage?.cache ?: 0) > 0) t("Arquivos temporários. Voltam quando for preciso.", "Temporary files. They come back when needed.", "Archivos temporales. Vuelven cuando hace falta.") else t("Cache limpo.", "Cache is clear.", "Caché limpia."), t("Limpar", "Clear", "Borrar")) { a.clearCache() },
                    SItem.Link(t("Backups do Onda Vault", "Onda Vault backups", "Copias de Onda Vault"), t("Cópias privadas das suas músicas", "Private copies of your songs", "Copias privadas de tus canciones"), s.web.optJSONObject("vault")?.optString("count").orEmpty()) { a.click("vault-manage") }
                )),
                SSection("", listOf(SItem.Act(t("Restaurar configurações", "Reset settings", "Restaurar ajustes"), t("Volta tudo ao padrão sem apagar músicas, playlists ou favoritos.", "Back to defaults without deleting songs, playlists or favorites.", "Todo vuelve al estándar sin borrar canciones, listas ni favoritos."), t("Restaurar", "Reset", "Restaurar"), "danger") { s.confirmReset = true }))
            )
            "sobre" -> listOf(
                SSection("", listOf(SItem.Block("about")), plain = true),
                SSection(t("O APP", "THE APP", "LA APP"), listOf(
                    SItem.Info(t("Versão", "Version", "Versión"), s.version), SItem.Info("Build", s.build.toString()), SItem.Info(t("Desenvolvedor", "Developer", "Desarrollador"), "JoojDevs"),
                    SItem.Info(t("Motor de áudio", "Audio engine", "Motor de audio"), if (s.flavor == "labs" && s.choice(OndaSettings.DECODER) == "pulse") "Onda Pulse Engine" else "Media3")
                )),
                SSection(t("MAIS", "MORE", "MÁS"), listOf(
                    SItem.Link(t("Novidades e histórico", "What's new and history", "Novedades e historial"), "", "") { a.click("settings-about") },
                    SItem.Link(t("Licenças de código aberto", "Open source licenses", "Licencias de código abierto"), "Media3, Jetpack Compose, libFLAC…", "") { s.page = "licencas" },
                    SItem.Link(t("Créditos", "Credits", "Créditos"), "", "") { s.page = "creditos" },
                    SItem.Link(t("Informações técnicas", "Technical information", "Información técnica"), t("Aparelho, Android e formatos", "Device, Android and formats", "Dispositivo, Android y formatos"), "") { a.open("device-info") }
                )),
                SSection(t("AJUDA", "HELP", "AYUDA"), listOf(
                    SItem.Act(t("Copiar diagnóstico", "Copy diagnostics", "Copiar diagnóstico"), if (s.copied) t("Copiado. Cole na mensagem de suporte.", "Copied. Paste it into your support message.", "Copiado. Pégalo en el mensaje de soporte.") else t("Versão, aparelho e caminho do áudio, sem dados pessoais.", "Version, device and audio path, no personal data.", "Versión, dispositivo y ruta del audio, sin datos personales."),
                        if (s.copied) t("Copiado", "Copied", "Copiado") else t("Copiar", "Copy", "Copiar")) { a.copyDiagnostics() },
                    SItem.Link(t("Enviar feedback", "Send feedback", "Enviar comentarios"), t("Conte o que achou do Onda", "Tell us what you think", "Cuéntanos qué te parece"), "") { a.open("feedback") },
                    SItem.Link(t("Relatar um problema", "Report a problem", "Informar un problema"), t("Com o diagnóstico junto", "With diagnostics attached", "Con el diagnóstico adjunto"), "") { a.open("report") }
                ))
            )
            "licencas" -> listOf(SSection("", LICENSES.map { (name, license) -> SItem.Info(name, license) }))
            "creditos" -> listOf(SSection("", listOf(
                SItem.Info(t("Desenvolvimento", "Development", "Desarrollo"), "JoojDevs"),
                SItem.Info(t("Tipografia", "Typography", "Tipografía"), "Inter e Inter Tight · Rasmus Andersson"),
                SItem.Info(t("Decodificação FLAC", "FLAC decoding", "Decodificación FLAC"), "libFLAC · Xiph.Org"),
                SItem.Info(t("Reprodução", "Playback", "Reproducción"), "AndroidX Media3")
            )))
            else -> emptyList()
        }
    }
    val LICENSES = listOf(
        "AndroidX Media3 (ExoPlayer)" to "Apache 2.0", "Jetpack Compose" to "Apache 2.0", "AndroidX Activity" to "Apache 2.0",
        "Kotlin e kotlinx.coroutines" to "Apache 2.0", "libFLAC (Xiph.Org)" to "BSD 3-Clause", "Inter / Inter Tight" to "SIL OFL 1.1"
    )

    data class Hit(val title: String, val crumb: String, val page: String)
    fun search(query: String, s: SettingsUiState, a: SettingsActions, t: SettingsText): List<Hit> {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) return emptyList()
        val hits = mutableListOf<Hit>()
        for (page in ORDER) for (section in build(page, s, a, t)) for (item in section.items) {
            if (item.title.isBlank()) continue
            val text = (item.title + " " + item.sub + " " + section.title).lowercase(Locale.ROOT)
            if (text.contains(q)) hits += Hit(item.title, title(page, t) + if (section.title.isNotBlank()) " › " + section.title.lowercase().replaceFirstChar { it.uppercase() } else "", page)
        }
        return hits.distinctBy { it.title + it.page }.take(12)
    }
}

// ── Compose ──
private val ICONS = mapOf(
    "audio" to "M3 10v4M7 7v10M11 4v16M15 8v8M19 11v2",
    "fones" to "M4 15v-3a8 8 0 0 1 16 0v3M4 15v3a2 2 0 0 0 2 2h1v-6H4M20 15v3a2 2 0 0 1-2 2h-1v-6h3",
    "aparencia" to "M12 3a9 9 0 1 0 0 18c1.1 0 1.6-.9 1.2-1.8-.5-1-.1-2.2 1.1-2.2H17a4 4 0 0 0 4-4c0-5-4-10-9-10zM7.5 12h.01M10 8h.01M15 8h.01",
    "widgets" to "M4 4h7v7H4zM13 4h7v7h-7zM4 13h7v7H4zM13 13h7v7h-7z",
    "biblioteca" to "M5 4v16M9.5 4v16M14 5l5 15",
    "comportamento" to "M12 7v5l3 3M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z",
    "idioma" to "M3 12h18M12 3c3 3 3 15 0 18M12 3c-3 3-3 15 0 18M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z",
    "labs" to "M9 3h6M10 3v6L4 19a1.5 1.5 0 0 0 1.3 2h13.4a1.5 1.5 0 0 0 1.3-2L14 9V3M7 15h10",
    "dados" to "M4 7c0-1.7 3.6-3 8-3s8 1.3 8 3-3.6 3-8 3-8-1.3-8-3zM4 7v10c0 1.7 3.6 3 8 3s8-1.3 8-3V7M4 12c0 1.7 3.6 3 8 3s8-1.3 8-3",
    "sobre" to "M12 11v6M12 7.5v.5M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z",
    "sua" to "M4 15v-3a8 8 0 0 1 16 0v3M4 15v3a2 2 0 0 0 2 2h1v-6H4M20 15v3a2 2 0 0 1-2 2h-1v-6h3",
    "home" to "M3 10.5 12 3l9 7.5V20a1 1 0 0 1-1 1h-5v-6h-6v6H4a1 1 0 0 1-1-1z",
    "pastas" to "M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z",
    "files" to "M5 4v16M9.5 4v16M14 5l5 15",
    "player" to "M8 5v14l11-7z",
    "settings" to "M4 7h9M19 7h1M4 17h3M13 17h7M16 4.5a2.5 2.5 0 1 1 0 5 2.5 2.5 0 0 1 0-5zM10 14.5a2.5 2.5 0 1 1 0 5 2.5 2.5 0 0 1 0-5z",
    "pause" to "M8 5v14M16 5v14", "heart" to "M12 20s-7-4.4-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.6-7 10-7 10z",
    "list" to "M4 6h16M4 12h16M4 18h10", "disc" to "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18zM12 10a2 2 0 1 0 0 4 2 2 0 0 0 0-4z",
    "chevron" to "M9 6l6 6-6 6", "back" to "M15 6l-6 6 6 6", "up" to "M6 15l6-6 6 6", "close" to "M6 6l12 12M18 6 6 18", "search" to "M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14zM20 20l-4-4"
)
private val parsed = mutableMapOf<String, Path>()
@Composable internal fun SettingsGlyph(kind: String, color: Color, size: Dp = 20.dp, stroke: Float = 2f) {
    val path = parsed.getOrPut(kind) { PathParser().parsePathString(ICONS[kind] ?: ICONS.getValue("chevron")).toPath() }
    Canvas(Modifier.size(size)) { scale(this.size.width / 24f, this.size.height / 24f, pivot = Offset.Zero) { drawPath(path, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)) } }
}
@Composable private fun WaveLogo(color: Color) {
    Canvas(Modifier.size(30.dp, 24.dp)) {
        val sx = size.width / 30f; val sy = size.height / 24f
        val p = Path().apply { moveTo(3 * sx, 13 * sy); cubicTo(6 * sx, 3 * sy, 9 * sx, 3 * sy, 11 * sx, 13 * sy); cubicTo(13 * sx, 23 * sy, 15 * sx, 23 * sy, 18 * sx, 13 * sy); cubicTo(21 * sx, 3 * sy, 23 * sx, 3 * sy, 27 * sx, 7 * sy) }
        drawPath(p, color, style = Stroke(3.2f * sx, cap = StrokeCap.Round))
    }
}

@Composable internal fun SettingsScreen(s: SettingsUiState, a: SettingsActions, bottomInset: Dp = 24.dp) {
    val c = s.colors
    val t = SettingsText(s.lang)
    Box(Modifier.fillMaxSize().background(c.bg).testTag("settings-v2")) {
        // Entering Configurações: the content rises and fades in. Pages slide sideways (forward to the right).
        val enter = remember { Animatable(1f) }
        LaunchedEffect(s.enterTick) { if (s.enterTick > 0 && s.motion) { enter.snapTo(0f); enter.animateTo(1f, tween(300, easing = FastOutSlowInEasing)) } }
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = enter.value; translationY = (1f - enter.value) * 28.dp.toPx() }) {
            AnimatedContent(s.page, Modifier.fillMaxSize(), transitionSpec = {
                if (!s.motion) EnterTransition.None togetherWith ExitTransition.None
                else {
                    val forward = initialState == "hub" || SettingsPages.SUBPAGES[targetState] == initialState
                    val dir = if (forward) 1 else -1
                    (slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { dir * it / 5 } + fadeIn(tween(220))) togetherWith
                        (slideOutHorizontally(tween(260, easing = FastOutSlowInEasing)) { -dir * it / 8 } + fadeOut(tween(150)))
                }
            }, label = "Settings page") { page ->
                if (page == "hub") SettingsHub(s, a, t, bottomInset) else SettingsPage(s, page, a, t, bottomInset)
            }
        }
        if (s.confirmReset) ResetSheet(s, a, t)
    }
}

@Composable private fun SettingsHub(s: SettingsUiState, a: SettingsActions, t: SettingsText, bottomInset: Dp) {
    val c = s.colors
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = bottomInset), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.heightIn(min = 44.dp).semantics(mergeDescendants = true) { heading() }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WaveLogo(c.brand); PlText(t("Configurações", "Settings", "Ajustes"), c.text, 30, title = true)
        }
        Row(Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(16.dp)).background(c.surface).border(1.dp, c.border, RoundedCornerShape(16.dp)).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingsGlyph("search", c.muted, 18.dp)
            Box(Modifier.weight(1f)) {
                if (s.query.isEmpty()) PlText(t("Buscar: fade, fone, widget, idioma…", "Search: fade, headphones, widget…", "Buscar: fundido, auriculares, widget…"), c.muted, 15, FontWeight.Normal)
                BasicTextField(s.query, { s.query = it.take(40) }, Modifier.fillMaxWidth().semantics { contentDescription = t("Buscar nas configurações", "Search settings", "Buscar en ajustes") },
                    singleLine = true, textStyle = TextStyle(color = c.text, fontSize = 15.sp, fontFamily = PlFont), cursorBrush = SolidColor(c.brand),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions())
            }
            if (s.query.isNotEmpty()) Box(Modifier.size(32.dp).clip(CircleShape).clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = t("Limpar busca", "Clear search", "Borrar búsqueda")) { s.query = "" }.semantics { contentDescription = t("Limpar busca", "Clear search", "Borrar búsqueda") }, contentAlignment = Alignment.Center) { SettingsGlyph("close", c.muted, 16.dp) }
        }
        if (s.query.isNotBlank()) {
            val hits = SettingsPages.search(s.query, s, a, t)
            SettingsCard(c) {
                if (hits.isEmpty()) PlText(t("Nada com esse nome. Tente \"fade\", \"fone\" ou \"tema\".", "Nothing by that name. Try \"fade\", \"headphones\" or \"theme\".", "Nada con ese nombre. Prueba \"fundido\" o \"tema\"."), c.muted, 14, FontWeight.Normal, lines = 3, modifier = Modifier.padding(vertical = 14.dp))
                hits.forEachIndexed { i, h ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 58.dp).clickable(role = androidx.compose.ui.semantics.Role.Button) { s.query = ""; s.page = h.page }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { PlText(h.title, c.text, 15); PlText(h.crumb, c.muted, 12, FontWeight.Normal) }
                        SettingsGlyph("chevron", c.muted, 18.dp)
                    }
                    if (i < hits.lastIndex) SettingsDivider(c)
                }
            }
        } else {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(c.surface).border(1.dp, c.border, RoundedCornerShape(24.dp)).padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Image(painterResource(AppIcons.preview(s.choice(OndaSettings.APP_ICON))), null, Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PlText("Onda", c.text, 20, title = true)
                        Box(Modifier.clip(CircleShape).background(c.chip).padding(horizontal = 8.dp, vertical = 3.dp)) { PlText("BETA", c.text, 11, FontWeight.Bold) }
                    }
                    PlText(t("Versão ", "Version ", "Versión ") + s.version + if (s.flavor == "labs") " · Pulse Engine" else "", c.muted, 13, FontWeight.Normal)
                }
                Pill(t("Novidades", "What's new", "Novedades"), c.chip, c.text, 40.dp, click = { a.click("settings-about") })
            }
            val groups = listOf(
                t("SOM", "SOUND", "SONIDO") to listOf("audio", "fones"),
                t("VISUAL", "LOOK", "ASPECTO") to listOf("aparencia", "widgets"),
                t("MÚSICAS", "MUSIC", "MÚSICA") to listOf("biblioteca", "comportamento", "idioma"),
                t("AVANÇADO", "ADVANCED", "AVANZADO") to listOf("labs", "dados", "sobre"))
            for ((title, pages) in groups) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingsSectionTitle(title, c)
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(c.surface).border(1.dp, c.border, RoundedCornerShape(22.dp))) {
                        pages.forEachIndexed { i, page ->
                            Row(Modifier.fillMaxWidth().heightIn(min = 66.dp).clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = SettingsPages.title(page, t)) { s.page = page }.padding(horizontal = 16.dp, vertical = 12.dp).testTag("settings-$page"),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(c.chip), contentAlignment = Alignment.Center) { SettingsGlyph(page, c.brand) }
                                Column(Modifier.weight(1f)) { PlText(SettingsPages.title(page, t), c.text, 15); PlText(SettingsPages.summary(page, s, t), c.muted, 12, FontWeight.Normal) }
                                SettingsGlyph("chevron", c.muted, 18.dp)
                            }
                            if (i < pages.lastIndex) SettingsDivider(c, 16.dp)
                        }
                    }
                }
            }
            PlText(t("Mudar uma opção nunca apaga músicas, playlists ou favoritos.", "Changing an option never deletes songs, playlists or favorites.", "Cambiar una opción nunca borra canciones, listas ni favoritos."), c.muted, 12, FontWeight.Normal, lines = 2, modifier = Modifier.align(Alignment.CenterHorizontally))
        }
    }
}

@Composable private fun SettingsPage(s: SettingsUiState, page: String, a: SettingsActions, t: SettingsText, bottomInset: Dp) {
    val c = s.colors
    val sections = SettingsPages.build(page, s, a, t)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = bottomInset), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Row(Modifier.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            val parent = SettingsPages.SUBPAGES[page]
            RoundButton(if (parent != null) t("Voltar para ", "Back to ", "Volver a ") + SettingsPages.title(parent, t) else t("Voltar para Configurações", "Back to Settings", "Volver a Ajustes"), c, click = { s.page = parent ?: "hub" }) { SettingsGlyph("back", c.text, 20.dp, 2.2f) }
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }) {
                PlText(if (SettingsPages.SUBPAGES.containsKey(page)) SettingsPages.title("sobre", t) else t("Configurações", "Settings", "Ajustes"), c.muted, 12, FontWeight.Normal)
                PlText(SettingsPages.title(page, t), c.text, 24, title = true)
            }
        }
        for (section in sections) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (section.title.isNotBlank()) SettingsSectionTitle(section.title, c)
            if (section.plain) section.items.forEach { ItemView(it, s, a, t) }
            else SettingsCard(c) { section.items.forEachIndexed { i, item -> ItemView(item, s, a, t); if (i < section.items.lastIndex) SettingsDivider(c) } }
            if (section.note.isNotBlank()) PlText(section.note, c.muted, 12, FontWeight.Normal, lines = 3, modifier = Modifier.padding(horizontal = 4.dp))
        }
    }
}

@Composable private fun SettingsCard(c: PlaylistColors, content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(c.surface).border(1.dp, c.border, RoundedCornerShape(22.dp)).padding(horizontal = 16.dp, vertical = 2.dp), content = content)
@Composable private fun SettingsDivider(c: PlaylistColors, inset: Dp = 0.dp) = Box(Modifier.padding(horizontal = inset).fillMaxWidth().height(1.dp).background(c.border.copy(alpha = .8f)))
@Composable private fun SettingsSectionTitle(text: String, c: PlaylistColors) = Box(Modifier.padding(horizontal = 4.dp).semantics { heading() }) { BasicTextStyled(text, c.muted) }
@Composable private fun BasicTextStyled(text: String, color: Color) = androidx.compose.foundation.text.BasicText(text, style = TextStyle(color = color, fontSize = 12.sp, fontFamily = PlFont, fontWeight = FontWeight.SemiBold, letterSpacing = 2.sp))
@Composable private fun SettingsTexts(title: String, sub: String, c: PlaylistColors, modifier: Modifier) = Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
    PlText(title, c.text, 15, lines = 2); if (sub.isNotBlank()) PlText(sub, c.muted, 13, FontWeight.Normal, lines = 4)
}

@Composable private fun ItemView(item: SItem, s: SettingsUiState, a: SettingsActions, t: SettingsText) {
    val c = s.colors
    when (item) {
        is SItem.Toggle -> Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).toggleable(item.on, enabled = item.enabled, role = androidx.compose.ui.semantics.Role.Switch, onValueChange = item.change).padding(vertical = 10.dp).graphicsLayer { alpha = if (item.enabled) 1f else .45f },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            SettingsTexts(item.title, item.sub, c, Modifier.weight(1f))
            val knob by animateFloatAsState(if (item.on) 1f else 0f, label = "Switch")
            Box(Modifier.size(52.dp, 32.dp).clip(RoundedCornerShape(16.dp)).background(if (item.on) c.brand else c.dashed).padding(4.dp)) { Box(Modifier.offset(x = 20.dp * knob).size(24.dp).clip(CircleShape).background(if (item.on) c.onBrand else c.text.copy(alpha = .85f))) }
        }
        is SItem.Seg -> Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingsTexts(item.title, item.sub, c, Modifier)
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.bg).padding(4.dp).semantics { contentDescription = item.title; selectableGroup() }, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for ((key, label) in item.options) { val on = key == item.selected
                    Box(Modifier.weight(1f).heightIn(min = 40.dp).clip(RoundedCornerShape(10.dp)).background(if (on) c.chip else Color.Transparent).selectable(on, role = androidx.compose.ui.semantics.Role.RadioButton) { item.pick(key) }.padding(horizontal = 4.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
                        PlText(label, if (on) c.text else c.muted, 13, lines = 2)
                    }
                }
            }
        }
        is SItem.Slider -> Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            var live by remember(item.title, item.value) { mutableStateOf(item.value) }
            Row(verticalAlignment = Alignment.CenterVertically) { PlText(item.title, c.text, 15, modifier = Modifier.weight(1f)); PlText(item.label(live), c.brand, 14, FontWeight.Bold) }
            LabSlider(live, item.min, item.max, item.step, item.title, c, change = { live = it }, done = { live = it; item.done(it) })
            if (item.sub.isNotBlank()) PlText(item.sub, c.muted, 12, FontWeight.Normal, lines = 3)
        }
        is SItem.Link -> Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = item.title, onClick = item.click).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SettingsTexts(item.title, item.sub, c, Modifier.weight(1f))
            if (item.value.isNotBlank()) PlText(item.value, c.text.copy(alpha = .8f), 13)
            SettingsGlyph("chevron", c.muted, 18.dp)
        }
        is SItem.Act -> Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SettingsTexts(item.title, item.sub, c, Modifier.weight(1f))
            val bg = when (item.tone) { "accent" -> c.brand; "danger" -> Color(0x24FFB4AB); else -> c.chip }
            val ink = when (item.tone) { "accent" -> c.onBrand; "danger" -> Color(0xFFFFB4AB); else -> c.text }
            Box(Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(20.dp)).background(bg).clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = item.title, onClick = item.click).padding(horizontal = 14.dp, vertical = 10.dp).semantics { contentDescription = item.label + ": " + item.title }, contentAlignment = Alignment.Center) { PlText(item.label, ink, 13, FontWeight.Bold) }
        }
        is SItem.Info -> Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).padding(vertical = 12.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PlText(item.title, c.muted, 14, FontWeight.Normal, lines = 2, modifier = Modifier.weight(1f)); if (item.value.isNotBlank()) PlText(item.value, c.text, 14, lines = 2)
        }
        is SItem.Radio -> Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).selectable(item.on, role = androidx.compose.ui.semantics.Role.RadioButton, onClick = item.pick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            SettingsTexts(item.title, item.sub, c, Modifier.weight(1f))
            Box(Modifier.size(22.dp).clip(CircleShape).border(if (item.on) 7.dp else 2.dp, if (item.on) c.brand else c.dashed, CircleShape))
        }
        is SItem.Field -> Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SettingsTexts(item.title, item.sub, c, Modifier)
            var text by remember(item.value) { mutableStateOf(item.value) }
            BasicTextField(text, { text = it.take(24) }, Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(14.dp)).background(c.bg).border(1.dp, c.border, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 13.dp)
                .semantics { contentDescription = item.title }.onFocusLost { if (text != item.value) item.done(text.trim()) },
                singleLine = true, textStyle = TextStyle(color = c.text, fontSize = 15.sp, fontFamily = PlFont), cursorBrush = SolidColor(c.brand),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { item.done(text.trim()) }))
        }
        is SItem.Block -> SettingsBlock(item.kind, s, a, t)
    }
}

private fun Modifier.onFocusLost(block: () -> Unit): Modifier = composed {
    var had by remember { mutableStateOf(false) }
    onFocusChanged { if (had && !it.isFocused) block(); had = it.isFocused }
}
@Composable private fun ResetSheet(s: SettingsUiState, a: SettingsActions, t: SettingsText) {
    val c = s.colors
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .6f)).clickable(indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) { s.confirmReset = false }, contentAlignment = Alignment.BottomCenter) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(c.surface).clickable(enabled = false) {}.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 28.dp).semantics { paneTitle = t("Restaurar configurações?", "Reset settings?", "¿Restaurar ajustes?") }, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PlText(t("Restaurar configurações?", "Reset settings?", "¿Restaurar ajustes?"), c.text, 22, title = true)
            PlText(t("Todas as opções voltam ao padrão. Músicas, playlists, favoritos, letras, presets do Audio Lab e o Onda Vault continuam como estão.", "Every option goes back to default. Songs, playlists, favorites, lyrics, Audio Lab presets and the Onda Vault stay as they are.", "Todas las opciones vuelven al estándar. Canciones, listas, favoritos, letras, presets de Audio Lab y Onda Vault siguen igual."), c.text.copy(alpha = .85f), 14, FontWeight.Normal, lines = 5)
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill(t("Cancelar", "Cancel", "Cancelar"), c.surface2, c.text, 52.dp, modifier = Modifier.weight(1f), border = c.border, click = { s.confirmReset = false })
                Pill(t("Restaurar", "Reset", "Restaurar"), Color(0xFFFFB4AB), Color(0xFF2A0A08), 52.dp, modifier = Modifier.weight(1f), click = { s.confirmReset = false; a.reset() })
            }
        }
    }
}
