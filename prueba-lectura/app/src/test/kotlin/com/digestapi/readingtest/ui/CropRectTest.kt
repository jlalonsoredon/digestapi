package com.digestapi.readingtest.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CropRectTest {
    private val rect = CropRect(0.2f, 0.2f, 0.8f, 0.6f)

    private fun assertRect(expected: CropRect, actual: CropRect) {
        val pairs = listOf(
            expected.left to actual.left,
            expected.top to actual.top,
            expected.right to actual.right,
            expected.bottom to actual.bottom,
        )
        pairs.forEach { (a, b) -> assertEquals(a, b, 0.0001f) }
    }

    @Test
    fun `una esquina se mueve y las otras quedan quietas`() =
        assertRect(CropRect(0.1f, 0.3f, 0.8f, 0.6f), rect.drag(Grip.TOP_LEFT, -0.1f, 0.1f))

    @Test
    fun `no sale de la foto`() {
        assertRect(CropRect(0.2f, 0.2f, 1f, 1f), rect.drag(Grip.BOTTOM_RIGHT, 5f, 5f))
        assertRect(CropRect(0.4f, 0.6f, 1f, 1f), rect.drag(Grip.ALL, 5f, 5f))
    }

    @Test
    fun `no se puede dar la vuelta`() {
        val small = rect.drag(Grip.TOP_LEFT, 5f, 5f)
        assertTrue(small.left < small.right && small.top < small.bottom)
        assertRect(CropRect(small.left, small.top, 0.8f, 0.6f), small)
    }

    @Test
    fun `se coge la esquina cercana y si no todo el rectangulo`() {
        assertEquals(Grip.TOP_RIGHT, rect.gripAt(0.79f, 0.22f, 0.05f, 0.05f))
        assertEquals(Grip.ALL, rect.gripAt(0.5f, 0.4f, 0.05f, 0.05f))
    }

    @Test
    fun `en pixeles queda dentro de la foto y no pierde bordes`() {
        assertEquals(PixelRect(20, 40, 60, 80), rect.toPixels(100, 200))
        assertEquals(PixelRect(0, 0, 7, 3), CropRect(0f, 0f, 1f, 1f).toPixels(7, 3))
        assertEquals(PixelRect(0, 0, 4, 2), CropRect(0.1f, 0.1f, 0.5f, 0.5f).toPixels(7, 3))
    }
}
