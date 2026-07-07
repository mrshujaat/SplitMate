package com.splitmate.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.io.File

/**
 * Stores profile photos and receipt photos in the app's private storage on
 * THIS phone only. Images are deliberately never uploaded or synced — the
 * shared Drive file stays a small, fast JSON.
 */
object ImageStore {

    /** Bumped after every save/delete so Compose UIs reload images. */
    var version by mutableIntStateOf(0)
        private set

    const val KIND_PERSON = "person"
    const val KIND_RECEIPT = "receipt"

    private fun dir(context: Context): File =
        File(context.filesDir, "images").apply { mkdirs() }

    private fun file(context: Context, kind: String, id: String): File =
        File(dir(context), "${kind}_$id.jpg")

    fun exists(context: Context, kind: String, id: String): Boolean =
        file(context, kind, id).exists()

    fun save(context: Context, uri: Uri, kind: String, id: String): Boolean {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                file(context, kind, id).outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: error("Could not open image")
            version++
        }.isSuccess
    }

    fun delete(context: Context, kind: String, id: String) {
        file(context, kind, id).delete()
        version++
    }

    /** Loads a downsampled bitmap so big camera photos never blow up memory. */
    fun load(context: Context, kind: String, id: String, maxDim: Int = 1024): Bitmap? {
        val f = file(context, kind, id)
        if (!f.exists()) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.path, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= maxDim ||
                bounds.outHeight / (sample * 2) >= maxDim
            ) sample *= 2
            BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply {
                inSampleSize = sample
            })
        }.getOrNull()
    }
}
