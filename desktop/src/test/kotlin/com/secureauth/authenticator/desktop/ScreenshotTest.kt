package com.secureauth.authenticator.desktop

import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.secureauth.authenticator.desktop.ui.SetupScreen
import com.secureauth.authenticator.desktop.ui.UnlockScreen
import com.secureauth.authenticator.domain.model.NewAccount
import com.secureauth.authenticator.domain.model.OtpAlgorithm
import com.secureauth.authenticator.domain.model.OtpType
import com.secureauth.authenticator.otp.Base32
import com.secureauth.authenticator.ui.components.AppBackground
import com.secureauth.authenticator.ui.theme.SecureAuthTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Renders each screen off-screen to PNG. Runs only with -Pscreenshots=<dir>; never part of the normal suite. */
class ScreenshotTest {
    private val outDir = System.getProperty("screenshots").orEmpty()

    private fun shot(name: String, dark: Boolean = true, content: @Composable () -> Unit) {
        val scene = ImageComposeScene(1120, 780, Density(1f)) {
            SecureAuthTheme(darkTheme = dark) { AppBackground { content() } }
        }
        try {
            var t = 0L
            repeat(6) { scene.render(t); t += 300_000_000L; Thread.sleep(80) }
            val img = scene.render(t)
            File(outDir, "$name.png").writeBytes(img.encodeToData(EncodedImageFormat.PNG)!!.bytes)
        } finally {
            scene.close()
        }
    }

    @Test
    fun renderScreens() {
        assumeTrue(outDir.isNotEmpty())
        File(outDir).mkdirs()
        val dir = Files.createTempDirectory("sa-shots").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val state = AppState(dir, scope, APP_VERSION)
            shot("01_setup") { SetupScreen(state) }
            runBlocking { check(state.createVault("Correct-Horse-9".toCharArray(), "Correct-Horse-9".toCharArray()) == null) }
            fun sec(s: String) = Base32.decode(s)
            runBlocking {
                state.addAccount(NewAccount("GitHub", "alice@example.com", sec("JBSWY3DPEHPK3PXP"), favorite = true, iconKey = "code"))
                state.addAccount(NewAccount("Google", "alice@gmail.com", sec("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"), iconKey = "mail"))
                state.addAccount(NewAccount("Microsoft", "alice@outlook.com", sec("KRSXG5CTMVRXEZLUKN2XAZLSKNSWG4TFOQ"), algorithm = OtpAlgorithm.SHA256, digits = 8, iconKey = "work"))
                state.addAccount(NewAccount("Bank", "Checking", sec("MFRGGZDFMZTWQ2LKNNWG23TPOBYXE43U"), iconKey = "bank", colorArgb = 0xFF18C99A))
                state.addAccount(NewAccount("AWS", "root", sec("ONSWG4TFORZWK3DFMFRGGZDF"), iconKey = "cloud"))
                state.addAccount(NewAccount("VPN", "office", sec("NBSWY3DPO5XXE3DEEBQWE4TB"), type = OtpType.HOTP, counter = 3, iconKey = "key"))
            }
            Thread.sleep(1200)
            Thread.sleep(2000) // let the "Account added" toast expire
            // Render early in a 30-second window so codes aren't shown in the "about to expire" colour.
            while ((System.currentTimeMillis() / 1000) % 30 !in 2..10) Thread.sleep(200)
            shot("02_accounts") { Shell(state, { it() }) }
            shot("03_accounts_light", dark = false) { Shell(state, { it() }) }
            shot("04_add") { Shell(state, { it() }, Screen.Add) }
            shot("05_edit") { Shell(state, { it() }, Screen.Edit(state.accounts.first().id)) }
            shot("06_backup") { Shell(state, { it() }, Screen.Backup) }
            shot("07_settings") { Shell(state, { it() }, Screen.Settings) }
            state.lock()
            shot("08_locked") { UnlockScreen(state) }
        } finally {
            scope.cancel()
            dir.deleteRecursively()
        }
    }
}
