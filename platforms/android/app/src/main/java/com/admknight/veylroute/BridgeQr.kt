package com.admknight.veylroute

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader

/** Bridge lines from a QR code. Text handling is pure; image decoding runs on-device only. */
internal object BridgeQr {
    private val candidate = Regex("(?:Bridge\\s+)?(?:obfs4|webtunnel)\\s+[^'\"\\n\\r,\\]]+")

    /**
     * The Tor Project's bridge QR codes hold a list such as ['obfs4 …', 'obfs4 …'];
     * others hold plain lines. Returns only lines the strict bridge validator accepts.
     */
    fun extract(text: String): List<String> {
        require(text.length <= 32768) { "QR code content is too long." }
        val lines = candidate.findAll(text).map { it.value.trim() }.toList()
        val valid = lines.mapNotNull { line -> runCatching { BridgePolicy.parse(line) }.getOrNull()?.firstOrNull() }.distinct()
        require(valid.isNotEmpty()) { "No valid obfs4 or WebTunnel bridge found in this QR code." }
        return valid.take(BridgeAssist.MAX_LINES)
    }

    fun decode(context: Context, uri: Uri): String {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val longest = maxOf(info.size.width, info.size.height)
            if (longest > 2048) { val s = 2048f / longest; decoder.setTargetSize((info.size.width * s).toInt(), (info.size.height * s).toInt()) }
        }.copy(Bitmap.Config.ARGB_8888, false)
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val binary = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(bitmap.width, bitmap.height, pixels)))
        val hints = mapOf(DecodeHintType.TRY_HARDER to true, DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE))
        return QRCodeReader().decode(binary, hints).text
    }
}
