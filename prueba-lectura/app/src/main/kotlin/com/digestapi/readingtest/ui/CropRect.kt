package com.digestapi.readingtest.ui

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

enum class Grip { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT, ALL }

data class PixelRect(val x: Int, val y: Int, val width: Int, val height: Int)

/** Rectángulo del recorte, en proporción al tamaño de la foto ya girada: de 0 a 1. */
data class CropRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    /** Esquina al alcance del dedo o, si no hay ninguna, el rectángulo entero. */
    fun gripAt(x: Float, y: Float, reachX: Float, reachY: Float): Grip {
        val corners = mapOf(
            Grip.TOP_LEFT to (left to top),
            Grip.TOP_RIGHT to (right to top),
            Grip.BOTTOM_LEFT to (left to bottom),
            Grip.BOTTOM_RIGHT to (right to bottom),
        )
        return corners.mapValues { (_, corner) -> maxOf(abs(corner.first - x) / reachX, abs(corner.second - y) / reachY) }
            .filterValues { it <= 1 }.minByOrNull { it.value }?.key ?: Grip.ALL
    }

    fun drag(grip: Grip, dx: Float, dy: Float): CropRect {
        if (grip == Grip.ALL) {
            val moveX = dx.coerceIn(-left, 1 - right)
            val moveY = dy.coerceIn(-top, 1 - bottom)
            return CropRect(left + moveX, top + moveY, right + moveX, bottom + moveY)
        }
        val atLeft = grip == Grip.TOP_LEFT || grip == Grip.BOTTOM_LEFT
        val atTop = grip == Grip.TOP_LEFT || grip == Grip.TOP_RIGHT
        return CropRect(
            if (atLeft) (left + dx).coerceIn(0f, right - MIN_SIZE) else left,
            if (atTop) (top + dy).coerceIn(0f, bottom - MIN_SIZE) else top,
            if (atLeft) right else (right + dx).coerceIn(left + MIN_SIZE, 1f),
            if (atTop) bottom else (bottom + dy).coerceIn(top + MIN_SIZE, 1f),
        )
    }

    /** Píxeles enteros que cubren todo el rectángulo sin salir de la foto. */
    fun toPixels(width: Int, height: Int): PixelRect {
        fun first(edge: Float, size: Int) = floor(edge * size + ROUNDING).toInt().coerceIn(0, size - 1)
        fun last(edge: Float, size: Int) = ceil(edge * size - ROUNDING).toInt().coerceIn(1, size)
        val x = first(left, width)
        val y = first(top, height)
        return PixelRect(x, y, maxOf(last(right, width) - x, 1), maxOf(last(bottom, height) - y, 1))
    }

    companion object {
        private const val MIN_SIZE = 0.02f
        private const val ROUNDING = 0.001f
        val START = CropRect(0.1f, 0.1f, 0.9f, 0.9f)
    }
}
