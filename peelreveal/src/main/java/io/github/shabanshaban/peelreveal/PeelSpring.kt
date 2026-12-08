package io.github.shabanshaban.peelreveal

import kotlin.math.abs
import kotlin.math.exp

/** Analytic critically damped spring, independent of display refresh rate. */
internal class PeelSpring {
    var position = 0f
        private set
    var velocity = 0f
        private set

    fun snapTo(value: Float) {
        position = value.coerceIn(0f, 1f)
        velocity = 0f
    }

    fun advance(target: Float, seconds: Float, frequency: Float) {
        val displacement = position - target
        val impulse = velocity + frequency * displacement
        val decay = exp(-frequency * seconds)
        val next = target + (displacement + impulse * seconds) * decay
        velocity = (velocity - frequency * impulse * seconds) * decay
        position = next.coerceIn(0f, 1f)
        if (next != position) velocity = 0f
    }

    fun isAtRest(target: Float, tolerance: Float): Boolean =
        abs(position - target) < tolerance && abs(velocity) < 0.006f
}
