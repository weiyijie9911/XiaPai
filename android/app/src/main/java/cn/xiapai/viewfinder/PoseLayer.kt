package cn.xiapai.viewfinder

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.min

internal fun drawGuide(canvas: Canvas, width: Int, height: Int, pose: Pose, frame: Frame,
                       obstacles: List<Obstacle>, detected: Map<Int, Pt>, good: Boolean) {
    if (width <= 0 || height <= 0) return
    val w = width.toFloat()
    val h = height.toFloat()
    val targets = pose.targets(frame, w / h)
    val pen = Paint(Paint.ANTI_ALIAS_FLAG)
    val stroke = (min(w,h) / 270).coerceAtLeast(1.6f)
    fun point(i: Int) = targets.getValue(i).let { Pt(it.x*w, it.y*h) }
    fun rect(f: Frame) = RectF(f.left*w, f.top*h, f.right*w, f.bottom*h)
    val figure = Path()
    val spacing = (point(11) - point(12)).length
    fun oval(c: Pt, rx: Float, ry: Float) {
        figure.op(Path().apply { addOval(c.x-rx, c.y-ry, c.x+rx, c.y+ry, Path.Direction.CW) }, Path.Op.UNION)
    }
    fun limb(a: Pt, b: Pt, thickness: Float) {
        val line = Path().apply { moveTo(a.x, a.y); lineTo(b.x, b.y) }
        val shape = Path()
        pen.style = Paint.Style.STROKE
        pen.strokeWidth = thickness
        pen.strokeCap = Paint.Cap.ROUND
        pen.getFillPath(line, shape)
        figure.op(shape, Path.Op.UNION)
    }
    val head = point(0)
    val neck = (point(11) + point(12)) * .5f
    oval(head, spacing*.25f, spacing*.34f)
    limb(head, neck, spacing*.29f)
    val body = Path().apply {
        moveTo(point(11).x,point(11).y)
        for (id in listOf(12,24,23)) lineTo(point(id).x,point(id).y)
        close()
    }
    figure.op(body, Path.Op.UNION)
    for ((a,b) in listOf(11 to 13,13 to 15,12 to 14,14 to 16,
                          23 to 25,25 to 27,24 to 26,26 to 28)) {
        if (b in targets) limb(point(a), point(b), spacing * if (a >= 23) .28f else .19f)
    }
    pen.style = Paint.Style.FILL
    pen.color = Color.argb(40,255,255,255)
    canvas.drawPath(figure, pen)
    pen.style = Paint.Style.STROKE
    pen.strokeWidth = stroke * 2
    pen.color = Color.argb(180,26,46,40)
    canvas.drawPath(figure, pen)
    pen.strokeWidth = stroke
    pen.color = if (good) Color.rgb(118,248,169) else Color.WHITE
    canvas.drawPath(figure, pen)
    // Show overlapping forearms inside the torso silhouette.
    pen.strokeWidth = stroke * .85f
    pen.strokeCap = Paint.Cap.ROUND
    for ((shoulder, elbow, wrist) in listOf(Triple(11,13,15), Triple(12,14,16))) {
        val line = Path().apply {
            moveTo(point(shoulder).x,point(shoulder).y)
            lineTo(point(elbow).x,point(elbow).y)
            lineTo(point(wrist).x,point(wrist).y)
        }
        pen.color = Color.argb(165,20,43,36)
        pen.strokeWidth = stroke*1.8f
        canvas.drawPath(line,pen)
        pen.color = if (good) Color.rgb(118,248,169) else Color.WHITE
        pen.strokeWidth = stroke*.82f
        canvas.drawPath(line,pen)
        canvas.drawCircle(point(wrist).x,point(wrist).y,stroke*1.8f,pen)
    }
    pen.pathEffect = android.graphics.DashPathEffect(floatArrayOf(stroke*3,stroke*2), 0f)
    canvas.drawRoundRect(rect(frame), stroke*3,stroke*3,pen)
    pen.color = Color.rgb(255,150,104)
    obstacles.forEach { canvas.drawRect(rect(it.frame), pen) }
    pen.pathEffect = null
    pen.style = Paint.Style.FILL
    pen.color = Color.rgb(149,231,213)
    for (id in targets.keys) detected[id]?.takeIf { it.visible }?.let {
        canvas.drawCircle(it.x*w,it.y*h,stroke*1.35f,pen)
    }
}
