package com.interbus.ondaplayer

import android.content.Intent
import android.graphics.Color as AndroidColor
import androidx.compose.ui.graphics.Color
import androidx.core.view.WindowCompat
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

/** Barras do sistema no player: transparentes sobre o fundo da música, ícones com contraste, sem véu forçado. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[33],qualifiers="w390dp-h844dp")
@LooperMode(LooperMode.Mode.PAUSED)
class PlayerSystemBarsTest {
    @Test fun iconContrastFollowsTheMusicBackground(){
        assertFalse("fundo escuro = ícones claros",PlayerSystemBars.lightIcons(Color(0xff183c45)))
        assertFalse(PlayerSystemBars.lightIcons(Color.Black))
        assertTrue("fundo claro = ícones escuros",PlayerSystemBars.lightIcons(Color(0xffd9e9ed)))
        assertTrue(PlayerSystemBars.lightIcons(Color.White))
    }

    @Test fun playerWindowDrawsUnderTransparentBarsWithoutForcedScrim(){
        val intent=Intent(RuntimeEnvironment.getApplication(),OndaPlayerActivity::class.java).putExtra("theme","dark").putExtra("motion",false)
        val controller=Robolectric.buildActivity(OndaPlayerActivity::class.java,intent).setup()
        try{
            val window=controller.get().window
            assertEquals("barra de status transparente",AndroidColor.TRANSPARENT,window.statusBarColor)
            assertEquals("barra de navegação transparente",AndroidColor.TRANSPARENT,window.navigationBarColor)
            assertFalse(window.isStatusBarContrastEnforced);assertFalse(window.isNavigationBarContrastEnforced)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            val bars=WindowCompat.getInsetsController(window,window.decorView)
            assertFalse("tema escuro: ícones claros",bars.isAppearanceLightStatusBars)
            assertFalse(bars.isAppearanceLightNavigationBars)
        }finally{controller.pause().stop().destroy()}
    }
}
