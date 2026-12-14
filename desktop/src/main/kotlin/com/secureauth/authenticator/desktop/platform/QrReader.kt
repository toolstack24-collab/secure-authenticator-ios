package com.secureauth.authenticator.desktop.platform

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.NotFoundException
import com.google.zxing.client.j2se.BufferedImageLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.multi.qrcode.QRCodeMultiReader
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.awt.Robot
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/** Finds QR codes on screen or in image files. Everything runs locally; images are never saved. */
object QrReader {
    private val hints = mapOf(
        DecodeHintType.TRY_HARDER to true,
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
    )

    fun decode(image: BufferedImage): List<String> = try {
        val bitmap = BinaryBitmap(HybridBinarizer(BufferedImageLuminanceSource(image)))
        QRCodeMultiReader().decodeMultiple(bitmap, hints).mapNotNull { it.text }.distinct()
    } catch (e: NotFoundException) {
        emptyList()
    } catch (e: Exception) {
        emptyList()
    }

    fun decodeFile(file: File): List<String> {
        if (file.length() > 30L * 1024 * 1024) return emptyList()
        val img = runCatching { ImageIO.read(file) }.getOrNull() ?: return emptyList()
        return decode(img)
    }

    /** Captures every monitor and returns the QR codes found (the app window should be hidden first). */
    fun scanScreens(): List<String> {
        if (GraphicsEnvironment.isHeadless()) return emptyList()
        val found = LinkedHashSet<String>()
        for (device in GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices) {
            val bounds: Rectangle = device.defaultConfiguration.bounds
            val shot = runCatching { Robot(device).createScreenCapture(bounds) }.getOrNull() ?: continue
            found += decode(shot)
            shot.flush()
        }
        return found.toList()
    }
}
