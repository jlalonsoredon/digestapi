package com.digestapi.capture.domain

import kotlin.math.abs
import kotlin.math.max

/** Nitidez del texto de una imagen. Es orientativa: solo sirve para avisar. */
enum class Sharpness {
    SHARP, BLURRY, NO_TEXT;

    companion object {
        private const val TILE = 32

        /** Varianza de la luminosidad a partir de la cual un trozo parece tener texto. */
        private const val MIN_CONTRAST = 100.0

        /**
         * En un texto nítido, dos píxeles vecinos ya recorren esta parte del contraste del trozo. Con las 20 fotos de la prueba de
         * lectura avisa en 2, las menos nítidas, y en las 20 al desenfocarlas. Falta ajustarlo con la cámara de la app.
         */
        private const val MIN_EDGE = 0.23
        private const val MAX_BLURRY_SHARE = 0.3

        fun measure(width: Int, height: Int, luminance: (x: Int, y: Int) -> Int): Sharpness {
            var text = 0
            var blurry = 0
            for (top in 0..height - 1 - TILE step TILE) for (left in 0..width - 1 - TILE step TILE) {
                val edge = steepestEdge(left, top, luminance) ?: continue
                text++
                if (edge < MIN_EDGE) blurry++
            }
            return when {
                text == 0 -> NO_TEXT
                blurry > text * MAX_BLURRY_SHARE -> BLURRY
                else -> SHARP
            }
        }

        /** Mayor salto entre píxeles vecinos, como parte del contraste del trozo. Nulo si no parece haber texto. */
        private fun steepestEdge(left: Int, top: Int, luminance: (Int, Int) -> Int): Double? {
            var sum = 0.0
            var squares = 0.0
            var darkest = Int.MAX_VALUE
            var lightest = Int.MIN_VALUE
            var steepest = 0
            for (y in top until top + TILE) for (x in left until left + TILE) {
                val here = luminance(x, y)
                sum += here
                squares += here.toDouble() * here
                if (here < darkest) darkest = here
                if (here > lightest) lightest = here
                steepest = max(steepest, max(abs(luminance(x + 1, y) - here), abs(luminance(x, y + 1) - here)))
            }
            val count = TILE * TILE
            if (squares / count - (sum / count) * (sum / count) < MIN_CONTRAST) return null
            return steepest.toDouble() / (lightest - darkest)
        }
    }
}
