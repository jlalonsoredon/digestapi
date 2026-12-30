package com.digestapi.readingtest.readers

import android.content.Context
import android.graphics.Bitmap
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Rect
import org.opencv.core.RotatedRect
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.dnn.Dnn
import org.opencv.geometry.Geometry
import org.opencv.imgproc.Imgproc

/** Línea detectada: las cuatro esquinas (x, y) desde arriba a la izquierda y su texto. */
data class TextLine(val box: List<Int>, val text: String)

/**
 * PaddleOCR PP-OCRv5 con OpenCV. Sigue los pasos y los ajustes de serie de PaddleOCR 3.8.0, sin los modelos opcionales que
 * enderezan la página o giran las líneas.
 */
class PaddleReader(context: Context) : TextReader {
    init {
        check(OpenCVLoader.initLocal()) { "OpenCV no carga" }
    }

    private val detector = Dnn.readNetFromONNX(context.modelFile("paddle/det.onnx").path)
    private val recognizer = Dnn.readNetFromONNX(context.modelFile("paddle/rec.onnx").path)
    private val characters = readCharacters(context.modelFile("paddle/rec.yml").readLines())

    override val id = "paddleocr"
    override val version = "PP-OCRv5_mobile_det, latin_PP-OCRv5_mobile_rec, OpenCV ${Core.VERSION}"
    override val settings =
        "lado=$MIN_SIDE..$MAX_SIDE umbral=$PIXEL_THRESHOLD caja=$BOX_THRESHOLD margen=$UNCLIP_RATIO altura=$LINE_HEIGHT"

    override fun read(image: Bitmap) = readLines(image).joinToString("\n") { it.text }

    override fun close() = Unit

    internal fun readLines(image: Bitmap): List<TextLine> {
        val rgba = Mat()
        Utils.bitmapToMat(image, rgba)
        val rgb = Mat()
        Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)
        rgba.release()
        val lines = inReadingOrder(detect(rgb)).mapNotNull { box ->
            crop(rgb, box)?.let { line -> TextLine(box.flatMap { listOf(it.x.toInt(), it.y.toInt()) }, recognize(line)) }
        }
        rgb.release()
        return lines
    }

    // Detección

    private fun detect(rgb: Mat): List<List<Point>> {
        val input = Mat()
        Imgproc.resize(rgb, input, detectionSize(rgb.width(), rgb.height()))
        input.convertTo(input, CvType.CV_32FC3)
        Core.multiply(input, Scalar(DoubleArray(3) { 1 / (255 * STD[it]) }), input)
        Core.add(input, Scalar(DoubleArray(3) { -MEAN[it] / STD[it] }), input)
        detector.setInput(Dnn.blobFromImage(input))
        val heat = detector.forward().let { it.reshape(1, intArrayOf(it.size(2), it.size(3))) }

        val mask = Mat()
        Core.compare(heat, Scalar(PIXEL_THRESHOLD), mask, Core.CMP_GT)
        val contours = mutableListOf<MatOfPoint>()
        Imgproc.findContours(mask, contours, Mat(), Imgproc.RETR_LIST, Imgproc.CHAIN_APPROX_SIMPLE)
        return contours.take(MAX_CANDIDATES).mapNotNull { textBox(it, heat, rgb.width(), rgb.height()) }
    }

    private fun detectionSize(width: Int, height: Int): Size {
        var ratio = if (min(width, height) < MIN_SIDE) MIN_SIDE.toDouble() / min(width, height) else 1.0
        val longest = max((width * ratio).toInt(), (height * ratio).toInt())
        if (longest > MAX_SIDE) ratio *= MAX_SIDE.toDouble() / longest
        fun side(length: Int) = max(Math.rint((length * ratio).toInt() / 32.0) * 32, 32.0)
        return Size(side(width), side(height))
    }

    private fun textBox(contour: MatOfPoint, heat: Mat, width: Int, height: Int): List<Point>? {
        val rect = Geometry.minAreaRect(MatOfPoint2f(*contour.toArray()))
        if (min(rect.size.width, rect.size.height) < MIN_BOX) return null
        val box = corners(rect)
        if (score(heat, box) < BOX_THRESHOLD) return null
        val grown = Geometry.minAreaRect(expand(box))
        if (min(grown.size.width, grown.size.height) < MIN_BOX + 2) return null
        return corners(grown).map {
            Point(
                Math.rint(it.x * width / heat.width()).coerceIn(0.0, width.toDouble()),
                Math.rint(it.y * height / heat.height()).coerceIn(0.0, height.toDouble()),
            )
        }
    }

    private fun score(heat: Mat, box: List<Point>): Double {
        val left = floor(box.minOf { it.x }).toInt().coerceIn(0, heat.width() - 1)
        val right = ceil(box.maxOf { it.x }).toInt().coerceIn(0, heat.width() - 1)
        val top = floor(box.minOf { it.y }).toInt().coerceIn(0, heat.height() - 1)
        val bottom = ceil(box.maxOf { it.y }).toInt().coerceIn(0, heat.height() - 1)
        val area = Rect(left, top, right - left + 1, bottom - top + 1)
        val inside = Mat.zeros(area.size(), CvType.CV_8U)
        val polygon = box.map { Point((it.x - left).toInt().toDouble(), (it.y - top).toInt().toDouble()) }
        Imgproc.fillPoly(inside, listOf(MatOfPoint(*polygon.toTypedArray())), Scalar(1.0))
        return Core.mean(heat.submat(area), inside).`val`[0]
    }

    /** Ensancha la caja la misma distancia por todos los lados, con esquinas redondas. */
    private fun expand(box: List<Point>): MatOfPoint2f {
        val outline = MatOfPoint2f(*box.toTypedArray())
        val distance = Geometry.contourArea(outline) * UNCLIP_RATIO / Geometry.arcLength(outline, true)
        val points = box.flatMap { corner ->
            List(ARC_STEPS) { step ->
                val angle = 2 * Math.PI * step / ARC_STEPS
                Point(
                    Math.rint(corner.x.toInt() + distance * cos(angle)),
                    Math.rint(corner.y.toInt() + distance * sin(angle)),
                )
            }
        }
        return MatOfPoint2f(*points.toTypedArray())
    }

    /** Esquinas en orden: arriba izquierda, arriba derecha, abajo derecha y abajo izquierda. */
    private fun corners(rect: RotatedRect): List<Point> {
        val points = arrayOfNulls<Point>(4).also(rect::points).map { it!! }.sortedBy { it.x }
        val (topLeft, bottomLeft) = points.take(2).let { (a, b) -> if (b.y > a.y) a to b else b to a }
        val (topRight, bottomRight) = points.drop(2).let { (a, b) -> if (b.y > a.y) a to b else b to a }
        return listOf(topLeft, topRight, bottomRight, bottomLeft)
    }

    /** De arriba abajo; las cajas casi a la misma altura, de izquierda a derecha. */
    private fun inReadingOrder(boxes: List<List<Point>>): List<List<Point>> {
        val sorted = boxes.sortedWith(compareBy({ it[0].y }, { it[0].x })).toMutableList()
        for (last in 1 until sorted.size) {
            var index = last
            while (index > 0 && sorted[index][0].y - sorted[index - 1][0].y in -SAME_LINE..SAME_LINE &&
                sorted[index][0].x < sorted[index - 1][0].x
            ) {
                sorted[index] = sorted[index - 1].also { sorted[index - 1] = sorted[index] }
                index--
            }
        }
        return sorted
    }

    // Reconocimiento

    private fun crop(rgb: Mat, box: List<Point>): Mat? {
        val corners = corners(Geometry.minAreaRect(MatOfPoint2f(*box.toTypedArray())))
        fun side(a: Int, b: Int) = hypot(corners[a].x - corners[b].x, corners[a].y - corners[b].y)
        val width = max(side(0, 1), side(2, 3)).toInt()
        val height = max(side(0, 3), side(1, 2)).toInt()
        if (width == 0 || height == 0) return null
        val target = MatOfPoint2f(
            Point(0.0, 0.0),
            Point(width.toDouble(), 0.0),
            Point(width.toDouble(), height.toDouble()),
            Point(0.0, height.toDouble()),
        )
        val transform = Geometry.getPerspectiveTransform(MatOfPoint2f(*corners.toTypedArray()), target)
        val line = Mat()
        Imgproc.warpPerspective(
            rgb, line, transform, Size(width.toDouble(), height.toDouble()), Imgproc.INTER_CUBIC, Core.BORDER_REPLICATE,
        )
        if (height.toDouble() / width >= 1.5) Core.rotate(line, line, Core.ROTATE_90_COUNTERCLOCKWISE)
        return line
    }

    private fun recognize(line: Mat): String {
        val exact = LINE_HEIGHT * line.width().toDouble() / line.height()
        val canvas = max(LINE_MIN_WIDTH, exact.toInt()).coerceAtMost(LINE_MAX_WIDTH)
        val width = min(ceil(exact).toInt(), canvas)
        val input = Mat()
        Imgproc.resize(line, input, Size(width.toDouble(), LINE_HEIGHT.toDouble()))
        input.convertTo(input, CvType.CV_32FC3, 1 / 127.5, -1.0)
        Core.copyMakeBorder(input, input, 0, 0, 0, canvas - width, Core.BORDER_CONSTANT, Scalar(0.0, 0.0, 0.0))
        recognizer.setInput(Dnn.blobFromImage(input))
        val output = recognizer.forward()
        val classes = output.size(2)
        check(classes == characters.size) { "El modelo tiene $classes clases y el diccionario, ${characters.size}" }
        val scores = FloatArray(classes)
        val text = StringBuilder()
        var previous = BLANK
        repeat(output.size(1)) { step ->
            output.get(intArrayOf(0, step, 0), scores)
            val best = scores.indices.maxBy { scores[it] }
            if (best != BLANK && best != previous) text.append(characters[best])
            previous = best
        }
        return text.toString()
    }

    private companion object {
        const val MIN_SIDE = 64
        const val MAX_SIDE = 4000
        const val PIXEL_THRESHOLD = 0.3
        const val BOX_THRESHOLD = 0.6
        const val UNCLIP_RATIO = 1.5
        const val MAX_CANDIDATES = 1000
        const val MIN_BOX = 3
        const val ARC_STEPS = 64
        const val SAME_LINE = 9.5
        const val LINE_HEIGHT = 48
        const val LINE_MIN_WIDTH = 320
        const val LINE_MAX_WIDTH = 3200
        const val BLANK = 0
        val MEAN = doubleArrayOf(0.485, 0.456, 0.406)
        val STD = doubleArrayOf(0.229, 0.224, 0.225)

        /** Lista de caracteres de `rec.yml`, con el vacío delante y el espacio detrás. */
        fun readCharacters(yaml: List<String>): List<String> {
            val entries = yaml.dropWhile { it.trim() != "character_dict:" }.drop(1).takeWhile { it.startsWith("  - ") }
            val characters = entries.map { line ->
                val value = line.removePrefix("  - ")
                if (value.length > 1 && value.startsWith("'")) value.substring(1, value.length - 1).replace("''", "'") else value
            }
            return listOf("") + characters + " "
        }
    }
}
