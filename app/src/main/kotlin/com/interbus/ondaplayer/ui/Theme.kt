package com.interbus.ondaplayer.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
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

object OndaColors {
    val Bg = Color(0xFF0B0B0A)
    val Surface = Color(0xFF161614)
    val Surface2 = Color(0xFF1F1F1C)
    val Surface3 = Color(0xFF262623)
    val Line = Color(0x14FFFFFF)
    val Text = Color(0xFFF4F3EE)
    val Soft = Color(0xFFB9B8B0)
    val Muted = Color(0xFF9C9B94)
    val Faint = Color(0xFF6E6D67)
    val Accent = Color(0xFFC9F27A)
    val AccentInk = Color(0xFF121A04)
    val Glass = Color(0xEB18181A)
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

val InterTight = FontFamily(interTight(500), interTight(600), interTight(700))
val Inter = FontFamily(inter(400), inter(500), inter(600), inter(700))

object OndaType {
    val Display = TextStyle(fontFamily = InterTight, fontWeight = FontWeight.Bold, fontSize = 34.sp, letterSpacing = (-0.04).em, lineHeight = 36.sp, color = OndaColors.Text)
    val Hero = TextStyle(fontFamily = InterTight, fontWeight = FontWeight.Bold, fontSize = 36.sp, letterSpacing = (-0.04).em, lineHeight = 38.sp, color = OndaColors.Text)
    val Title = TextStyle(fontFamily = InterTight, fontWeight = FontWeight.Bold, fontSize = 22.sp, letterSpacing = (-0.03).em, color = OndaColors.Text)
    val CardTitle = TextStyle(fontFamily = InterTight, fontWeight = FontWeight.Bold, fontSize = 17.sp, letterSpacing = (-0.02).em, color = OndaColors.Text)
    val Body = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = OndaColors.Text)
    val Small = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 13.sp, color = OndaColors.Muted)
    val Tiny = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 12.sp, color = OndaColors.Muted)
    val Label = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, letterSpacing = 0.14.em, color = OndaColors.Muted)
    val Button = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = OndaColors.Text)
}

@Composable
fun OndaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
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
        ),
        content = content,
    )
}
