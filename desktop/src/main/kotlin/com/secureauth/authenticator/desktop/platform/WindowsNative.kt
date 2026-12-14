package com.secureauth.authenticator.desktop.platform

import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.platform.win32.WinDef
import com.sun.jna.win32.StdCallLibrary
import com.sun.jna.win32.W32APIOptions
import java.awt.Component

/** Win32 functions not covered by jna-platform's predefined interfaces. */
@Suppress("FunctionName")
private interface User32Ex : StdCallLibrary {
    fun SetWindowDisplayAffinity(hWnd: WinDef.HWND, dwAffinity: Int): Boolean
    fun OpenClipboard(hWndNewOwner: WinDef.HWND?): Boolean
    fun CloseClipboard(): Boolean
    fun EmptyClipboard(): Boolean
    fun SetClipboardData(uFormat: Int, hMem: Pointer?): Pointer?
    fun GetClipboardSequenceNumber(): Int
    fun RegisterClipboardFormatW(lpszFormat: com.sun.jna.WString): Int

    companion object {
        val INSTANCE: User32Ex by lazy { Native.load("user32", User32Ex::class.java, W32APIOptions.DEFAULT_OPTIONS) }
    }
}

@Suppress("FunctionName")
private interface Kernel32Ex : StdCallLibrary {
    fun GlobalAlloc(uFlags: Int, dwBytes: Long): Pointer?
    fun GlobalLock(hMem: Pointer): Pointer?
    fun GlobalUnlock(hMem: Pointer): Boolean
    fun GlobalFree(hMem: Pointer): Pointer?

    companion object {
        val INSTANCE: Kernel32Ex by lazy { Native.load("kernel32", Kernel32Ex::class.java, W32APIOptions.DEFAULT_OPTIONS) }
    }
}

object WindowsNative {
    /** The app window. The clipboard must be opened with a real owner window, or Windows rejects SetClipboardData. */
    @Volatile var ownerWindow: Component? = null

    private fun ownerHwnd(): WinDef.HWND? = ownerWindow?.let { w ->
        runCatching { WinDef.HWND(Native.getComponentPointer(w)) }.getOrNull()
    }

    private const val WDA_NONE = 0x0
    private const val WDA_EXCLUDEFROMCAPTURE = 0x11
    private const val WDA_MONITOR = 0x1
    private const val CF_UNICODETEXT = 13
    private const val GMEM_MOVEABLE = 0x0002

    /**
     * Excludes the window from screenshots, screen recording and screen sharing
     * (Windows 10 2004 or later; older versions show it as a black rectangle instead).
     * Returns false if the call failed.
     */
    fun setCaptureProtection(window: Component, enabled: Boolean): Boolean {
        if (!AppPaths.isWindows) return false
        return runCatching {
            val hwnd = WinDef.HWND(Native.getComponentPointer(window))
            val u = User32Ex.INSTANCE
            if (!enabled) return@runCatching u.SetWindowDisplayAffinity(hwnd, WDA_NONE)
            u.SetWindowDisplayAffinity(hwnd, WDA_EXCLUDEFROMCAPTURE) || u.SetWindowDisplayAffinity(hwnd, WDA_MONITOR)
        }.getOrDefault(false)
    }

    /**
     * Puts [text] on the clipboard with the formats that tell Windows not to keep it in
     * clipboard history (Win+V), not to sync it to other devices, and that clipboard monitors
     * should ignore it. Returns the clipboard sequence number, or null if this failed.
     */
    fun copySensitiveText(text: String): Int? {
        if (!AppPaths.isWindows) return null
        return runCatching {
            val u = User32Ex.INSTANCE
            val owner = ownerHwnd() ?: return@runCatching null
            var opened = false
            for (attempt in 0 until 10) {
                if (u.OpenClipboard(owner)) { opened = true; break }
                Thread.sleep(20)
            }
            if (!opened) return@runCatching null
            val ok = try {
                if (!u.EmptyClipboard()) return@runCatching null
                val chars = text.toCharArray()
                val bytes = (chars.size + 1) * 2L
                val hText = globalWithBytes(bytes) { p -> p.write(0, chars, 0, chars.size); p.setChar(chars.size * 2L, '\u0000') }
                    ?: return@runCatching null
                if (u.SetClipboardData(CF_UNICODETEXT, hText) == null) return@runCatching null
                fun dword(name: String, value: Int) {
                    val fmt = u.RegisterClipboardFormatW(com.sun.jna.WString(name))
                    if (fmt != 0) globalWithBytes(4) { it.setInt(0, value) }?.let { u.SetClipboardData(fmt, it) }
                }
                dword("CanIncludeInClipboardHistory", 0)
                dword("CanUploadToCloudClipboard", 0)
                val exclude = u.RegisterClipboardFormatW(com.sun.jna.WString("ExcludeClipboardContentFromMonitorProcessing"))
                if (exclude != 0) globalWithBytes(1) { it.setByte(0, 0) }?.let { u.SetClipboardData(exclude, it) }
                true
            } finally {
                u.CloseClipboard()
            }
            // Read the sequence number only after closing: Windows advances it when the clipboard closes.
            if (ok) u.GetClipboardSequenceNumber() else null
        }.getOrNull()
    }

    fun clipboardSequence(): Int? =
        if (AppPaths.isWindows) runCatching { User32Ex.INSTANCE.GetClipboardSequenceNumber() }.getOrNull() else null

    /** Empties the clipboard. */
    fun clearClipboard(): Boolean {
        if (!AppPaths.isWindows) return false
        return runCatching {
            val u = User32Ex.INSTANCE
            if (!u.OpenClipboard(ownerHwnd())) return@runCatching false
            try { u.EmptyClipboard() } finally { u.CloseClipboard() }
        }.getOrDefault(false)
    }

    private fun globalWithBytes(size: Long, fill: (Pointer) -> Unit): Pointer? {
        val k = Kernel32Ex.INSTANCE
        val h = k.GlobalAlloc(GMEM_MOVEABLE, size) ?: return null
        val p = k.GlobalLock(h) ?: run { k.GlobalFree(h); return null }
        try {
            fill(p)
        } finally {
            k.GlobalUnlock(h)
        }
        return h
    }

}
