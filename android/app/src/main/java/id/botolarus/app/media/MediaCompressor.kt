package id.botolarus.app.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import id.botolarus.app.core.CryptoBox
import id.botolarus.app.core.MediaAttachment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/** Kompresi foto menjadi WebP kecil (target ≤ 340 KB) sebelum dienkripsi. */
class MediaCompressor(private val context: Context) {

    suspend fun compressImage(uri: Uri): Result<MediaAttachment> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                ?: error("Foto tidak dapat dibuka")
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) error("Berkas bukan gambar yang didukung")

            var sample = 1
            while (bounds.outWidth / sample > 2400 || bounds.outHeight / sample > 2400) sample *= 2
            val decoded = resolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: error("Foto tidak dapat dibaca")

            val orientation = runCatching {
                resolver.openInputStream(uri)?.use {
                    ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
                }
            }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            }
            val oriented = if (matrix.isIdentity) decoded else {
                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            }
            val scale = minOf(1f, MAX_DIMENSION / maxOf(oriented.width, oriented.height).toFloat())
            var current = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    oriented,
                    (oriented.width * scale).toInt().coerceAtLeast(1),
                    (oriented.height * scale).toInt().coerceAtLeast(1),
                    true,
                )
            } else {
                oriented
            }

            var best: ByteArray? = null
            var pass = 0
            var done = false
            while (pass < 3 && !done) {
                var quality = 72
                while (quality >= 28) {
                    val bytes = compressWebp(current, quality)
                    if (best == null || bytes.size < best!!.size) best = bytes
                    if (bytes.size <= MAX_IMAGE_BYTES) {
                        best = bytes
                        done = true
                        break
                    }
                    quality -= 12
                }
                pass += 1
                if (!done) {
                    current = Bitmap.createScaledBitmap(
                        current,
                        (current.width * 0.75f).toInt().coerceAtLeast(64),
                        (current.height * 0.75f).toInt().coerceAtLeast(64),
                        true,
                    )
                }
            }
            val bytes = best ?: error("Kompresi foto gagal")
            if (bytes.size > MAX_IMAGE_BYTES) {
                error("Foto masih ${bytes.size / 1024} KB setelah dikompresi. Pilih foto lain.")
            }
            MediaAttachment(mime = "image/webp", dataB64 = CryptoBox.toBase64(bytes))
        }
    }

    private fun compressWebp(bitmap: Bitmap, quality: Int): ByteArray {
        val out = ByteArrayOutputStream()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, quality, out)
        } else {
            @Suppress("DEPRECATION")
            bitmap.compress(Bitmap.CompressFormat.WEBP, quality, out)
        }
        return out.toByteArray()
    }

    companion object {
        private const val MAX_DIMENSION = 1280f
        private const val MAX_IMAGE_BYTES = 340 * 1024
    }
}
