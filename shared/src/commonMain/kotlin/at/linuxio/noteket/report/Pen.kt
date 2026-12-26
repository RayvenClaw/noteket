package at.linuxio.noteket.report

import at.linuxio.noteket.phone.OutputStream
import at.linuxio.noteket.phone.Picture

/** How something is written: the size in points, and the colour as 0xAARRGGBB. */
data class Ink(val size: Float, val color: Int, val bold: Boolean = false)

/** Text that was broken into lines. */
interface Block {
    val height: Float
    val lines: List<Line>
}

/** A line of a [Block], and where it lies in it. */
class Line(val text: String, val top: Float, val bottom: Float, val base: Float)

/** Knows how wide things are. */
interface Pen {
    fun block(text: String, ink: Ink, width: Float): Block
    fun wide(text: String, ink: Ink): Float
    /** What of it fits, with "…" if that is not all. */
    fun fit(text: String, ink: Ink, width: Float): String
}

expect val pen: Pen

/** A page that is drawn on. All numbers are points from its upper left. */
interface Sheet {
    fun draw(block: Block, x: Float, y: Float)
    fun write(text: String, x: Float, base: Float, ink: Ink)
    /** The middle of a picture, in a circle. */
    fun photo(picture: Picture, x: Float, y: Float, size: Float)
    fun box(x: Float, y: Float, width: Float, height: Float, radius: Float, color: Int)
    fun line(x0: Float, y0: Float, x1: Float, y1: Float, width: Float, color: Int)
    fun curve(points: List<Pair<Float, Float>>, width: Float, color: Int)
    fun dot(x: Float, y: Float, radius: Float, color: Int)
    /** Nothing that [work] draws gets out of there. */
    fun within(x: Float, y: Float, width: Float, height: Float, work: () -> Unit)
}

/** Where pages are drawn: into a PDF, or in the tests into pictures. */
interface Pages {
    fun start(number: Int): Sheet
    fun finish()
}

/** Makes a PDF of what [draw] draws, page by page. */
expect fun writePdf(out: OutputStream, draw: (Pages) -> Unit)
