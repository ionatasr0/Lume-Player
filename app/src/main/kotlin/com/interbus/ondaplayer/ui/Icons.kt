package com.interbus.ondaplayer.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Ícones do Onda, desenhados em traço (24×24). */
object OndaIcons {
    private fun circle(cx: Float, cy: Float, r: Float) =
        "M${cx - r},$cy a$r,$r 0 1,0 ${2 * r},0 a$r,$r 0 1,0 ${-2 * r},0Z"

    private fun icon(
        name: String,
        stroke: List<String> = emptyList(),
        fill: List<String> = emptyList(),
        width: Float = 2f,
    ): ImageVector = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        fill.forEach { d ->
            addPath(pathData = addPathNodes(d), fill = SolidColor(Color.White))
        }
        stroke.forEach { d ->
            addPath(
                pathData = addPathNodes(d),
                stroke = SolidColor(Color.White),
                strokeLineWidth = width,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()

    val Home = icon("home", listOf("M3.5,10.5 L12,3.5 L20.5,10.5 V19 a1.5,1.5 0 0 1 -1.5,1.5 h-4 v-6 h-6 v6 H5 A1.5,1.5 0 0 1 3.5,19 Z"))
    val Folder = icon("folder", listOf("M3,6.5 A1.5,1.5 0 0 1 4.5,5 H9 l2,2.5 h8.5 A1.5,1.5 0 0 1 21,9 v9.5 a1.5,1.5 0 0 1 -1.5,1.5 h-15 A1.5,1.5 0 0 1 3,18.5 Z"))
    val Disc = icon("disc", listOf(circle(12f, 12f, 8.5f), circle(12f, 12f, 2.5f)))
    val Mic = icon("mic", listOf("M9,6 a3,3 0 0 1 6,0 v5 a3,3 0 0 1 -6,0 Z", "M5.5,11 a6.5,6.5 0 0 0 13,0", "M12,17.5 V21"))
    val Playlist = icon("playlist", listOf("M4,6 h12", "M4,11 h12", "M4,16 h7", circle(16.5f, 17.5f, 2.5f), "M19,17.5 V9.5 l2,-1"))
    val Search = icon("search", listOf(circle(11f, 11f, 6.5f), "M16,16 l4.5,4.5"))
    val Sliders = icon("sliders", listOf("M4,7 h9", "M17,7 h3", "M4,17 h3", "M11,17 h9", circle(15f, 7f, 2f), circle(9f, 17f, 2f)))
    val Play = icon("play", fill = listOf("M7,4.5 v15 l12.5,-7.5 Z"))
    val Pause = icon("pause", listOf("M8.5,5.5 v13", "M15.5,5.5 v13"), width = 3f)
    val Next = icon("next", listOf("M18.5,5.5 v13"), fill = listOf("M5.5,5.5 l10,6.5 l-10,6.5 Z"), width = 2.2f)
    val Previous = icon("prev", listOf("M5.5,5.5 v13"), fill = listOf("M18.5,5.5 l-10,6.5 l10,6.5 Z"), width = 2.2f)
    val Shuffle = icon("shuffle", listOf("M16,4 h4 v4", "M4,20 L20,4", "M20,16 v4 h-4", "M14.5,14.5 L20,20", "M4,4 l5,5"))
    val Repeat = icon("repeat", listOf("M17,2.5 l3,3 l-3,3", "M4,11 V9.5 a4,4 0 0 1 4,-4 h12", "M7,21.5 l-3,-3 l3,-3", "M20,13 v1.5 a4,4 0 0 1 -4,4 H4"))
    val RepeatOne = icon("repeat1", listOf("M17,2.5 l3,3 l-3,3", "M4,11 V9.5 a4,4 0 0 1 4,-4 h12", "M7,21.5 l-3,-3 l3,-3", "M20,13 v1.5 a4,4 0 0 1 -4,4 H4", "M11.5,10.5 l1,-0.8 v4.8"))
    val Heart = icon("heart", listOf("M12,20 s-7.5,-4.6 -7.5,-10 A4.3,4.3 0 0 1 12,7.4 A4.3,4.3 0 0 1 19.5,10 c0,5.4 -7.5,10 -7.5,10 Z"))
    val HeartFilled = icon("heartFilled", fill = listOf("M12,20 s-7.5,-4.6 -7.5,-10 A4.3,4.3 0 0 1 12,7.4 A4.3,4.3 0 0 1 19.5,10 c0,5.4 -7.5,10 -7.5,10 Z"))
    val More = icon("more", fill = listOf(circle(5f, 12f, 1.8f), circle(12f, 12f, 1.8f), circle(19f, 12f, 1.8f)))
    val MoreVert = icon("moreVert", fill = listOf(circle(12f, 5f, 1.7f), circle(12f, 12f, 1.7f), circle(12f, 19f, 1.7f)))
    val Back = icon("back", listOf("M15,5 l-7,7 l7,7"), width = 2.2f)
    val ChevronDown = icon("chevronDown", listOf("M6,9 l6,6 l6,-6"), width = 2.2f)
    val ChevronRight = icon("chevronRight", listOf("M9,6 l6,6 l-6,6"))
    val Radio = icon("radio", listOf("M4.5,9 h15 a1.5,1.5 0 0 1 1.5,1.5 v8 a1.5,1.5 0 0 1 -1.5,1.5 h-15 A1.5,1.5 0 0 1 3,18.5 v-8 A1.5,1.5 0 0 1 4.5,9 Z", "M7,9 L17,3.5", circle(8.5f, 14.5f, 2.2f), "M14,13 h4", "M14,16.5 h4"))
    val Flask = icon("flask", listOf("M9,3 h6", "M10,3 v6 L4.5,18.5 A1.6,1.6 0 0 0 5.9,21 h12.2 a1.6,1.6 0 0 0 1.4,-2.5 L14,9 V3", "M7,15 h10"))
    val Plus = icon("plus", listOf("M12,5 v14", "M5,12 h14"), width = 2.2f)
    val Star = icon("star", listOf("M12,3.5 l2.6,5.3 l5.9,0.9 l-4.3,4.1 l1,5.8 L12,16.9 l-5.2,2.7 l1,-5.8 l-4.3,-4.1 l5.9,-0.9 Z"), width = 1.6f)
    val StarFilled = icon("starFilled", fill = listOf("M12,3.5 l2.6,5.3 l5.9,0.9 l-4.3,4.1 l1,5.8 L12,16.9 l-5.2,2.7 l1,-5.8 l-4.3,-4.1 l5.9,-0.9 Z"))
    val Queue = icon("queue", listOf("M4,6 h12", "M4,11 h12", "M4,16 h7"), fill = listOf("M16,14 l4,2.5 l-4,2.5 Z"))
    val Timer = icon("timer", listOf(circle(12f, 13f, 8f), "M12,9 v4 l2.5,1.5", "M9.5,2.5 h5"))
    val Grip = icon("grip", fill = listOf(circle(9f, 6f, 1.6f), circle(15f, 6f, 1.6f), circle(9f, 12f, 1.6f), circle(15f, 12f, 1.6f), circle(9f, 18f, 1.6f), circle(15f, 18f, 1.6f)))
    val Close = icon("close", listOf("M6,6 l12,12", "M18,6 L6,18"))
    val Wave = icon("wave", listOf("M2.5,13 c2,0 2.6,-6.5 4.8,-6.5 S10,18 12,18 s2.6,-12 4.8,-12 S19.5,13 21.5,13"), width = 2.4f)
    /** Logo do Onda: fone com onda, o mesmo desenho do ícone do app. */
    val LogoPaths = listOf(
        "M3.63,12.24 A8.37,8.37 0 0,1 20.37,12.24",
        "M3.63,12.24 a1.85,1.85 0 0,1 1.85,1.85 v4.18 a1.85,1.85 0 0,1 -3.7,0 v-4.18 a1.85,1.85 0 0,1 1.85,-1.85 z",
        "M20.37,12.24 a1.85,1.85 0 0,1 1.85,1.85 v4.18 a1.85,1.85 0 0,1 -3.7,0 v-4.18 a1.85,1.85 0 0,1 1.85,-1.85 z",
        "M7.46,16.08 L7.8,15.95 L8.14,15.55 L8.48,15.05 L8.82,14.71 L9.16,14.78 L9.5,15.4 L9.84,16.48 L10.18,17.77 L10.52,18.88 L10.86,19.45 L11.2,19.23 L11.55,18.22 L11.89,16.66 L12.23,14.94 L12.57,13.52 L12.91,12.76 L13.25,12.81 L13.59,13.6 L13.93,14.82 L14.27,16.08 L14.61,17.02 L14.95,17.45 L15.29,17.36 L15.63,16.94 L15.98,16.45 L16.32,16.13 L16.54,16.08 L16.54,16.08",
    )
    /** Logo do Lume em linha: orbe com nota musical (a versão colorida é o [drawLumeOrb]). */
    val Logo = icon("logo", listOf(circle(12f, 12f, 10f), circle(12f, 12f, 6.4f), "M12.5,15.2 V8 c1.9,0.3 3,1.3 3,3"), fill = listOf(circle(10.6f, 15.4f, 1.9f)), width = 1.6f)
    val Lyrics = icon("lyrics", listOf("M4,6 h16", "M4,11 h11", "M4,16 h14", "M4,21 h8"))
    val Share = icon("share", listOf(circle(18f, 5.5f, 2.5f), circle(6f, 12f, 2.5f), circle(18f, 18.5f, 2.5f), "M8.2,10.8 l7.6,-4.1", "M8.2,13.2 l7.6,4.1"))
    val Refresh = icon("refresh", listOf("M19.5,12 a7.5,7.5 0 1 1 -2.2,-5.3", "M19.5,4.5 v4 h-4"))
    val Info = icon("info", listOf(circle(12f, 12f, 9f), "M12,11 v6", "M12,7.5 v0.5"))
    val Note = icon("note", listOf("M9,18 V5.5 l10,-2 V16", circle(6.5f, 18f, 2.5f), circle(16.5f, 16f, 2.5f)))
    val Palette = icon("palette", listOf("M12,3 a9,9 0 1,0 0,18 c0.9,0 1.5,-0.7 1.5,-1.5 c0,-0.4 -0.2,-0.8 -0.4,-1.1 c-0.3,-0.3 -0.4,-0.7 -0.4,-1.1 c0,-0.8 0.7,-1.5 1.5,-1.5 H16 a5,5 0 0,0 5,-5 c0,-4.3 -4,-7.8 -9,-7.8 Z", "M7.5,11 h0.01", "M10,7.5 h0.01", "M14.5,7.5 h0.01"))
    val PlayCircle = icon("playCircle", listOf(circle(12f, 12f, 9f)), fill = listOf("M10,8.5 v7 l5.5,-3.5 Z"))
    val Shield = icon("shield", listOf("M12,3 l8,3 v6 c0,4.5 -3.4,8.3 -8,9 c-4.6,-0.7 -8,-4.5 -8,-9 V6 Z", "M9,12 l2,2 l4,-4"))
    val Battery = icon("battery", listOf("M3,8 h15 v8 H3 Z", "M21,11 v2", "M6,11 v2", "M9,11 v2"))
    val Upload = icon("upload", listOf("M12,15 V4", "M8,8 l4,-4 l4,4", "M5,19 h14"))
    val Grid = icon("grid", listOf("M4,4 h6.5 v6.5 H4 Z", "M13.5,4 H20 v6.5 h-6.5 Z", "M4,13.5 h6.5 V20 H4 Z", "M13.5,13.5 H20 V20 h-6.5 Z"), width = 1.8f)
    val Rows = icon("rows", listOf("M4,6 h16", "M4,12 h16", "M4,18 h16"))
    val Lock = icon("lock", listOf("M6,11 h12 v9 H6 Z", "M8.5,11 V8 a3.5,3.5 0 0,1 7,0 v3"))

    // Ícones dos mini menus.
    val PlayNext = icon("playNext", listOf("M3,6 h18", "M3,12 h8", "M3,18 h8"), fill = listOf("M15,11 l6,3.5 l-6,3.5 Z"))
    val AddQueue = icon("addQueue", listOf("M3,6 h18", "M3,12 h18", "M3,18 h9", "M18,15 v6", "M15,18 h6"))
    val Person = icon("person", listOf(circle(12f, 8f, 4f), "M4,21 c1,-5 15,-5 16,0"))
    val Pencil = icon("pencil", listOf("M4,20 h4 L19,9 a2.1,2.1 0 0 0 -4,-4 L4,16 Z", "M13.5,6.5 l4,4"))
    val Trash = icon("trash", listOf("M4,7 h16", "M9,7 V4.5 h6 V7", "M6,7 l1,13 h10 l1,-13", "M10,11 v5", "M14,11 v5"))
    val Check = icon("check", listOf("M5,12.5 l4.5,4.5 L19,7.5"), width = 2.2f)
    val EyeOff = icon("eyeOff", listOf("M3,12 c2.4,-4.2 5.4,-6.3 9,-6.3 s6.6,2.1 9,6.3 c-2.4,4.2 -5.4,6.3 -9,6.3 S5.4,16.2 3,12 Z", circle(12f, 12f, 2.8f), "M4.5,4.5 l15,15"))
}
