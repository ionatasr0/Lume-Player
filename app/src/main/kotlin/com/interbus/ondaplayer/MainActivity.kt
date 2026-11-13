package com.interbus.ondaplayer

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.interbus.ondaplayer.data.LibraryRepository
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.data.UserStore
import com.interbus.ondaplayer.playback.Playback
import com.interbus.ondaplayer.ui.OndaApp
import com.interbus.ondaplayer.ui.OndaLook
import com.interbus.ondaplayer.ui.VaultAuth
import com.interbus.ondaplayer.ui.OndaTheme

class MainActivity : ComponentActivity() {

    private val audioPermission: String
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE

    private val requestPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        LibraryRepository.start(this, result[audioPermission] == true || hasAudioPermission())
    }

    private fun hasAudioPermission() =
        ContextCompat.checkSelfPermission(this, audioPermission) == PackageManager.PERMISSION_GRANTED

    private fun askPermissions() {
        val wanted = buildList {
            add(audioPermission)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        requestPermissions.launch(wanted.toTypedArray())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        OndaSettings.init(this)
        UserStore.init(this)
        OndaLook.sync(OndaSettings.appearance.value, OndaSettings.lightMode.value)
        com.interbus.ondaplayer.online.OnlineQuality.attach(this)
        com.interbus.ondaplayer.data.OnlineStore.init(this)
        com.interbus.ondaplayer.data.AccountStore.init(this)
        com.interbus.ondaplayer.flow.FlowStore.init(this)

        if (hasAudioPermission()) LibraryRepository.start(this, true)
        else if (savedInstanceState == null) askPermissions()
        else LibraryRepository.start(this, false)

        handleIntent(intent)

        setContent {
            OndaTheme { OndaApp(onRequestPermission = ::askPermissions) }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: android.content.Intent?) {
        when (intent?.action) {
            android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH ->
                Playback.pendingSearch = intent.getStringExtra(android.app.SearchManager.QUERY).orEmpty()
            // Link do YouTube/YouTube Music compartilhado com o Onda: abre no player nativo.
            android.content.Intent.ACTION_SEND ->
                intent.getCharSequenceExtra(android.content.Intent.EXTRA_TEXT)?.toString()?.take(4096)?.let { Playback.pendingOnlineLink = it }
            android.content.Intent.ACTION_VIEW ->
                intent.dataString?.take(4096)?.let { Playback.pendingOnlineLink = it }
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
        // O Onda Vault tranca sempre que o app sai da tela.
        if (!isChangingConfigurations && !VaultAuth.inProgress) OndaSettings.setVaultLocked(true)
        if (!isChangingConfigurations) Playback.release()
    }
}
