package dev.valabhi.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.exifinterface.media.ExifInterface
import dev.valabhi.core.NewPage
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

const val MAX_PAGES = 25

/** Turns what the person picked into JPEG files in the cache. */
object Pages {
    private const val LONG_SIDE = 4200

    /** Scanner output and ordinary JPEGs are kept byte for byte; other formats and sideways photos are converted once. */
    suspend fun images(context: Context, uris: List<Uri>): List<File> = withContext(Dispatchers.IO) {
        val dir = fresh(context)
        uris.take(MAX_PAGES).mapIndexed { i, uri ->
            val raw = File(dir, "raw$i")
            (context.contentResolver.openInputStream(uri) ?: throw IOException("That picture could not be opened.")).use { input -> raw.outputStream().use(input::copyTo) }
            val size = size(raw)
            val turn = ExifInterface(raw).rotationDegrees
            val plain = size.mime == "image/jpeg" && turn == 0 && max(size.width, size.height) <= LONG_SIDE && raw.length() <= 15_000_000
            if (plain) raw else {
                val options = BitmapFactory.Options().apply { inSampleSize = max(1, max(size.width, size.height) / LONG_SIDE) }
                val bitmap = BitmapFactory.decodeFile(raw.path, options) ?: throw IOException("That picture could not be read.")
                val scale = minOf(1f, LONG_SIDE.toFloat() / max(bitmap.width, bitmap.height))
                val turned = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postScale(scale, scale); postRotate(turn.toFloat()) }, true)
                save(turned, File(dir, "page$i.jpg")).also { raw.delete() }
            }
        }
    }

    suspend fun pdf(context: Context, uri: Uri): List<File> = withContext(Dispatchers.IO) {
        val dir = fresh(context)
        val copy = File(dir, "in.pdf")
        (context.contentResolver.openInputStream(uri) ?: throw IOException("That PDF could not be opened.")).use { i -> copy.outputStream().use(i::copyTo) }
        try {
            android.os.ParcelFileDescriptor.open(copy, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                PdfRenderer(fd).use { pdf ->
                    if (pdf.pageCount > MAX_PAGES) throw IOException("That PDF has ${pdf.pageCount} pages. Choose one with $MAX_PAGES or fewer.")
                    List(pdf.pageCount) { n ->
                        pdf.openPage(n).use { page ->
                            val scale = 2600f / max(page.width, page.height)
                            val bitmap = Bitmap.createBitmap((page.width * scale).toInt().coerceAtLeast(1), (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                            bitmap.eraseColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                            save(bitmap, File(dir, "page$n.jpg"))
                        }
                    }
                }
            }
        } catch (_: SecurityException) { throw IOException("That PDF is locked with a password.") }
    }

    fun newPages(files: List<File>) = files.map { f -> size(f).let { NewPage(it.width, it.height) { f.inputStream() } } }

    private class Size(val width: Int, val height: Int, val mime: String?)
    private fun size(f: File): Size {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        if (o.outWidth <= 0 || o.outHeight <= 0) throw IOException("That picture could not be read.")
        return Size(o.outWidth, o.outHeight, o.outMimeType)
    }

    private fun save(b: Bitmap, f: File): File { f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }; b.recycle(); return f }
    private fun fresh(context: Context): File {
        val base = File(context.cacheDir, "incoming").apply { deleteRecursively() }
        return File(base, UUID.randomUUID().toString()).apply { mkdirs() }
    }
}

private val bitmaps = object : LruCache<String, ImageBitmap>((Runtime.getRuntime().maxMemory() / 6 / 1024).toInt()) {
    override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4 / 1024
}

/** The picture in [file], no larger than needed for [longSide]. Null while loading. */
@Composable
fun pageBitmap(file: File, longSide: Int): ImageBitmap? {
    val name = "${file.path}@$longSide"
    // produceState keeps its old value when its key changes, which once showed page 1's scan beside page 3's text.
    return key(name) {
        produceState(bitmaps[name], name) {
            if (value == null) value = withContext(Dispatchers.IO) {
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.path, o)
                var sample = 1
                while (max(o.outWidth, o.outHeight) / (sample * 2) >= longSide) sample *= 2
                BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()?.also { bitmaps.put(name, it) }
            }
        }.value
    }
}
