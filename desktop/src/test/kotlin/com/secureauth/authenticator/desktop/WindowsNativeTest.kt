package com.secureauth.authenticator.desktop

import com.secureauth.authenticator.desktop.platform.AppPaths
import com.secureauth.authenticator.desktop.platform.WindowsNative
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.awt.GraphicsEnvironment
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import javax.swing.JFrame
import javax.swing.SwingUtilities

/** Exercises the Win32 calls for real. Runs only on Windows (the CI build runs it). */
class WindowsNativeTest {
    @Test
    fun clipboardAndCaptureProtection() {
        assumeTrue(AppPaths.isWindows)
        assumeFalse(GraphicsEnvironment.isHeadless())
        lateinit var frame: JFrame
        SwingUtilities.invokeAndWait {
            frame = JFrame("test").apply { setSize(200, 120); isVisible = true }
        }
        try {
            WindowsNative.ownerWindow = frame
            val seq = WindowsNative.copySensitiveText("123456")
            assertNotNull("SetClipboardData failed", seq)
            val text = Toolkit.getDefaultToolkit().systemClipboard.getData(DataFlavor.stringFlavor)
            assertEquals("123456", text)
            assertEquals(seq, WindowsNative.clipboardSequence())
            assertTrue(WindowsNative.clearClipboard())

            // The app's own auto-clear must recognise its copy and empty the clipboard.
            val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default)
            val clip = com.secureauth.authenticator.desktop.platform.SecureClipboard(scope)
            clip.copy("654321", 0)
            clip.clearIfOurs()
            val after = runCatching { Toolkit.getDefaultToolkit().systemClipboard.getData(DataFlavor.stringFlavor) as String }.getOrDefault("")
            assertEquals("", after)
            scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
            assertTrue(WindowsNative.setCaptureProtection(frame, true))
            assertTrue(WindowsNative.setCaptureProtection(frame, false))
            assertTrue(AppPaths.dataDir.path.contains("SecureAuthenticator"))
        } finally {
            WindowsNative.ownerWindow = null
            SwingUtilities.invokeAndWait { frame.dispose() }
        }
    }
}
