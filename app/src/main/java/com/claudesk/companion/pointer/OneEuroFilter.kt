package com.claudesk.companion.pointer

import kotlin.math.PI
import kotlin.math.abs

/**
 * The 1€ filter (Casiez, Roussel & Vogel, CHI 2012) for the finger position, one axis: a low-pass
 * filter whose cutoff rises with speed, so a slow finger's jitter is smoothed while a fast one has
 * almost no lag (spec revision R2). [minCutoffHz] is high enough (40 ms time constant) that the pointer
 * still stops within a few tens of ms when the finger stops. Pure.
 */
class OneEuroFilter(
    private val minCutoffHz: Float = MIN_CUTOFF_HZ,
    private val beta: Float = BETA,
    private val dCutoffHz: Float = D_CUTOFF_HZ,
) {
    private var x: Float? = null
    private var dx = 0f

    /** Start over at [value] (no smoothing across gestures). */
    fun reset(value: Float) {
        x = value
        dx = 0f
    }

    /** The filtered value for [value], [dtSec] after the previous one. */
    fun filter(
        value: Float,
        dtSec: Float,
    ): Float {
        val prev = x ?: return value.also { reset(it) }
        if (dtSec <= 0f) return prev
        dx += (((value - prev) / dtSec) - dx) * alpha(dCutoffHz, dtSec)
        val cutoff = minCutoffHz + beta * abs(dx)
        val next = prev + (value - prev) * alpha(cutoff, dtSec)
        x = next
        return next
    }

    private fun alpha(
        cutoffHz: Float,
        dtSec: Float,
    ): Float {
        val tau = 1f / (2f * PI.toFloat() * cutoffHz)
        return 1f / (1f + tau / dtSec)
    }

    companion object {
        /** First guesses: 4 Hz ≈ a 40 ms time constant at rest; beta in 1/(dp/s). */
        const val MIN_CUTOFF_HZ = 4f
        const val BETA = 0.02f
        const val D_CUTOFF_HZ = 1f
    }
}

/** A [OneEuroFilter] per axis, for a 2-D finger position. */
class OneEuroFilter2D {
    private val fx = OneEuroFilter()
    private val fy = OneEuroFilter()

    fun reset(p: Vec2) {
        fx.reset(p.x)
        fy.reset(p.y)
    }

    fun filter(
        p: Vec2,
        dtSec: Float,
    ) = Vec2(fx.filter(p.x, dtSec), fy.filter(p.y, dtSec))
}
