package at.linuxio.noteket.report

import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import at.linuxio.noteket.phone.OutputStream
import at.linuxio.noteket.phone.Picture

private fun Ink.paint() = TextPaint(Paint.ANTI_ALIAS_FLAG).also {
    it.textSize = size
    it.color = color
    it.typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
}

private class Laid(val layout: StaticLayout, text: String) : Block {
    override val height get() = layout.height.toFloat()
    override val lines by lazy {
        List(layout.lineCount) { Line(text.substring(layout.getLineStart(it), layout.getLineEnd(it)), layout.getLineTop(it).toFloat(), layout.getLineBottom(it).toFloat(), layout.getLineBaseline(it).toFloat()) }
    }
}

actual val pen: Pen = object : Pen {
    override fun block(text: String, ink: Ink, width: Float): Block =
        Laid(StaticLayout.Builder.obtain(text, 0, text.length, ink.paint(), width.toInt().coerceAtLeast(1)).setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(1.5f, 1f).build(), text)
    override fun wide(text: String, ink: Ink) = ink.paint().measureText(text)
    override fun fit(text: String, ink: Ink, width: Float) = TextUtils.ellipsize(text, ink.paint(), width, TextUtils.TruncateAt.END).toString()
}

class CanvasSheet(private val canvas: Canvas) : Sheet {
    private fun ground(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).also { it.color = color }

    override fun draw(block: Block, x: Float, y: Float) {
        canvas.save()
        canvas.translate(x, y)
        (block as Laid).layout.draw(canvas)
        canvas.restore()
    }

    override fun write(text: String, x: Float, base: Float, ink: Ink) = canvas.drawText(text, x, base, ink.paint())

    override fun photo(picture: Picture, x: Float, y: Float, size: Float) {
        val scale = size / minOf(picture.width, picture.height)
        val shader = BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        shader.setLocalMatrix(Matrix().apply {
            setScale(scale, scale)
            postTranslate(x - (picture.width * scale - size) / 2, y - (picture.height * scale - size) / 2)
        })
        canvas.drawCircle(x + size / 2, y + size / 2, size / 2, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).also { it.shader = shader })
    }

    override fun box(x: Float, y: Float, width: Float, height: Float, radius: Float, color: Int) = canvas.drawRoundRect(x, y, x + width, y + height, radius, radius, ground(color))
    override fun line(x0: Float, y0: Float, x1: Float, y1: Float, width: Float, color: Int) = canvas.drawLine(x0, y0, x1, y1, Paint().also { it.color = color; it.strokeWidth = width })

    override fun curve(points: List<Pair<Float, Float>>, width: Float, color: Int) {
        val path = Path()
        points.forEachIndexed { i, (x, y) -> if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }
        canvas.drawPath(path, ground(color).apply { strokeWidth = width; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND })
    }

    override fun dot(x: Float, y: Float, radius: Float, color: Int) = canvas.drawCircle(x, y, radius, ground(color))

    override fun within(x: Float, y: Float, width: Float, height: Float, work: () -> Unit) {
        canvas.save()
        canvas.clipRect(x, y, x + width, y + height)
        work()
        canvas.restore()
    }
}

actual fun writePdf(out: OutputStream, draw: (Pages) -> Unit) {
    val pdf = PdfDocument()
    try {
        var page: PdfDocument.Page? = null
        draw(object : Pages {
            override fun start(number: Int): Sheet = CanvasSheet(pdf.startPage(PdfDocument.PageInfo.Builder(WIDTH, HEIGHT, number).create()).also { page = it }.canvas)
            override fun finish() = pdf.finishPage(page)
        })
        pdf.writeTo(out)
    } finally {
        pdf.close()
    }
}
