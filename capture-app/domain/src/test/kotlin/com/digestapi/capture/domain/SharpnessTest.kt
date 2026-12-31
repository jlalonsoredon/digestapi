package com.digestapi.capture.domain

import kotlin.test.Test
import kotlin.test.assertEquals

class SharpnessTest {
    private val width = 480
    private val height = 320

    /** Renglones de trazos finos, como un texto, con la tinta y el papel indicados. */
    private fun label(ink: Int = 40, paper: Int = 215): IntArray = IntArray(width * height) { index ->
        val x = index % width
        val y = index / width
        if (y % 20 in 4..14 && (x * 7 + y / 20 * 13) % 23 < 9) ink else paper
    }

    private fun blurred(source: IntArray, radius: Int, fromX: Int = 0): IntArray = IntArray(source.size) { index ->
        val x = index % width
        val y = index / width
        if (x < fromX) return@IntArray source[index]
        var sum = 0
        var count = 0
        for (dy in -radius..radius) for (dx in -radius..radius) {
            if (x + dx in 0 until width && y + dy in 0 until height) {
                sum += source[(y + dy) * width + x + dx]
                count++
            }
        }
        sum / count
    }

    private fun measure(pixels: IntArray) = Sharpness.measure(width, height) { x, y -> pixels[y * width + x] }

    @Test
    fun `un texto nítido se lee bien, también con poco contraste`() {
        assertEquals(Sharpness.SHARP, measure(label()))
        assertEquals(Sharpness.SHARP, measure(label(ink = 110, paper = 165)))
    }

    @Test
    fun `avisa de un texto borroso`() = assertEquals(Sharpness.BLURRY, measure(blurred(label(), 5)))

    @Test
    fun `avisa si solo una parte sale borrosa`() = assertEquals(Sharpness.BLURRY, measure(blurred(label(), 5, fromX = 280)))

    @Test
    fun `sin texto no dice que se lea bien`() {
        assertEquals(Sharpness.NO_TEXT, measure(IntArray(width * height) { 200 }))
        assertEquals(Sharpness.NO_TEXT, Sharpness.measure(10, 10) { _, _ -> 0 })
    }
}
