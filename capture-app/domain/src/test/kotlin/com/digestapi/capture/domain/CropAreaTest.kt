package com.digestapi.capture.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CropAreaTest {
    private val area = CropArea(0.25f, 0.25f, 0.75f, 0.75f)

    @Test
    fun `cada esquina mueve solo sus dos lados`() {
        assertEquals(CropArea(0.125f, 0.375f, 0.75f, 0.75f), area.moving(Corner.TOP_LEFT, -0.125f, 0.125f))
        assertEquals(CropArea(0.25f, 0.375f, 0.875f, 0.75f), area.moving(Corner.TOP_RIGHT, 0.125f, 0.125f))
        assertEquals(CropArea(0.125f, 0.25f, 0.75f, 0.875f), area.moving(Corner.BOTTOM_LEFT, -0.125f, 0.125f))
        assertEquals(CropArea(0.25f, 0.25f, 0.875f, 0.875f), area.moving(Corner.BOTTOM_RIGHT, 0.125f, 0.125f))
    }

    @Test
    fun `no sale de la foto ni se cruza`() {
        assertEquals(CropArea.FULL, Corner.entries.fold(area) { crop, corner ->
            val x = if (corner == Corner.TOP_LEFT || corner == Corner.BOTTOM_LEFT) -5f else 5f
            val y = if (corner == Corner.TOP_LEFT || corner == Corner.TOP_RIGHT) -5f else 5f
            crop.moving(corner, x, y)
        })
        val crossed = area.moving(Corner.TOP_LEFT, 5f, 5f)
        assertTrue(crossed.left < crossed.right && crossed.top < crossed.bottom)
    }
}
