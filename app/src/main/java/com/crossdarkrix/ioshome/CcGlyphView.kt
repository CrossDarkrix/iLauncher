package com.crossdarkrix.ioshome

import android.graphics.Canvas
import android.graphics.Paint
import android.view.View

/** Control Center glyph icons, drawn on a canvas. Shared by the
 * launcher home and the over-other-apps overlay panels. */
internal class CcGlyphView(context: android.content.Context, var kind: Int, color: Int) : View(context) {
    var glyphColor: Int = color
        set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(c: Canvas) {
        val s = kotlin.math.min(width, height).toFloat()
        if (s <= 0f) return
        val cx = width / 2f
        val cy = height / 2f
        p.color = glyphColor
        p.style = Paint.Style.STROKE
        p.strokeWidth = s * 0.075f
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        fun pt(x: Float, y: Float) = floatArrayOf(cx + x * s, cy + y * s)
        when (kind) {
            CC_WIFI -> {
                val oy = cy + s * 0.30f
                for (r in floatArrayOf(0.17f, 0.31f, 0.45f)) {
                    c.drawArc(cx - r * s, oy - r * s, cx + r * s, oy + r * s,
                        205f, 130f, false, p)
                }
                p.style = Paint.Style.FILL
                c.drawCircle(cx, oy, s * 0.055f, p)
            }
            CC_BT -> {
                val path = android.graphics.Path()
                var q = pt(0.10f, -0.36f); path.moveTo(q[0], q[1])
                q = pt(0.10f, 0.36f); path.lineTo(q[0], q[1])
                path.moveTo(pt(0.10f, -0.36f)[0], pt(0.10f, -0.36f)[1])
                q = pt(0.36f, -0.12f); path.lineTo(q[0], q[1])
                q = pt(-0.20f, 0.14f); path.lineTo(q[0], q[1])
                path.moveTo(pt(0.10f, 0.36f)[0], pt(0.10f, 0.36f)[1])
                q = pt(0.36f, 0.12f); path.lineTo(q[0], q[1])
                q = pt(-0.20f, -0.14f); path.lineTo(q[0], q[1])
                c.drawPath(path, p)
            }
            CC_MOON -> {
                val path = android.graphics.Path()
                path.fillType = android.graphics.Path.FillType.EVEN_ODD
                path.addCircle(cx, cy, s * 0.34f, android.graphics.Path.Direction.CW)
                path.addCircle(cx + s * 0.17f, cy - s * 0.11f, s * 0.29f,
                    android.graphics.Path.Direction.CW)
                p.style = Paint.Style.FILL
                c.drawPath(path, p)
            }
            CC_AIRPLANE -> {
                val pts = arrayOf(
                    floatArrayOf(0f, -0.42f), floatArrayOf(0.09f, -0.15f),
                    floatArrayOf(0.42f, 0.12f), floatArrayOf(0.42f, 0.24f),
                    floatArrayOf(0.09f, 0.14f), floatArrayOf(0.09f, 0.31f),
                    floatArrayOf(0.19f, 0.39f), floatArrayOf(0.19f, 0.45f),
                    floatArrayOf(0f, 0.41f), floatArrayOf(-0.19f, 0.45f),
                    floatArrayOf(-0.19f, 0.39f), floatArrayOf(-0.09f, 0.31f),
                    floatArrayOf(-0.09f, 0.14f), floatArrayOf(-0.42f, 0.24f),
                    floatArrayOf(-0.42f, 0.12f), floatArrayOf(-0.09f, -0.15f),
                )
                val path = android.graphics.Path()
                pts.forEachIndexed { i, q ->
                    val x = cx + q[0] * s
                    val y = cy + q[1] * s
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                p.style = Paint.Style.FILL
                c.drawPath(path, p)
            }
            CC_ROTATE -> {
                val r = s * 0.30f
                c.drawArc(cx - r, cy - r, cx + r, cy + r, -50f, 285f, false, p)
                val ex = cx + r * 0.643f
                val ey = cy - r * 0.766f
                val tri = android.graphics.Path()
                tri.moveTo(ex + s * 0.13f, ey - s * 0.02f)
                tri.lineTo(ex - s * 0.10f, ey - s * 0.10f)
                tri.lineTo(ex - s * 0.03f, ey + s * 0.13f)
                tri.close()
                p.style = Paint.Style.FILL
                c.drawPath(tri, p)
                p.style = Paint.Style.STROKE
                // Padlock in the middle (iOS rotation-lock style):
                // shackle arc + body + keyhole.
                c.drawArc(cx - s * 0.085f, cy - s * 0.15f, cx + s * 0.085f,
                    cy + s * 0.02f, 180f, 180f, false, p)
                c.drawRoundRect(cx - s * 0.13f, cy + s * 0.01f, cx + s * 0.13f,
                    cy + s * 0.23f, s * 0.03f, s * 0.03f, p)
                p.style = Paint.Style.FILL
                c.drawCircle(cx, cy + s * 0.11f, s * 0.032f, p)
            }
            CC_TORCH -> {
                val head = android.graphics.Path()
                head.moveTo(cx - s * 0.15f, cy - s * 0.38f)
                head.lineTo(cx + s * 0.15f, cy - s * 0.38f)
                head.lineTo(cx + s * 0.10f, cy - s * 0.06f)
                head.lineTo(cx - s * 0.10f, cy - s * 0.06f)
                head.close()
                p.style = Paint.Style.FILL
                c.drawPath(head, p)
                p.style = Paint.Style.STROKE
                c.drawRoundRect(cx - s * 0.10f, cy - s * 0.06f, cx + s * 0.10f,
                    cy + s * 0.36f, s * 0.03f, s * 0.03f, p)
                c.drawLine(cx - s * 0.10f, cy + s * 0.10f, cx + s * 0.10f,
                    cy + s * 0.10f, p)
            }
            CC_TIMER -> {
                c.drawCircle(cx, cy + s * 0.05f, s * 0.29f, p)
                c.drawLine(cx, cy + s * 0.05f, cx, cy - s * 0.13f, p)
                c.drawLine(cx, cy + s * 0.05f, cx + s * 0.13f, cy + s * 0.05f, p)
                c.drawLine(cx - s * 0.06f, cy - s * 0.36f, cx + s * 0.06f,
                    cy - s * 0.36f, p)
                c.drawLine(cx, cy - s * 0.36f, cx, cy - s * 0.24f, p)
            }
            CC_CALC -> {
                c.drawRoundRect(cx - s * 0.26f, cy - s * 0.34f, cx + s * 0.26f,
                    cy + s * 0.34f, s * 0.05f, s * 0.05f, p)
                c.drawLine(cx - s * 0.15f, cy - s * 0.16f, cx + s * 0.15f,
                    cy - s * 0.16f, p)
                p.style = Paint.Style.FILL
                for (r in 0..1) for (colI in 0..2) {
                    c.drawCircle(cx + (colI - 1) * s * 0.15f,
                        cy + s * 0.02f + r * s * 0.16f, s * 0.032f, p)
                }
            }
            CC_CAMERA -> {
                c.drawRoundRect(cx - s * 0.37f, cy - s * 0.24f, cx + s * 0.37f,
                    cy + s * 0.26f, s * 0.06f, s * 0.06f, p)
                c.drawCircle(cx, cy + s * 0.01f, s * 0.13f, p)
                c.drawLine(cx - s * 0.16f, cy - s * 0.24f, cx - s * 0.08f,
                    cy - s * 0.33f, p)
                c.drawLine(cx - s * 0.08f, cy - s * 0.33f, cx + s * 0.10f,
                    cy - s * 0.33f, p)
                c.drawLine(cx + s * 0.10f, cy - s * 0.33f, cx + s * 0.17f,
                    cy - s * 0.24f, p)
            }
            CC_SUN -> {
                c.drawCircle(cx, cy, s * 0.17f, p)
                for (i in 0 until 8) {
                    val a = Math.PI * i / 4.0
                    val x1 = cx + (Math.cos(a) * s * 0.26f).toFloat()
                    val y1 = cy + (Math.sin(a) * s * 0.26f).toFloat()
                    val x2 = cx + (Math.cos(a) * s * 0.38f).toFloat()
                    val y2 = cy + (Math.sin(a) * s * 0.38f).toFloat()
                    c.drawLine(x1, y1, x2, y2, p)
                }
            }
            CC_VOL -> {
                val sp = android.graphics.Path()
                sp.moveTo(cx - s * 0.32f, cy - s * 0.11f)
                sp.lineTo(cx - s * 0.15f, cy - s * 0.11f)
                sp.lineTo(cx + s * 0.05f, cy - s * 0.27f)
                sp.lineTo(cx + s * 0.05f, cy + s * 0.27f)
                sp.lineTo(cx - s * 0.15f, cy + s * 0.11f)
                sp.lineTo(cx - s * 0.32f, cy + s * 0.11f)
                sp.close()
                p.style = Paint.Style.FILL
                c.drawPath(sp, p)
                p.style = Paint.Style.STROKE
                for (r in floatArrayOf(0.20f, 0.31f)) {
                    c.drawArc(cx + s * 0.02f - r * s, cy - r * s,
                        cx + s * 0.02f + r * s, cy + r * s, -55f, 110f, false, p)
                }
            }
            CC_SPARKLE -> {
                val path = android.graphics.Path()
                path.moveTo(cx, cy - s * 0.34f)
                path.quadTo(cx + s * 0.08f, cy - s * 0.08f, cx + s * 0.34f, cy)
                path.quadTo(cx + s * 0.08f, cy + s * 0.08f, cx, cy + s * 0.34f)
                path.quadTo(cx - s * 0.08f, cy + s * 0.08f, cx - s * 0.34f, cy)
                path.quadTo(cx - s * 0.08f, cy - s * 0.08f, cx, cy - s * 0.34f)
                path.close()
                p.style = Paint.Style.FILL
                c.drawPath(path, p)
            }
            CC_PAINT -> {
                c.drawCircle(cx, cy, s * 0.27f, p)
                p.style = Paint.Style.FILL
                c.drawCircle(cx - s * 0.10f, cy - s * 0.07f, s * 0.05f, p)
                c.drawCircle(cx + s * 0.11f, cy - s * 0.10f, s * 0.05f, p)
                c.drawCircle(cx + s * 0.03f, cy + s * 0.12f, s * 0.05f, p)
            }
            CC_CLOCK -> {
                c.drawCircle(cx, cy, s * 0.30f, p)
                c.drawLine(cx, cy, cx, cy - s * 0.19f, p)
                c.drawLine(cx, cy, cx + s * 0.14f, cy + s * 0.08f, p)
                p.style = Paint.Style.FILL
                c.drawCircle(cx, cy, s * 0.035f, p)
            }
            CC_SLIDERS -> {
                c.drawLine(cx - s * 0.26f, cy - s * 0.11f, cx + s * 0.26f, cy - s * 0.11f, p)
                c.drawLine(cx - s * 0.26f, cy + s * 0.11f, cx + s * 0.26f, cy + s * 0.11f, p)
                p.style = Paint.Style.FILL
                c.drawCircle(cx - s * 0.08f, cy - s * 0.11f, s * 0.075f, p)
                c.drawCircle(cx + s * 0.10f, cy + s * 0.11f, s * 0.075f, p)
            }
            CC_GEAR -> {
                c.drawCircle(cx, cy, s * 0.15f, p)
                for (k in 0 until 8) {
                    val a = Math.PI * k / 4.0
                    val x1 = cx + (Math.cos(a) * s * 0.21f).toFloat()
                    val y1 = cy + (Math.sin(a) * s * 0.21f).toFloat()
                    val x2 = cx + (Math.cos(a) * s * 0.33f).toFloat()
                    val y2 = cy + (Math.sin(a) * s * 0.33f).toFloat()
                    c.drawLine(x1, y1, x2, y2, p)
                }
                p.style = Paint.Style.FILL
                c.drawCircle(cx, cy, s * 0.05f, p)
            }
            CC_HOUSE -> {
                c.drawLine(cx - s * 0.34f, cy + s * 0.0f, cx, cy - s * 0.32f, p)
                c.drawLine(cx, cy - s * 0.32f, cx + s * 0.34f, cy + s * 0.0f, p)
                c.drawRect(cx - s * 0.23f, cy + s * 0.0f, cx + s * 0.23f, cy + s * 0.33f, p)
                c.drawRect(cx - s * 0.06f, cy + s * 0.12f, cx + s * 0.06f, cy + s * 0.33f, p)
            }
            CC_BELL -> {
                c.drawArc(cx - s * 0.24f, cy - s * 0.28f, cx + s * 0.24f, cy + s * 0.20f,
                    180f, 180f, false, p)
                c.drawLine(cx - s * 0.24f, cy - s * 0.04f, cx - s * 0.24f, cy + s * 0.20f, p)
                c.drawLine(cx + s * 0.24f, cy - s * 0.04f, cx + s * 0.24f, cy + s * 0.20f, p)
                c.drawLine(cx - s * 0.30f, cy + s * 0.20f, cx + s * 0.30f, cy + s * 0.20f, p)
                p.style = Paint.Style.FILL
                c.drawCircle(cx, cy - s * 0.30f, s * 0.045f, p)
                c.drawCircle(cx, cy + s * 0.31f, s * 0.055f, p)
            }
            CC_NOTE -> {
                p.style = Paint.Style.FILL
                c.drawCircle(cx - s * 0.13f, cy + s * 0.24f, s * 0.095f, p)
                c.drawCircle(cx + s * 0.21f, cy + s * 0.28f, s * 0.08f, p)
                p.style = Paint.Style.STROKE
                c.drawLine(cx - s * 0.04f, cy + s * 0.24f, cx - s * 0.04f, cy - s * 0.26f, p)
                c.drawLine(cx + s * 0.29f, cy + s * 0.28f, cx + s * 0.29f, cy - s * 0.20f, p)
                c.drawLine(cx - s * 0.04f, cy - s * 0.26f, cx + s * 0.29f, cy - s * 0.20f, p)
            }
            CC_PLAY -> {
                p.style = Paint.Style.FILL
                val path = android.graphics.Path()
                path.moveTo(cx - s * 0.16f, cy - s * 0.26f)
                path.lineTo(cx - s * 0.16f, cy + s * 0.26f)
                path.lineTo(cx + s * 0.24f, cy)
                path.close()
                c.drawPath(path, p)
            }
            CC_PAUSE -> {
                p.style = Paint.Style.FILL
                c.drawRect(cx - s * 0.21f, cy - s * 0.26f, cx - s * 0.06f, cy + s * 0.26f, p)
                c.drawRect(cx + s * 0.06f, cy - s * 0.26f, cx + s * 0.21f, cy + s * 0.26f, p)
            }
            CC_PREV -> {
                p.style = Paint.Style.FILL
                c.drawRect(cx - s * 0.28f, cy - s * 0.26f, cx - s * 0.19f, cy + s * 0.26f, p)
                val path = android.graphics.Path()
                path.moveTo(cx + s * 0.26f, cy - s * 0.26f)
                path.lineTo(cx + s * 0.26f, cy + s * 0.26f)
                path.lineTo(cx - s * 0.13f, cy)
                path.close()
                c.drawPath(path, p)
            }
            CC_NEXT -> {
                p.style = Paint.Style.FILL
                c.drawRect(cx + s * 0.19f, cy - s * 0.26f, cx + s * 0.28f, cy + s * 0.26f, p)
                val path = android.graphics.Path()
                path.moveTo(cx - s * 0.26f, cy - s * 0.26f)
                path.lineTo(cx - s * 0.26f, cy + s * 0.26f)
                path.lineTo(cx + s * 0.13f, cy)
                path.close()
                c.drawPath(path, p)
            }
            CC_AIRPLAY_AUDIO -> {
                // AirPlay audio mark: a fan of arcs over a triangle.
                val oy = cy + s * 0.36f
                for (r in floatArrayOf(0.18f, 0.31f, 0.44f)) {
                    c.drawArc(cx - r * s, oy - r * s, cx + r * s, oy + r * s,
                        205f, 130f, false, p)
                }
                p.style = Paint.Style.FILL
                val tri = android.graphics.Path()
                tri.moveTo(cx, cy + s * 0.04f)
                tri.lineTo(cx + s * 0.20f, cy + s * 0.40f)
                tri.lineTo(cx - s * 0.20f, cy + s * 0.40f)
                tri.close()
                c.drawPath(tri, p)
            }
            CC_CAST -> {
                // AirPlay mark, same geometry as the UCRT icon
                // (24x24 grid): a hollow screen + a filled triangle.
                val u = s / 24f
                fun gx(px: Float) = cx + (px - 12f) * u
                fun gy(py: Float) = cy + (py - 12f) * u
                c.drawRoundRect(gx(2.5f), gy(3.5f), gx(21.5f), gy(17.5f),
                    2.5f * u, 2.5f * u, p)
                p.style = Paint.Style.FILL
                val tri = android.graphics.Path()
                tri.moveTo(gx(12f), gy(11.5f))
                tri.lineTo(gx(18.2f), gy(21f))
                tri.lineTo(gx(5.8f), gy(21f))
                tri.close()
                c.drawPath(tri, p)
            }
        }
    }

}
