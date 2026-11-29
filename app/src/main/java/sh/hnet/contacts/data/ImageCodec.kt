package sh.hnet.contacts.data

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ImageDecoder
import androidx.core.graphics.applyCanvas
import androidx.core.graphics.createBitmap
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import kotlin.math.max

/** Photos from files (SPEC §10.4): any format the platform decodes, as a JPEG whose longer side is at most the size asked for. */
object ImageCodec {
    private const val QUALITY = 90

    /** Null when the bytes aren't an image the platform knows. */
    fun jpeg(bytes: ByteArray, maxSide: Int): ByteArray? = try {
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
            val longer = max(info.size.width, info.size.height)
            if (longer > maxSide) decoder.setTargetSize(info.size.width * maxSide / longer, info.size.height * maxSide / longer)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        // JPEG has no transparency: a logo's clear background would come out black (the code review of 29 Nov 2026)
        val opaque = if (bitmap.hasAlpha()) createBitmap(bitmap.width, bitmap.height).applyCanvas { drawColor(Color.WHITE); drawBitmap(bitmap, 0f, 0f, null) } else bitmap
        ByteArrayOutputStream().use { out ->
            opaque.compress(Bitmap.CompressFormat.JPEG, QUALITY, out)
            if (opaque !== bitmap) opaque.recycle()
            bitmap.recycle()
            out.toByteArray()
        }
    } catch (_: Exception) {
        null
    }
}
