package com.omnidesk.app.feature.camera.domain

import kotlin.math.abs

enum class CaptureState { TOO_DARK, MOVING, NOT_SHARP, HOLDING, CAPTURE, WAITING_FOR_NEW_PAGE }

/**
 * Decides when to press the shutter from a small grayscale copy of each preview frame:
 * the scene must be lit, detailed and still. After a shot it waits for the scene to change.
 */
class AutoCaptureDetector(private val size: Int = 48, private val framesNeeded: Int = 8) {
    private var previous: IntArray? = null
    private var captured: IntArray? = null
    private var steady = 0

    val progress: Float get() = steady.toFloat() / framesNeeded

    fun reset() {
        previous = null
        captured = null
        steady = 0
    }

    fun feed(frame: IntArray): CaptureState {
        require(frame.size == size * size)
        val last = previous
        previous = frame.copyOf()
        captured?.let {
            if (difference(frame, it) < 18) return CaptureState.WAITING_FOR_NEW_PAGE
            captured = null
        }
        val state = when {
            frame.average() < 40 -> CaptureState.TOO_DARK
            last == null || difference(frame, last) > 5 -> CaptureState.MOVING
            detail(frame) < 4 -> CaptureState.NOT_SHARP
            else -> CaptureState.HOLDING
        }
        if (state != CaptureState.HOLDING) {
            steady = 0
            return state
        }
        if (++steady < framesNeeded) return state
        steady = 0
        captured = frame.copyOf()
        return CaptureState.CAPTURE
    }

    private fun difference(a: IntArray, b: IntArray): Double = a.indices.sumOf { abs(a[it] - b[it]) }.toDouble() / a.size

    private fun detail(f: IntArray): Double {
        var total = 0L
        for (y in 0 until size - 1) for (x in 0 until size - 1) {
            val i = y * size + x
            total += abs(f[i] - f[i + 1]) + abs(f[i] - f[i + size])
        }
        return total.toDouble() / (2 * (size - 1) * (size - 1))
    }
}
