package at.linuxio.noteket.logic

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/** Round numbers for an axis that holds everything from [low] to [high]: the lowest, the highest and the step. */
data class Scale(val from: Double, val to: Double, val step: Double) {
    val ticks: List<Double> get() = generateSequence(0) { it + 1 }.map { from + it * step }.takeWhile { it <= to + step * 1e-6 }.toList()
}

fun scale(low: Double, high: Double, about: Int = 4, zero: Boolean = false): Scale {
    var min = if (zero) minOf(0.0, low) else low
    var max = high
    if (max - min < 1e-9) {
        // one value, or always the same one: it lies in the middle
        val room = if (max == 0.0) 1.0 else kotlin.math.abs(max) * 0.1
        max += room
        if (!zero) min -= room
    }
    val rough = (max - min) / about
    val power = 10.0.pow(floor(log10(rough)))
    val step = power * listOf(1.0, 2.0, 2.5, 5.0, 10.0).first { it * power >= rough - 1e-12 }
    return Scale(floor(min / step + 1e-9) * step, ceil(max / step - 1e-9) * step, step)
}
