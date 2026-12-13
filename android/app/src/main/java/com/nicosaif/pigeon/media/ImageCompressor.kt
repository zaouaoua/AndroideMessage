package com.nicosaif.pigeon.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlin.math.max
import kotlin.math.min

/**
 * Réduit une photo avant l'envoi : côté le plus long limité à [MAX_SIDE] px, JPEG qualité
 * [QUALITY], orientation EXIF appliquée aux pixels (le fichier produit n'a plus besoin d'EXIF).
 */
class ImageCompressor @Inject constructor() {

    suspend fun compress(source: File, target: File) = withContext(Dispatchers.IO) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(source.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Image illisible")

        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight, MAX_SIDE)
        }
        val decoded = BitmapFactory.decodeFile(source.path, options) ?: throw IOException("Image illisible")
        val orientation = ExifInterface(source).getAttributeInt(
            ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL,
        )
        val scale = min(1f, MAX_SIDE.toFloat() / max(decoded.width, decoded.height))
        val matrix = Matrix().apply {
            postScale(scale, scale)
            applyOrientation(orientation)
        }
        val output = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        target.parentFile?.mkdirs()
        target.outputStream().use { output.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
        if (output !== decoded) output.recycle()
        decoded.recycle()
    }

    private fun Matrix.applyOrientation(orientation: Int) {
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                postRotate(90f)
                postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                postRotate(270f)
                postScale(-1f, 1f)
            }
        }
    }

    companion object {
        const val MAX_SIDE = 1600
        const val QUALITY = 80

        /** Plus grande puissance de 2 qui garde le côté le plus long au moins égal à [maxSide]. */
        fun sampleSizeFor(width: Int, height: Int, maxSide: Int): Int {
            val longest = max(width, height)
            var sample = 1
            while (longest / (sample * 2) >= maxSide) sample *= 2
            return sample
        }
    }
}
