package com.interbus.ondaplayer.ui

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.ContextWrapper
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

/**
 * Desbloqueio do Lume Vault com o bloqueio do aparelho: digital, rosto, PIN, padrão ou senha.
 * Android 11+: BiometricPrompt do sistema. Android 8–10: a tela de confirmação do bloqueio.
 */
object VaultAuth {
    /** A tela de confirmação do Android 8–10 tira o app da frente; não trancar nessa hora. */
    @Volatile var inProgress = false

    fun isDeviceSecure(context: Context): Boolean =
        (context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager)?.isDeviceSecure == true
}

/** Devolve a função que pede o desbloqueio. [onResult] recebe true se a pessoa confirmou. */
@Composable
fun rememberVaultUnlock(onResult: (Boolean) -> Unit): () -> Unit {
    val context = LocalContext.current
    val legacy = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        VaultAuth.inProgress = false
        onResult(r.resultCode == Activity.RESULT_OK)
    }
    return unlock@{
        if (!VaultAuth.isDeviceSecure(context)) {
            onResult(false)
            return@unlock
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val prompt = BiometricPrompt.Builder(context)
                .setTitle("Abrir o Lume Vault")
                .setSubtitle("Use o desbloqueio do aparelho")
                .setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL,
                )
                .build()
            prompt.authenticate(
                CancellationSignal(),
                ContextCompat.getMainExecutor(context),
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onResult(true)
                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = onResult(false)
                },
            )
        } else {
            val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            @Suppress("DEPRECATION")
            val intent = km?.createConfirmDeviceCredentialIntent("Abrir o Lume Vault", "Use o desbloqueio do aparelho")
            if (intent == null || context.findActivity() == null) {
                onResult(false)
            } else {
                VaultAuth.inProgress = true
                legacy.launch(intent)
            }
        }
    }
}

private fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}
