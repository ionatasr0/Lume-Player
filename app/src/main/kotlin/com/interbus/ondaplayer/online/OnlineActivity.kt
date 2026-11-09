package com.interbus.ondaplayer.online

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.interbus.ondaplayer.ui.OndaTheme
import com.interbus.ondaplayer.ui.OndaType

class OnlineActivity : ComponentActivity() {
    private var input by mutableStateOf("")
    private var selection by mutableStateOf<YouTubeSelection?>(null)
    private var foreground by mutableStateOf(false)
    private var playerGeneration by mutableIntStateOf(0)
    private var invalidLink by mutableStateOf(false)
    private var loadError by mutableStateOf<String?>(null)
    private var playerView: WebView? = null
    private var fullscreenView: FrameLayout? = null
    private var fullscreenCallback: WebChromeClient.CustomViewCallback? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.BLACK),
        )
        if (savedInstanceState == null) {
            openSharedLink(intent)
        } else {
            input = savedInstanceState.getString("input").orEmpty()
            selection = savedInstanceState.getString("selection")?.let { YouTubeSelection.parse(it) }
        }
        setContent { OndaTheme { OnlineScreen() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openSharedLink(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("input", input)
        outState.putString("selection", selection?.watchUrl)
        super.onSaveInstanceState(outState)
    }

    override fun onStart() {
        super.onStart()
        foreground = true
    }

    override fun onStop() {
        closeFullscreen()
        playerView?.run {
            onPause()
            stopLoading()
            loadUrl("about:blank")
        }
        foreground = false
        playerGeneration++
        super.onStop()
    }

    private fun openSharedLink(intent: Intent) {
        if (intent.action != Intent.ACTION_SEND) return
        input = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.take(4096).orEmpty()
        openInput()
    }

    private fun openInput() {
        val target = YouTubeSelection.parse(input)
        closeFullscreen()
        invalidLink = target == null
        loadError = null
        selection = target
        playerGeneration++
    }

    private fun clearSelection() {
        closeFullscreen()
        selection = null
        loadError = null
    }

    @Composable
    private fun OnlineScreen() {
        val target = selection
        BackHandler(enabled = target != null) {
            if (fullscreenView != null) closeFullscreen() else clearSelection()
        }
        Surface(modifier = Modifier.fillMaxSize()) {
            if (target == null) {
                Column(
                    modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)
                        .imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text("Onda Online", style = OndaType.Display)
                    Text("Abra um vídeo ou uma playlist do YouTube.", style = OndaType.Body)
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it.take(4096); invalidLink = false },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Link ou ID do vídeo") },
                        singleLine = true,
                        isError = invalidLink,
                        supportingText = {
                            Text(if (invalidLink) "Confira se o link é de um vídeo ou playlist do YouTube."
                            else "Você também pode compartilhar um link com o Onda Online.")
                        },
                    )
                    Button(onClick = ::openInput, enabled = input.isNotBlank()) { Text("Abrir link") }
                    TextButton(onClick = {
                        val query = input.trim()
                        val url = if (query.isEmpty()) "https://www.youtube.com/"
                        else "https://www.youtube.com/results?search_query=" + Uri.encode(query)
                        openExternal(Uri.parse(url))
                    }) { Text("Buscar no YouTube") }
                }
            } else {
                Column(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = ::clearSelection) { Text("Trocar link") }
                        TextButton(onClick = { openExternal(Uri.parse(target.watchUrl)) }) { Text("Abrir no YouTube") }
                    }
                    val error = loadError
                    if (error != null) {
                        Column(modifier = Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(error, style = OndaType.Body)
                            Button(onClick = { loadError = null; playerGeneration++ }) { Text("Tentar de novo") }
                        }
                    } else if (foreground) {
                        Surface(color = Color.Black, modifier = Modifier.fillMaxWidth().weight(1f)) {
                            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                if (maxWidth < 200.dp || maxHeight < 200.dp) {
                                    Text("Aumente a janela para abrir o player do YouTube.")
                                } else {
                                    key(target, playerGeneration) {
                                        AndroidView(
                                            factory = { createPlayer(target) },
                                            modifier = Modifier.fillMaxSize(),
                                            onRelease = { view ->
                                                if (playerView === view) playerView = null
                                                view.stopLoading()
                                                view.destroy()
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createPlayer(target: YouTubeSelection): WebView {
        val player = WebView(this)
        playerView = player
        player.setBackgroundColor(AndroidColor.BLACK)
        player.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = true
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
        player.webChromeClient = object : WebChromeClient() {
            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                if (!foreground || fullscreenView != null) {
                    callback.onCustomViewHidden()
                    return
                }
                val root = findViewById<FrameLayout>(android.R.id.content)
                val overlay = FrameLayout(this@OnlineActivity).apply {
                    setBackgroundColor(AndroidColor.BLACK)
                    addView(view, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
                }
                root.addView(overlay, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
                fullscreenView = overlay
                fullscreenCallback = callback
            }

            override fun onHideCustomView() = closeFullscreen()
        }
        player.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame) return false
                val url = request.url
                val isEmbed = url.path == "/embed" || url.path?.startsWith("/embed/") == true
                if (url.scheme == "https" && url.host == "www.youtube.com" && isEmbed) return false
                if (request.hasGesture() && (url.scheme == "https" || url.scheme == "http")) openExternal(url)
                return true
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (view === playerView && foreground && request.isForMainFrame) {
                    loadError = "Não foi possível carregar o player do YouTube. Confira a conexão."
                }
            }

            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, error: WebResourceResponse) {
                if (view === playerView && foreground && request.isForMainFrame) {
                    loadError = "O YouTube retornou HTTP ${error.statusCode} ao carregar o player."
                }
            }
        }
        player.loadUrl(target.embedUrl, mapOf("Referer" to "https://$packageName/"))
        return player
    }

    private fun closeFullscreen() {
        val overlay = fullscreenView ?: return
        fullscreenView = null
        findViewById<FrameLayout>(android.R.id.content).removeView(overlay)
        overlay.removeAllViews()
        val callback = fullscreenCallback
        fullscreenCallback = null
        callback?.onCustomViewHidden()
    }

    private fun openExternal(uri: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "Nenhum app disponível para abrir esse link.", Toast.LENGTH_SHORT).show()
        }
    }
}
