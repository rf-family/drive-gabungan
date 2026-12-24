package io.github.xdrive

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import io.github.xdrive.data.GoogleAuthHelper
import io.github.xdrive.ui.MainViewModel
import io.github.xdrive.ui.screens.AppSheetsHost
import io.github.xdrive.ui.screens.LockScreen
import io.github.xdrive.ui.screens.MainScreen
import io.github.xdrive.ui.theme.XDriveTheme

class MainActivity : FragmentActivity() {

    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        handleOAuthIntent(intent)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (vm.state.value.unlocked && vm.navigateUp()) return
                isEnabled = false
                onBackPressedDispatcher.onBackPressed()
                isEnabled = true
            }
        })

        setContent {
            val state by vm.state.collectAsState()

            LaunchedEffect(state.flagSecure) {
                if (state.flagSecure) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            LaunchedEffect(state.unlocked, state.hasVault, state.bioEnabled) {
                if (!state.unlocked && state.hasVault && state.bioEnabled && !vm.shouldSkipAutoBio) {
                    promptBiometric(forUnlock = true)
                }
                vm.consumeSkipAutoBio()
            }

            XDriveTheme {
                if (!state.unlocked) {
                    LockScreen(
                        state = state,
                        onSetup = { p1, p2, sep, pf -> vm.setupPassword(p1, p2, sep, pf) },
                        onUnlock = { pw -> vm.unlockWithPassword(pw) },
                        onBiometric = { promptBiometric(forUnlock = true) },
                        onReset = { vm.resetAll() }
                    )
                } else {
                    MainScreen(
                        state = state,
                        vm = vm,
                        onOpenUrl = { url -> openExternalUrl(url) }
                    )
                    AppSheetsHost(
                        state = state,
                        vm = vm,
                        onEnableBiometric = { promptBiometric(forUnlock = false) }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleOAuthIntent(intent)
    }

    private fun handleOAuthIntent(intent: Intent?) {
        val data = intent?.data ?: return
        val result = GoogleAuthHelper.parseCallback(data) ?: return
        vm.handleOAuthResult(result)
        // Clear data so configuration changes don't replay OAuth callback
        intent.data = null
    }

    override fun onStop() {
        super.onStop()
        vm.onAppBackgrounded()
    }

    override fun onStart() {
        super.onStart()
        vm.onAppForegrounded()
    }

    private fun promptBiometric(forUnlock: Boolean) {
        val bm = BiometricManager.from(this)
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (bm.canAuthenticate(authenticators) != BiometricManager.BIOMETRIC_SUCCESS) {
            if (!forUnlock) {
                Toast.makeText(
                    this,
                    "Perangkat belum memiliki sidik jari atau kunci layar aktif.",
                    Toast.LENGTH_LONG
                ).show()
            }
            return
        }
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    if (forUnlock) vm.onBiometricSuccess() else vm.enableBiometric()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (!forUnlock && errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                        errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON
                    ) {
                        Toast.makeText(this@MainActivity, errString, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(if (forUnlock) "Buka Drive Gabungan" else "Aktifkan buka cepat")
            .setSubtitle("Verifikasi dengan sidik jari atau kunci layar")
            .setAllowedAuthenticators(authenticators)
            .build()
        prompt.authenticate(info)
    }

    private fun openExternalUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            Toast.makeText(this, "Tidak bisa membuka tautan.", Toast.LENGTH_SHORT).show()
        }
    }
}
