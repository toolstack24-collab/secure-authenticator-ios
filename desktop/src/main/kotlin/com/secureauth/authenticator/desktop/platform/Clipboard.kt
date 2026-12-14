package com.secureauth.authenticator.desktop.platform

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection

/**
 * Copies codes and clears them again after a delay, but only if the clipboard still holds our
 * code (so we never wipe something the user copied afterwards). On Windows the code is marked
 * as excluded from clipboard history and cloud clipboard.
 */
class SecureClipboard(private val scope: CoroutineScope) {
    private var clearJob: Job? = null
    private var lastCopied: String? = null
    private var lastSequence: Int? = null

    fun copy(text: String, clearAfterSeconds: Int) {
        lastSequence = WindowsNative.copySensitiveText(text)
        if (lastSequence == null) {
            Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
        }
        lastCopied = text
        clearJob?.cancel()
        if (clearAfterSeconds > 0) {
            clearJob = scope.launch {
                delay(clearAfterSeconds * 1000L)
                clearIfOurs()
            }
        }
    }

    /** Clears the clipboard now if it still holds the last copied code. */
    fun clearIfOurs() {
        val ours = lastCopied ?: return
        val seq = lastSequence
        val cb = Toolkit.getDefaultToolkit().systemClipboard
        // Ours if nothing has changed the clipboard since, or if it still holds exactly our code.
        val unchanged = seq != null && WindowsNative.clipboardSequence() == seq
        val sameText = unchanged || runCatching { cb.getData(DataFlavor.stringFlavor) as? String }.getOrNull() == ours
        if (unchanged || sameText) {
            if (!(seq != null && WindowsNative.clearClipboard())) cb.setContents(StringSelection(""), null)
        }
        lastCopied = null
        lastSequence = null
    }

    /** Reads text from the clipboard (used for pasting otpauth:// links). */
    fun readText(): String? = runCatching {
        Toolkit.getDefaultToolkit().systemClipboard.getData(DataFlavor.stringFlavor) as? String
    }.getOrNull()
}
