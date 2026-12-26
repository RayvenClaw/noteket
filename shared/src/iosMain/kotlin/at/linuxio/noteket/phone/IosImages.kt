@file:OptIn(ExperimentalForeignApi::class)

package at.linuxio.noteket.phone

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import at.linuxio.noteket.data.Files
import at.linuxio.noteket.data.NotReadable
import kotlin.math.max
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGBitmapContextCreateImage
import platform.CoreGraphics.CGColorSpaceCreateDeviceRGB
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextConcatCTM
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGContextDrawPDFPage
import platform.CoreGraphics.CGContextFillRect
import platform.CoreGraphics.CGContextRef
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGContextScaleCTM
import platform.CoreGraphics.CGContextSetInterpolationQuality
import platform.CoreGraphics.CGContextSetRGBFillColor
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageCreateWithImageInRect
import platform.CoreGraphics.CGImageGetAlphaInfo
import platform.CoreGraphics.CGImageGetHeight
import platform.CoreGraphics.CGImageGetWidth
import platform.CoreGraphics.CGImageRef
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGPDFDocumentCreateWithURL
import platform.CoreGraphics.CGPDFDocumentGetNumberOfPages
import platform.CoreGraphics.CGPDFDocumentGetPage
import platform.CoreGraphics.CGPDFDocumentIsUnlocked
import platform.CoreGraphics.CGPDFDocumentRef
import platform.CoreGraphics.CGPDFDocumentRelease
import platform.CoreGraphics.CGPDFPageGetBoxRect
import platform.CoreGraphics.CGPDFPageGetDrawingTransform
import platform.CoreGraphics.CGPDFPageGetRotationAngle
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.kCGBitmapByteOrder32Little
import platform.CoreGraphics.kCGInterpolationHigh
import platform.CoreGraphics.kCGPDFCropBox
import platform.Foundation.CFBridgingRelease
import platform.Foundation.NSDictionary
import platform.Foundation.NSMutableDictionary
import platform.Foundation.NSURL
import platform.ImageIO.CGImageSourceCopyPropertiesAtIndex
import platform.ImageIO.CGImageSourceCreateThumbnailAtIndex
import platform.ImageIO.CGImageSourceCreateWithURL
import platform.ImageIO.CGImageSourceRef
import platform.ImageIO.kCGImagePropertyExifDateTimeOriginal
import platform.ImageIO.kCGImagePropertyExifDictionary
import platform.ImageIO.kCGImageSourceCreateThumbnailFromImageAlways
import platform.ImageIO.kCGImageSourceCreateThumbnailWithTransform
import platform.ImageIO.kCGImageSourceShouldCacheImmediately
import platform.ImageIO.kCGImageSourceThumbnailMaxPixelSize
import platform.CoreFoundation.CFRelease
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation

/** UIKit counts who still needs the picture. Compose gets a copy in its own form, made when it is asked for first. */
actual class Picture(val ui: UIImage) {
    val cg: CGImageRef get() = ui.CGImage ?: throw IOException("This is not a picture.")
    val seen: ImageBitmap by lazy { toCompose() }

    private fun toCompose(): ImageBitmap {
        val bytes = ByteArray(wide * high * 4)
        bytes.usePinned { canvas(wide, high, it.addressOf(0)) { context -> CGContextDrawImage(context, CGRectMake(0.0, 0.0, wide.toDouble(), high.toDouble()), cg) } }
        return Image.makeRaster(ImageInfo(wide, high, ColorType.BGRA_8888, ColorAlphaType.PREMUL), bytes, wide * 4).toComposeImageBitmap()
    }
}

/** Takes over a picture that was made for us. */
private fun CGImageRef.own(): Picture = Picture(UIImage.imageWithCGImage(this)).also { CGImageRelease(this) }

/** Something to draw on, in the memory at [into] or in some of its own. */
private fun <T> canvas(wide: Int, high: Int, into: CPointer<*>? = null, work: (CGContextRef) -> T): T {
    val space = CGColorSpaceCreateDeviceRGB()
    val context = CGBitmapContextCreate(into, wide.convert(), high.convert(), 8u, (wide * 4).convert(), space, CGImageAlphaInfo.kCGImageAlphaPremultipliedFirst.value or kCGBitmapByteOrder32Little)
    CGColorSpaceRelease(space)
    if (context == null) throw NotReadable("This picture is too large.")
    try {
        return work(context)
    } finally {
        CGContextRelease(context)
    }
}

/** A new picture on white ground. */
private fun painted(wide: Int, high: Int, work: (CGContextRef) -> Unit): Picture = canvas(wide, high) { context ->
    CGContextSetRGBFillColor(context, 1.0, 1.0, 1.0, 1.0)
    CGContextFillRect(context, CGRectMake(0.0, 0.0, wide.toDouble(), high.toDouble()))
    CGContextSetInterpolationQuality(context, kCGInterpolationHigh)
    work(context)
    CGBitmapContextCreateImage(context)?.own() ?: throw NotReadable("This picture is too large.")
}

actual val Picture.wide: Int get() = CGImageGetWidth(cg).toInt()
actual val Picture.high: Int get() = CGImageGetHeight(cg).toInt()
/** Once for UIKit and once for Compose. */
actual val Picture.weight: Int get() = wide * high * 8
actual fun Picture.image(): ImageBitmap = seen
actual fun Picture.part(x: Int, y: Int, width: Int, height: Int): Picture =
    CGImageCreateWithImageInRect(cg, CGRectMake(x.toDouble(), y.toDouble(), width.toDouble(), height.toDouble()))?.own() ?: throw IOException("This part is not in the picture.")

class IosImages : Images {
    override fun isPdf(uri: Uri) = uri.url.pathExtension.orEmpty().lowercase() == "pdf"

    private fun <T> source(url: NSURL, work: (CGImageSourceRef) -> T): T? {
        val source = lend(url) { CGImageSourceCreateWithURL(it?.reinterpret(), null) } ?: return null
        try {
            return work(source)
        } finally {
            CFRelease(source)
        }
    }

    private fun decoded(source: CGImageSourceRef, longest: Int): Picture? {
        val how = NSMutableDictionary()
        // from the picture itself, never a small one that the camera has put beside it
        how.set(kCGImageSourceCreateThumbnailFromImageAlways.word, true)
        how.set(kCGImageSourceCreateThumbnailWithTransform.word, true)
        how.set(kCGImageSourceShouldCacheImmediately.word, true)
        how.set(kCGImageSourceThumbnailMaxPixelSize.word, longest)
        return lend(how) { CGImageSourceCreateThumbnailAtIndex(source, 0u, it?.reinterpret()) }?.own()
    }

    override fun take(uri: Uri, longest: Int): Taken = uri.url.reach {
        if (uri.file()?.isFile != true) throw NotReadable("This file cannot be opened. Is it still there?")
        source(uri.url) { source ->
            val about = CFBridgingRelease(CGImageSourceCopyPropertiesAtIndex(source, 0u, null)) as? NSDictionary
            val exif = about?.objectForKey(kCGImagePropertyExifDictionary.word) as? NSDictionary
            val day = (exif?.objectForKey(kCGImagePropertyExifDateTimeOriginal.word) as? String)?.let(Files::dayOf)
            decoded(source, longest)?.let { Taken(it, day) }
        } ?: throw NotReadable("This file cannot be read as a picture or a PDF.")
    }

    override fun write(picture: Picture, quality: Int, out: OutputStream) {
        val clear = CGImageGetAlphaInfo(picture.cg) !in setOf(CGImageAlphaInfo.kCGImageAlphaNone, CGImageAlphaInfo.kCGImageAlphaNoneSkipFirst, CGImageAlphaInfo.kCGImageAlphaNoneSkipLast)
        val wide = picture.wide
        val high = picture.high
        val opaque = if (!clear) picture else painted(wide, high) { CGContextDrawImage(it, CGRectMake(0.0, 0.0, wide.toDouble(), high.toDouble()), picture.cg) }
        out.write(UIImageJPEGRepresentation(opaque.ui, quality / 100.0)?.toBytes() ?: throw IOException("cannot write the picture"))
    }

    override fun read(file: File, longest: Int): Picture? {
        val picture = if (file.name.endsWith(".pdf")) pdfPage(file, 0, longest) else source(NSURL.fileURLWithPath(file.at)) { decoded(it, longest) }
        // in Compose's form now, not when it has to be drawn
        return picture?.also { it.seen }
    }

    private fun <T> pdf(file: File, work: (CGPDFDocumentRef) -> T): T? {
        val document = lend(NSURL.fileURLWithPath(file.at)) { CGPDFDocumentCreateWithURL(it?.reinterpret()) } ?: return null
        try {
            return work(document)
        } finally {
            CGPDFDocumentRelease(document)
        }
    }

    override fun checkPdf(file: File) {
        val (open, pages) = pdf(file) { CGPDFDocumentIsUnlocked(it) to CGPDFDocumentGetNumberOfPages(it).toInt() } ?: throw NotReadable("This PDF is damaged.")
        if (!open) throw NotReadable("This PDF is protected with a password.")
        if (pages == 0) throw NotReadable("This PDF is damaged.")
    }

    override fun pdfPages(file: File): Int = pdf(file) { CGPDFDocumentGetNumberOfPages(it).toInt() } ?: 0

    override fun pdfPage(file: File, page: Int, longest: Int): Picture? = pdf(file) { document ->
        // here the first page is 1
        val one = CGPDFDocumentGetPage(document, (page + 1).convert()) ?: return@pdf null
        val lies = CGPDFPageGetRotationAngle(one) % 180 != 0
        val (wide, high) = CGPDFPageGetBoxRect(one, kCGPDFCropBox).useContents { if (lies) size.height to size.width else size.width to size.height }
        if (wide <= 0 || high <= 0) return@pdf null
        val scale = longest / max(wide, high)
        painted((wide * scale).toInt().coerceAtLeast(1), (high * scale).toInt().coerceAtLeast(1)) {
            CGContextScaleCTM(it, scale, scale)
            CGContextConcatCTM(it, CGPDFPageGetDrawingTransform(one, kCGPDFCropBox, CGRectMake(0.0, 0.0, wide, high), 0, true))
            CGContextDrawPDFPage(it, one)
        }
    }
}

@Suppress("CAST_NEVER_SUCCEEDS")
private fun NSMutableDictionary.set(key: String, value: Any) = setObject(value, key as platform.Foundation.NSString)
