package at.linuxio.noteket.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// The look of the app: its surfaces, accents, sizes and movements.

private fun Color.darker(by: Float) = Color(red / (1 + by), green / (1 + by), blue / (1 + by), alpha)

@Immutable
class Look(val dark: Boolean, val hue: Int) {
    private val strongLight = STRONG_LIGHT[hue.mod(STRONG_LIGHT.size)]
    private val strongDark = STRONG_DARK[hue.mod(STRONG_DARK.size)]
    private val softLight = SOFT_LIGHT[hue.mod(SOFT_LIGHT.size)]
    private val softDark = SOFT_DARK[hue.mod(SOFT_DARK.size)]

    val bg = if (dark) Color(0xff0f1414) else Color(0xfff7faf9)
    val bar = if (dark) Color(0xff171d1c) else Color(0xffeaf0ee)
    val surface = if (dark) Color(0xff1a2120) else Color(0xffeff4f2)
    val surface2 = if (dark) Color(0xff252c2b) else Color(0xffe1e8e6)
    val pressed = if (dark) Color(0xff303837) else Color(0xffd5dedb)
    val border = if (dark) Color(0xff2f3736) else Color(0xffd6dedb)
    val borderControl = if (dark) Color(0xff899390) else Color(0xff6f7976)
    val text = if (dark) Color(0xffdee4e2) else Color(0xff171d1c)
    val muted = if (dark) Color(0xffbec9c6) else Color(0xff4a5452)
    /** An example in an empty field: paler than what was typed, but still to be read. */
    val hint = muted.copy(alpha = 0.84f)
    val accent = if (dark) strongDark else strongLight
    val onAccent = if (dark) strongDark.darker(3f) else Color.White
    val accentSoft = if (dark) softDark else softLight
    val accentText = if (dark) softLight else strongLight.darker(0.2f)
    val ok = if (dark) Color(0xff6fcf8f) else Color(0xff1f6b3a)
    val warn = if (dark) Color(0xffe0b35a) else Color(0xff7a4f08)
    val warnBg = if (dark) Color(0xff2b230e) else Color(0xfff7efdb)
    val danger = if (dark) Color(0xffffb4ab) else Color(0xffb3261e)
    val dangerBg = if (dark) Color(0xff3b1614) else Color(0xfffbe9e8)
    val overlay = if (dark) Color(0xa0000000) else Color(0x8014120e)
    val toastAction = if (dark) Color(0xff00504c) else Color(0xff84d5ce)

    /** The same ground with another accent, e.g. a pet's own. */
    fun with(hue: Int) = if (hue == this.hue) this else Look(dark, hue)

    companion object {
        private val STRONG_LIGHT = listOf(0xff0b5f5b, 0xff2c6e31, 0xff1d5fb4, 0xff4a4fc4, 0xff7a3fb0, 0xffad2f5d, 0xff9c401d, 0xff755900, 0xff4a463f).map(::Color)
        private val STRONG_DARK = listOf(0xff84d5ce, 0xff9ad79f, 0xffa4c9fa, 0xffbfc2ff, 0xffdabaff, 0xffffb1c8, 0xffffb596, 0xffe8c661, 0xffcbc6bd).map(::Color)
        private val SOFT_LIGHT = listOf(0xffcbe8e4, 0xffcdebce, 0xffd5e3ff, 0xffe1e0ff, 0xfff0dbff, 0xffffd9e2, 0xffffdbcd, 0xffffdf94, 0xffe7e2d9).map(::Color)
        private val SOFT_DARK = listOf(0xff1f4e4b, 0xff1d5126, 0xff104784, 0xff33389a, 0xff5f2a8f, 0xff7f2545, 0xff78310f, 0xff584400, 0xff494640).map(::Color)
        val HUES = listOf("Teal", "Green", "Blue", "Indigo", "Purple", "Pink", "Orange", "Yellow", "Grey")
    }
}

object Motion {
    /** Something answers to the finger on it. */
    const val TOUCH = 90
    /** A part of a page changes. */
    const val STATE = 200
    /** A page or a sheet comes, and goes. */
    const val COME = 280
    const val GO = 200
    /** The most time one picture of a movement counts for, in nanoseconds. */
    const val PICTURE = 33_333_333L
    val rest = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    /** For what is on the screen already when it begins to move, e.g. let go by a finger. */
    val settle = CubicBezierEasing(0.1f, 0.5f, 0.2f, 1f)
    /** Slowly, quickly and gently to rest: for what comes over a page. */
    val way = Easing { val left = 1 - it; 1 - left * left * left * left * left * left * (1 + 6 * it) }
    /** Off at once: for a page that takes the place of another one. */
    val off = Easing { val left = 1 - it; 1 - left * left * left }

    /** Colours change evenly. */
    fun <T> even(millis: Int) = tween<T>(millis, easing = LinearEasing)
}

object Sizes {
    val pad = 16.dp
    val control = 48.dp
    val radius = 6.dp
    val card = 16.dp
}

object Type {
    val label = TextStyle(fontSize = 16.sp, lineHeight = 22.sp)
    val muted = TextStyle(fontSize = 14.sp, lineHeight = 19.sp)
    val small = TextStyle(fontSize = 13.sp, lineHeight = 17.sp)
    val heading = TextStyle(fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold)
    val row = TextStyle(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium)
    val item = TextStyle(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)
    val bar = TextStyle(fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium)
    val main = TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Medium)
    val figure = TextStyle(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold)
    val button = TextStyle(fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
    val tab = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
    val tag = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium)
}

val LocalLook = staticCompositionLocalOf { Look(false, 0) }

val look: Look
    @Composable @ReadOnlyComposable
    get() = LocalLook.current

/** Material's own parts (pickers, sheets) take their colours from the same palette. */
@Composable
fun Themed(dark: Boolean, hue: Int, content: @Composable () -> Unit) {
    val look = remember(dark, hue) { Look(dark, hue) }
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val scheme = base.copy(
        primary = look.accent, onPrimary = look.onAccent, primaryContainer = look.accentSoft, onPrimaryContainer = look.accentText,
        secondary = look.accent, onSecondary = look.onAccent, secondaryContainer = look.accentSoft, onSecondaryContainer = look.accentText,
        tertiary = look.accent, onTertiary = look.onAccent, tertiaryContainer = look.accentSoft, onTertiaryContainer = look.accentText,
        background = look.bg, onBackground = look.text, surface = look.bg, onSurface = look.text, surfaceVariant = look.surface2, onSurfaceVariant = look.muted,
        surfaceContainerLowest = look.bg, surfaceContainerLow = look.bg, surfaceContainer = look.surface, surfaceContainerHigh = look.surface,
        surfaceContainerHighest = look.surface2, surfaceTint = look.accent, outline = look.borderControl, outlineVariant = look.border,
        error = look.danger, errorContainer = look.dangerBg, onErrorContainer = look.danger, scrim = look.overlay,
    )
    MaterialTheme(colorScheme = scheme) { CompositionLocalProvider(LocalLook provides look, content = content) }
}

/** Shows [content] in the accent colour of a pet. */
@Composable
fun Hued(hue: Int, content: @Composable () -> Unit) = CompositionLocalProvider(LocalLook provides look.with(hue), content = content)
