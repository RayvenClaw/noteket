@file:OptIn(ExperimentalForeignApi::class)

package at.linuxio.noteket.report

import at.linuxio.noteket.phone.OutputStream
import at.linuxio.noteket.phone.Picture
import at.linuxio.noteket.phone.high
import at.linuxio.noteket.phone.lend
import at.linuxio.noteket.phone.toBytes
import at.linuxio.noteket.phone.wide
import at.linuxio.noteket.phone.write
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.useContents
import platform.CoreFoundation.CFRelease
import platform.CoreGraphics.CGContextRestoreGState
import platform.CoreGraphics.CGContextSaveGState
import platform.CoreGraphics.CGLineCap
import platform.CoreGraphics.CGLineJoin
import platform.CoreGraphics.CGPointMake
import platform.CoreGraphics.CGRectMake
import platform.CoreText.CTTypesetterCreateWithAttributedString
import platform.CoreText.CTTypesetterSuggestLineBreak
import platform.Foundation.NSAttributedString
import platform.Foundation.NSMutableData
import platform.Foundation.NSString
import platform.Foundation.create
import platform.UIKit.NSFontAttributeName
import platform.UIKit.NSForegroundColorAttributeName
import platform.UIKit.UIBezierPath
import platform.UIKit.UIColor
import platform.UIKit.UIFont
import platform.UIKit.UIGraphicsBeginPDFContextToData
import platform.UIKit.UIGraphicsBeginPDFPageWithInfo
import platform.UIKit.UIGraphicsEndPDFContext
import platform.UIKit.UIGraphicsGetCurrentContext
import platform.UIKit.drawAtPoint
import platform.UIKit.drawInRect
import platform.UIKit.sizeWithAttributes

private fun color(argb: Int) = UIColor(red = (argb shr 16 and 255) / 255.0, green = (argb shr 8 and 255) / 255.0, blue = (argb and 255) / 255.0, alpha = (argb ushr 24) / 255.0)

private val Ink.font: UIFont get() = if (bold) UIFont.boldSystemFontOfSize(size.toDouble()) else UIFont.systemFontOfSize(size.toDouble())
private fun Ink.look() = mapOf<Any?, Any?>(NSFontAttributeName to font, NSForegroundColorAttributeName to color(color))

private class Laid(val ink: Ink, override val lines: List<Line>) : Block {
    override val height get() = lines.last().bottom
}

@Suppress("CAST_NEVER_SUCCEEDS")
private val String.apple get() = this as NSString

actual val pen: Pen = object : Pen {
    override fun block(text: String, ink: Ink, width: Float): Block {
        val font = ink.font
        val high = font.lineHeight.toFloat() + 1.5f
        val lines = mutableListOf<Line>()
        fun line(text: String) { lines += Line(text, lines.size * high, (lines.size + 1) * high, lines.size * high + font.ascender.toFloat()) }
        if (text.isNotEmpty()) {
            val setter = lend(NSAttributedString.create(string = text, attributes = ink.look())) { CTTypesetterCreateWithAttributedString(it?.reinterpret()) }
            try {
                var at = 0
                while (at < text.length) {
                    // something always fits, or there would be no end
                    val n = CTTypesetterSuggestLineBreak(setter, at.toLong(), width.toDouble().coerceAtLeast(1.0)).toInt().coerceAtLeast(1)
                    val end = minOf(at + n, text.length)
                    line(text.substring(at, end))
                    at = end
                }
            } finally {
                CFRelease(setter)
            }
        }
        if (lines.isEmpty()) line("")
        return Laid(ink, lines)
    }

    override fun wide(text: String, ink: Ink): Float = text.apple.sizeWithAttributes(ink.look()).useContents { width.toFloat() }

    override fun fit(text: String, ink: Ink, width: Float): String {
        if (wide(text, ink) <= width) return text
        var few = 0
        var many = text.length
        while (few < many) {
            val middle = (few + many + 1) / 2
            if (wide(text.take(middle).trimEnd() + "…", ink) <= width) few = middle else many = middle - 1
        }
        // never half of a sign that has two parts
        if (few > 0 && text[few - 1].isHighSurrogate()) few--
        return text.take(few).trimEnd() + "…"
    }
}

/** Draws on the PDF page this thread has begun. */
private object PdfSheet : Sheet {
    override fun draw(block: Block, x: Float, y: Float) {
        block as Laid
        for (line in block.lines) write(line.text.trimEnd(), x, y + line.base, block.ink)
    }

    override fun write(text: String, x: Float, base: Float, ink: Ink) =
        text.apple.drawAtPoint(CGPointMake(x.toDouble(), base.toDouble() - ink.font.ascender), withAttributes = ink.look())

    private fun circle(x: Float, y: Float, radius: Float) = UIBezierPath.bezierPathWithOvalInRect(CGRectMake((x - radius).toDouble(), (y - radius).toDouble(), radius * 2.0, radius * 2.0))

    private fun kept(work: () -> Unit) {
        val context = UIGraphicsGetCurrentContext()
        CGContextSaveGState(context)
        work()
        CGContextRestoreGState(context)
    }

    override fun photo(picture: Picture, x: Float, y: Float, size: Float) = kept {
        circle(x + size / 2, y + size / 2, size / 2).addClip()
        val scale = size / minOf(picture.wide, picture.high)
        val wide = picture.wide * scale
        val high = picture.high * scale
        picture.ui.drawInRect(CGRectMake((x - (wide - size) / 2).toDouble(), (y - (high - size) / 2).toDouble(), wide.toDouble(), high.toDouble()))
    }

    override fun box(x: Float, y: Float, width: Float, height: Float, radius: Float, color: Int) {
        color(color).setFill()
        UIBezierPath.bezierPathWithRoundedRect(CGRectMake(x.toDouble(), y.toDouble(), width.toDouble(), height.toDouble()), radius.toDouble()).fill()
    }

    override fun line(x0: Float, y0: Float, x1: Float, y1: Float, width: Float, color: Int) = curve(listOf(x0 to y0, x1 to y1), width, color)

    override fun curve(points: List<Pair<Float, Float>>, width: Float, color: Int) {
        val path = UIBezierPath()
        path.lineWidth = width.toDouble()
        path.lineCapStyle = CGLineCap.kCGLineCapRound
        path.lineJoinStyle = CGLineJoin.kCGLineJoinRound
        points.forEachIndexed { i, (x, y) -> CGPointMake(x.toDouble(), y.toDouble()).let { if (i == 0) path.moveToPoint(it) else path.addLineToPoint(it) } }
        color(color).setStroke()
        path.stroke()
    }

    override fun dot(x: Float, y: Float, radius: Float, color: Int) {
        color(color).setFill()
        circle(x, y, radius).fill()
    }

    override fun within(x: Float, y: Float, width: Float, height: Float, work: () -> Unit) = kept {
        UIBezierPath.bezierPathWithRect(CGRectMake(x.toDouble(), y.toDouble(), width.toDouble(), height.toDouble())).addClip()
        work()
    }
}

actual fun writePdf(out: OutputStream, draw: (Pages) -> Unit) {
    val data = NSMutableData()
    val paper = CGRectMake(0.0, 0.0, WIDTH.toDouble(), HEIGHT.toDouble())
    UIGraphicsBeginPDFContextToData(data, paper, null)
    try {
        draw(object : Pages {
            override fun start(number: Int): Sheet {
                UIGraphicsBeginPDFPageWithInfo(paper, null)
                return PdfSheet
            }
            override fun finish() = Unit
        })
    } finally {
        UIGraphicsEndPDFContext()
    }
    out.write(data.toBytes())
}
