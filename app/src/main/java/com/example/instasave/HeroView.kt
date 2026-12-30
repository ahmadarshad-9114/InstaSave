package com.example.instasave

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import androidx.core.graphics.PathParser
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withSave
import androidx.core.graphics.toColorInt
import kotlin.math.min

/** The glass platform and four floating badges are drawn once per size, in a 340×202 viewport. */
class HeroView(context: Context, attrs: AttributeSet?) : View(context, attrs) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val bounds = Rect()
    private var scene: Bitmap? = null

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (w <= 0 || h <= 0) return
        val s = min(w / 340f, h / 202f)
        val width = (340 * s).toInt().coerceAtLeast(1)
        val height = (202 * s).toInt().coerceAtLeast(1)
        bounds.set((w - width) / 2, (h - height) / 2, (w + width) / 2, (h + height) / 2)
        scene = createBitmap(width, height).also { bitmap ->
            Canvas(bitmap).apply {
                scale(s, s)
                glow(170f, 82f, 150f, 82f, 0x69EA0829)
                orbit()
                platform()
                arrow()
                badge(54f, 51f, -13f, Platform.TIKTOK)
                badge(38f, 137f, 10f, Platform.INSTAGRAM)
                badge(286f, 49f, 12f, Platform.YOUTUBE)
                badge(302f, 134f, -12f, Platform.FACEBOOK)
            }
        }
        paint.shader = null
        paint.color = Color.WHITE
    }

    override fun onDraw(canvas: Canvas) {
        scene?.let { canvas.drawBitmap(it, null, bounds, paint) }
    }

    private fun color(hex: String) = "#$hex".toColorInt()

    private fun fill(value: Int) {
        paint.style = Paint.Style.FILL
        paint.shader = null
        paint.color = value
    }

    private fun gradient(x: Float, y: Float, x2: Float, y2: Float, vararg shades: String) {
        fill(Color.WHITE)
        paint.shader = LinearGradient(
            x, y, x2, y2, shades.map(::color).toIntArray(), null, Shader.TileMode.CLAMP
        )
    }

    private fun Canvas.glow(x: Float, y: Float, rx: Float, ry: Float, tint: Int) = withSave {
        translate(x, y)
        scale(1f, ry / rx)
        fill(Color.WHITE)
        paint.shader = RadialGradient(0f, 0f, rx, tint, tint and 0xFFFFFF, Shader.TileMode.CLAMP)
        drawCircle(0f, 0f, rx, paint)
    }

    private fun Canvas.shape(data: String, stroke: Float = 0f) {
        paint.style = if (stroke == 0f) Paint.Style.FILL else Paint.Style.STROKE
        paint.strokeWidth = stroke
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        drawPath(PathParser.createPathFromPathData(data), paint)
    }

    private fun Canvas.orbit() {
        gradient(20f, 80f, 318f, 100f, "06FFFFFF", "50FF999F", "20D6ADDA", "00FFFFFF")
        shape("M12 116C15 66 279 18 326 84C360 132 76 196 22 140", .65f)
        shape("M42 46C116 16 312 111 310 152C309 176 219 167 156 150", .55f)
        for ((x, y) in listOf(101 to 33, 80 to 109, 247 to 35, 266 to 98, 93 to 169, 233 to 172)) {
            glow(x.toFloat(), y.toFloat(), 9f, 9f, 0x70FF364C)
            fill(color("FFE6E8"))
            drawCircle(x.toFloat(), y.toFloat(), if (y == 98 || y == 33) 1.6f else 1f, paint)
        }
    }

    private fun Canvas.platform() {
        val surface = "M92 133L154 108Q170 102 186 108L248 133Q261 139 248 145L186 172Q170 178 154 172L92 145Q79 139 92 133Z"
        glow(170f, 174f, 104f, 24f, color("64E30631"))
        withSave {
            translate(0f, 15f)
            gradient(90f, 150f, 246f, 150f, "331D1723", "A580233A", "321F1B2B")
            shape(surface)
            gradient(90f, 150f, 246f, 150f, "27FFDFE6", "B5FF5575", "34FFE8FF")
            shape(surface, .8f)
        }

        gradient(85f, 160f, 256f, 160f, "D5F9BDCA", "66483C52", "D5F37387", "D8FFACAE", "A7613344", "B642364F", "D9F6D5EB")
        shape("M85.5 139V147Q85 151 92 154L154 181Q170 187 186 181L248 154Q255 151 254.5 147V139L170 170Z")
        gradient(110f, 114f, 185f, 180f, "D57B596B", "C03F2130", "D13E1C31", "E2B1475C")
        shape(surface)
        gradient(90f, 136f, 242f, 151f, "FFF3F8", "75FF8799", "FFC7CD", "88FF6887", "FFE9EB")
        shape(surface, 1.3f)
        withSave {
            scale(.82f, .8f, 170f, 139f)
            fill(color("68FFBCC4"))
            shape(surface, .8f)
        }
        glow(170f, 140f, 73f, 29f, color("F9FF1033"))
        glow(170f, 140f, 41f, 9f, color("FDFFA9A7"))
        glow(170f, 141f, 18f, 2f, Color.WHITE)
    }

    private fun Canvas.arrow() {
        val face = "M150 24Q150 17 158 17H181Q189 17 189 24V78H212Q221 78 216 86L175 130Q169 136 163 130L122 86Q116 78 126 78H150Z"
        withSave {
            translate(6f, 5f)
            gradient(130f, 32f, 201f, 129f, "FFB8C1", "C70830", "FF4C63", "860019", "FF0024")
            shape(face)
            fill(color("9EFF718D"))
            shape(face, .9f)
        }
        gradient(143f, 26f, 184f, 128f, "FFB0B1", "FF4B5C", "FC1938", "ED002D", "FF424D")
        shape(face)
        gradient(135f, 22f, 174f, 123f, "FFF4F5", "FF8895", "FFB3C3", "F21538", "FFCCD0")
        shape(face, 1.7f)
        gradient(159f, 18f, 174f, 92f, "B3FFFFFF", "47FFFFFF", "04FFFFFF")
        shape("M153 26Q153 20 160 20H180Q186 20 186 26V47L153 67Z")
        gradient(124f, 79f, 216f, 83f, "E6FFFFFF", "00FFFFFF", "77FFFFFF")
        shape("M123 83Q123 80 129 80H153L153 84L135 94Z M189 80H212Q217 80 213 84L191 94Z")
        fill(color("75FFBFBD"))
        shape("M154 27V75 M124 83L165 127 M186 26V78", 1.2f)
        glow(155f, 20f, 17f, 4f, color("F1FFEBEF"))
    }

    private fun Canvas.badge(x: Float, y: Float, angle: Float, platform: Platform) = withSave {
        translate(x, y)
        rotate(angle)
        val box = RectF(-24f, -24f, 24f, 24f)
        glow(1f, 10f, 34f, 32f, color("D0000000"))
        gradient(-22f, -20f, 22f, 25f, "6F6874", "23232F", "363342")
        drawRoundRect(-24f, -21f, 24f, 27f, 15f, 15f, paint)
        gradient(-20f, -25f, 18f, 24f, "53515F", "282731", "171720", "302E3C")
        drawRoundRect(box, 15f, 15f, paint)
        gradient(-16f, -24f, 12f, 24f, "B7FFFFFF", "20FFFFFF", "48FFE8FB")
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1f
        drawRoundRect(box, 15f, 15f, paint)
        when (platform) {
            Platform.YOUTUBE -> {
                fill(color("FF1331"))
                drawRoundRect(-16f, -11f, 16f, 11f, 6f, 6f, paint)
                fill(Color.WHITE)
                shape("M-4 -6L6 0L-4 6Z")
            }
            Platform.INSTAGRAM -> {
                gradient(-10f, 14f, 9f, -15f, "FFDB56", "FF5B22", "F51766", "C224BB", "6555ED")
                drawRoundRect(-14f, -14f, 14f, 14f, 8f, 8f, paint)
                fill(Color.WHITE)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 2.1f
                drawRoundRect(-9.6f, -9.6f, 9.6f, 9.6f, 5.4f, 5.4f, paint)
                drawCircle(0f, 0f, 4.8f, paint)
                fill(Color.WHITE)
                drawCircle(5.6f, -5.6f, 1.38f, paint)
            }
            Platform.FACEBOOK -> {
                fill(color("1877FF"))
                drawCircle(0f, 0f, 15f, paint)
                fill(Color.WHITE)
                shape("M-2.5 15V3.5H-6V-1H-2.5V-4Q-2.5 -11 4 -11L8 -10.6V-6.5H5Q2.5 -6.5 2.5 -4V-1H7.5L6.8 3.5H2.5V15Q0 15.5 -2.5 15")
            }
            Platform.TIKTOK -> {
                val note = "M1 -13H6Q6 -6 13 -6V-1Q9 -1 6 -3V5A9 9 0 1 1 -4 -4V1A4 4 0 1 0 1 5Z"
                for ((offset, shade) in listOf(-1.5f to "00F1EA", 1.5f to "FF174F", 0f to "FFFFFF")) {
                    withSave {
                        translate(offset, offset)
                        fill(color(shade))
                        shape(note)
                    }
                }
            }
        }
    }
}
