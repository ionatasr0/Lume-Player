package com.interbus.ondaplayer

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.interbus.ondaplayer.data.LibraryRepository
import com.interbus.ondaplayer.data.LibraryState
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.data.UserStore
import com.interbus.ondaplayer.playback.Playback
import com.interbus.ondaplayer.ui.ArtCache
import com.interbus.ondaplayer.ui.OndaApp
import com.interbus.ondaplayer.ui.OndaLook
import com.interbus.ondaplayer.ui.OndaEntrance
import com.interbus.ondaplayer.ui.playLaunchExit
import com.interbus.ondaplayer.ui.VaultAuth
import com.interbus.ondaplayer.ui.OndaTheme

class MainActivity : ComponentActivity() {

    private companion object {
        /** Quanto o ícone do splash espera, no máximo, a biblioteca carregar antes de sair. */
        const val SPLASH_HOLD_MS = 1100L

        /** Limite total, contando a montagem da primeira tela depois que a biblioteca chega. */
        const val SPLASH_MAX_MS = 2000L
    }

    private val audioPermission: String
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE

    private val requestPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        // Liberou as fotos agora: esquece as capas que "não existiam".
        if (result[Manifest.permission.READ_MEDIA_IMAGES] == true) ArtCache.clear()
        LibraryRepository.start(this, result[audioPermission] == true || hasAudioPermission())
    }

    private fun hasAudioPermission() =
        ContextCompat.checkSelfPermission(this, audioPermission) == PackageManager.PERMISSION_GRANTED

    private fun askPermissions() {
        val wanted = buildList {
            add(audioPermission)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
                add(Manifest.permission.READ_MEDIA_IMAGES)
            }
        }
        requestPermissions.launch(wanted.toTypedArray())
    }

    /** Quem já usava o app é perguntado uma vez só sobre as fotos (para as capas das pastas). */
    private fun askCoverPermissionOnce() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val prefs = getSharedPreferences("onda_permissions", MODE_PRIVATE)
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES) ==
            PackageManager.PERMISSION_GRANTED
        if (granted || prefs.getBoolean("asked_images", false)) return
        prefs.edit().putBoolean("asked_images", true).apply()
        requestPermissions.launch(arrayOf(Manifest.permission.READ_MEDIA_IMAGES))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        val coldStart = savedInstanceState == null
        val startedAt = SystemClock.uptimeMillis()
        // Abertura de uma coisa só: o splash do sistema (o ícone) segura até a biblioteca carregar
        // (no máximo SPLASH_HOLD_MS), e o próprio ícone sai animado, em vez de um segundo logo dentro do app.
        // Com a biblioteca pronta, espera também a primeira tela ser montada: em aparelho fraco isso
        // prende a thread por tempo suficiente para a animação inteira passar sem aparecer.
        if (coldStart) OndaEntrance.composed = false
        splash.setKeepOnScreenCondition {
            val waited = SystemClock.uptimeMillis() - startedAt
            coldStart && OndaLook.animations && when (LibraryRepository.state.value) {
                LibraryState.Loading -> waited < SPLASH_HOLD_MS
                is LibraryState.Ready -> !OndaEntrance.composed && waited < SPLASH_MAX_MS
                LibraryState.NoPermission -> false
            }
        }
        splash.setOnExitAnimationListener { provider ->
            if (coldStart && OndaLook.animations) {
                playLaunchExit(provider) { OndaEntrance.go = true }
            } else {
                OndaEntrance.go = true
                provider.remove()
            }
        }
        super.onCreate(savedInstanceState)
        // Ao recriar a tela (girar, restaurar) nada de entrada; na abertura, o sinal vem do splash.
        OndaEntrance.go = !coldStart
        // Rede de segurança: se o sistema não chamar a saída do splash, a tela não pode ficar escondida.
        lifecycleScope.launch {
            delay(SPLASH_MAX_MS + 1500)
            OndaEntrance.go = true
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        pickFastestRefreshRate()
        OndaSettings.init(this)
        UserStore.init(this)
        com.interbus.ondaplayer.data.ListeningStats.init(this)
        OndaLook.sync(OndaSettings.appearance.value, OndaSettings.lightMode.value)

        if (hasAudioPermission()) {
            LibraryRepository.start(this, true)
            if (savedInstanceState == null && OndaSettings.onboarded.value) askCoverPermissionOnce()
        }
        // Na primeira abertura, a permissão é pedida dentro do tutorial de boas-vindas.
        else if (savedInstanceState == null && OndaSettings.onboarded.value) askPermissions()
        else LibraryRepository.start(this, false)

        handleIntent(intent)

        // Tema mudou: os widgets da tela inicial trocam de cor junto.
        lifecycleScope.launch {
            OndaSettings.appearance.map { it.theme }.distinctUntilChanged().drop(1).collect {
                com.interbus.ondaplayer.widget.OndaWidgetBridge.refresh(this@MainActivity)
            }
        }
        setContent {
            OndaTheme {
                OndaApp(onRequestPermission = ::askPermissions)
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: android.content.Intent?) {
        intent?.getStringExtra(com.interbus.ondaplayer.widget.EXTRA_SHORTCUT)?.let { Playback.pendingShortcut = it }
        if (intent?.action == android.content.Intent.ACTION_VIEW && intent.data != null) {
            // Áudio aberto de outro app (chat, e-mail...): o OndaApp salva na biblioteca e toca.
            Playback.pendingOpen = intent.data
            intent.data = null
        }
        if (intent?.action == android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) {
            Playback.pendingSearch = intent.getStringExtra(android.app.SearchManager.QUERY).orEmpty()
        }
    }

    override fun onStart() {
        super.onStart()
        Playback.connect(this)
    }

    override fun onResume() {
        super.onResume()
        // Voltou das configurações do sistema com a permissão concedida.
        if (hasAudioPermission() && LibraryRepository.state.value is com.interbus.ondaplayer.data.LibraryState.NoPermission) {
            LibraryRepository.start(this, true)
        }
    }

    override fun onStop() {
        super.onStop()
        OndaSettings.flushLabs()
        // O Lume Vault tranca sempre que o app sai da tela.
        if (!isChangingConfigurations && !VaultAuth.inProgress) OndaSettings.setVaultLocked(true)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // Fora da tela, devolve a maior parte da memória das capas: com 4 GB de RAM, app pesado em
        // segundo plano é o primeiro que o sistema fecha. As miniaturas voltam do disco.
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) ArtCache.trim()
    }

    override fun onDestroy() {
        if (!isChangingConfigurations) Playback.release()
        super.onDestroy()
    }

    /**
     * Pede a tela na taxa mais alta que ela tem (120 Hz no M34), na mesma resolução.
     * O sistema ainda pode baixar quando a tela fica parada, para poupar bateria.
     */
    private fun pickFastestRefreshRate() {
        val d = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display else @Suppress("DEPRECATION") windowManager.defaultDisplay
        d ?: return
        val cur = d.mode
        val best = d.supportedModes
            .filter { it.physicalWidth == cur.physicalWidth && it.physicalHeight == cur.physicalHeight }
            .maxByOrNull { it.refreshRate } ?: return
        window.attributes = window.attributes.also {
            it.preferredDisplayModeId = best.modeId
            it.preferredRefreshRate = best.refreshRate
        }
    }
}
