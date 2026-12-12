package com.serena.lumora.data.media

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import java.io.OutputStream

object Media {

    fun capturesDir(ctx: Context): File =
        File(ctx.filesDir, "captures").apply { mkdirs() }

    fun cacheDir(ctx: Context): File =
        File(ctx.cacheDir, "shared").apply { mkdirs() }

    /** Copies an externally referenced image (content:// or file://) into Lumora's private storage. */
    fun importToStorage(ctx: Context, uri: Uri): File? = runCatching {
        val ext = ctx.contentResolver.getType(uri)?.substringAfterLast('/')?.replace("jpeg", "jpg") ?: "jpg"
        val dst = File(capturesDir(ctx), "import_${System.currentTimeMillis()}.$ext")
        ctx.contentResolver.openInputStream(uri).use { input ->
            requireNotNull(input) { "Unreadable stream" }
            dst.outputStream().use { out -> input.copyTo(out) }
        }
        dst
    }.getOrNull()

    /** Publishes the image to the system gallery (Pictures/Lumora) without touching the private original. */
    fun publishToGallery(ctx: Context, file: File, displayName: String = file.name): Uri? = runCatching {
        val values = android.content.ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Lumora")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val resolver = ctx.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        resolver.openOutputStream(uri)?.use { out: OutputStream ->
            FileInputStream(file).use { it.copyTo(out) }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        uri
    }.getOrNull()

    fun uriForFile(ctx: Context, file: File): Uri =
        FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)

    fun shareFile(ctx: Context, file: File, mime: String, title: String = "Share from Lumora") {
        val uri = uriForFile(ctx, file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (Build.VERSION.SDK_INT >= 34) {
                // Safe: explicit file grant for the chosen receiver.
            }
        }
        ctx.startActivity(Intent.createChooser(intent, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun openUrl(ctx: Context, url: String) {
        runCatching {
            ctx.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun decodeScaled(ctx: Context, uri: Uri, maxDim: Int): Bitmap? = runCatching {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        var sample = 1
        while (maxOf(opts.outWidth, opts.outHeight) / sample > maxDim) sample *= 2
        val opts2 = BitmapFactory.Options().apply { inSampleSize = sample }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts2) }
    }.getOrNull()

    fun decodeFile(path: String, maxDim: Int): Bitmap? = runCatching {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, opts)
        var sample = 1
        while (maxOf(opts.outWidth, opts.outHeight) / sample > maxDim) sample *= 2
        BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
    }.getOrNull()
}
