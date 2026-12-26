package at.linuxio.noteket.phone

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import at.linuxio.noteket.data.Files
import at.linuxio.noteket.data.NotReadable
import java.io.FileNotFoundException
import kotlin.math.max

actual typealias Picture = Bitmap

actual val Picture.wide: Int get() = width
actual val Picture.high: Int get() = height
actual val Picture.weight: Int get() = allocationByteCount
actual fun Picture.image(): ImageBitmap = asImageBitmap()
actual fun Picture.part(x: Int, y: Int, width: Int, height: Int): Picture = Bitmap.createBitmap(this, x, y, width, height)

class AndroidImages(private val context: Context) : Images {
    override fun isPdf(uri: Uri) = context.contentResolver.getType(uri) == "application/pdf"

    override fun take(uri: Uri, longest: Int): Taken = try {
        val day = runCatching {
            context.contentResolver.openInputStream(uri)?.use { ExifInterface(it).getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) }?.let(Files::dayOf)
        }.getOrNull()
        val picture = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val have = max(info.size.width, info.size.height)
            if (have > longest) {
                val scale = longest.toDouble() / have
                decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
            }
        }
        Taken(picture, day)
    } catch (e: FileNotFoundException) {
        Log.w("noteket", "cannot open a picture", e)
        throw NotReadable("This file cannot be opened. Is it still there?", e)
    } catch (e: Exception) {
        Log.w("noteket", "cannot take a picture", e)
        throw NotReadable("This file cannot be read as a picture or a PDF.", e)
    } catch (e: OutOfMemoryError) {
        throw NotReadable("This picture is too large.", e)
    }

    override fun write(picture: Picture, quality: Int, out: OutputStream) {
        val opaque = if (!picture.hasAlpha()) picture else createBitmap(picture.width, picture.height).also {
            Canvas(it).apply { drawColor(Color.WHITE); drawBitmap(picture, 0f, 0f, null) }
        }
        if (!opaque.compress(Bitmap.CompressFormat.JPEG, quality, out)) throw IOException("cannot write the picture")
    }

    override fun read(file: File, longest: Int): Picture? = decode(file, longest)?.also {
        // on its way to the graphics memory now, not when it has to be drawn
        it.prepareToDraw()
    }

    private fun decode(file: File, longest: Int): Bitmap? {
        if (file.name.endsWith(".pdf")) return pdfPage(file, 0, longest)
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, size)
        val have = max(size.outWidth, size.outHeight)
        if (have <= 0) return null
        var sample = 1
        while (have / (sample * 2) >= longest) sample *= 2
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private fun <T> pdf(file: File, work: (PdfRenderer) -> T): T =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor -> PdfRenderer(descriptor).use(work) }

    override fun checkPdf(file: File) = try {
        pdf(file) { require(it.pageCount > 0) }
    } catch (e: SecurityException) {
        throw NotReadable("This PDF is protected with a password.", e)
    } catch (e: Exception) {
        throw NotReadable("This PDF is damaged.", e)
    }

    override fun pdfPages(file: File): Int = runCatching { pdf(file) { it.pageCount } }.getOrDefault(0)

    override fun pdfPage(file: File, page: Int, longest: Int): Picture? = pdf(file) { pdf ->
        if (page >= pdf.pageCount) return@pdf null
        pdf.openPage(page).use {
            val scale = longest.toFloat() / max(it.width, it.height)
            val picture = createBitmap((it.width * scale).toInt().coerceAtLeast(1), (it.height * scale).toInt().coerceAtLeast(1))
            picture.eraseColor(Color.WHITE)
            it.render(picture, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            picture
        }
    }
}
