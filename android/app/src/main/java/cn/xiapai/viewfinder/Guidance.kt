package cn.xiapai.viewfinder

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.*

internal data class Pt(val x: Float, val y: Float, val confidence: Float = 1f) {
    operator fun plus(p: Pt) = Pt(x + p.x, y + p.y)
    operator fun minus(p: Pt) = Pt(x - p.x, y - p.y)
    operator fun times(scale: Float) = Pt(x * scale, y * scale)
    val length get() = hypot(x, y)
    val visible get() = confidence >= .60f && x in 0f..1f && y in 0f..1f
}

internal data class Frame(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    init { require(left < right && top < bottom) }
    val w get() = right - left
    val h get() = bottom - top
    val center get() = Pt((left + right) / 2, (top + bottom) / 2)
    fun project(p: Pt) = Pt(left + p.x * w, top + p.y * h, p.confidence)
    fun unit(): Frame {
        require(left >= 0 && right <= 1 && top >= 0 && bottom <= 1)
        return this
    }

    // FILL_CENTER projection of an upright uncropped image into a viewport.
    fun centerCrop(sourceAspect: Float, viewAspect: Float): Frame {
        require(sourceAspect > 0 && viewAspect > 0)
        val sx = max(1f, sourceAspect / viewAspect)
        val sy = max(1f, viewAspect / sourceAspect)
        return Frame((left - .5f) * sx + .5f, (top - .5f) * sy + .5f,
            (right - .5f) * sx + .5f, (bottom - .5f) * sy + .5f)
    }

    // Fit the same unwarped figure into the guide and the exported frame.
    fun fit(ratio: Float, viewAspect: Float): Frame {
        val scale = ratio / viewAspect
        val height = min(h, w / scale)
        return around(center, height * scale, height)
    }

    fun move(delta: Pt = Pt(0f, 0f), zoom: Float = 1f, pivot: Pt = center): Frame {
        val scale = zoom.coerceIn(min(1f, .24f / h), min(.98f / w, .98f / h).coerceAtLeast(1f))
        return around(pivot + (center - pivot) * scale + delta, w * scale, h * scale)
    }

    companion object {
        val offline = Frame(.18f, .14f, .82f, .90f)
        fun around(center: Pt, width: Float, height: Float): Frame {
            val x = (center.x - width / 2).coerceIn(0f, (1f - width).coerceAtLeast(0f))
            val y = (center.y - height / 2).coerceIn(0f, (1f - height).coerceAtLeast(0f))
            return Frame(x, y, (x + width).coerceAtMost(1f), (y + height).coerceAtMost(1f))
        }
    }
}

internal data class Pose(
    val id: String, val name: String, val scene: String, val cue: String,
    val kind: String, val ratio: Float, val points: Map<Int, Pt>
) {
    fun targets(frame: Frame, aspect: Float) = frame.fit(ratio, aspect).let { box ->
        points.mapValues { box.project(it.value) }
    }
    val typeName get() = when (kind) { "half" -> "半身"; "seat" -> "坐姿"; else -> "全身" }
}

internal fun parseCatalog(text: String): List<Pose> {
    val items = JSONArray(text)
    return List(items.length()) { i ->
        val o = items.getJSONObject(i)
        val data = o.getJSONObject("points")
        val points = data.keys().asSequence().associate { key ->
            val a = data.getJSONArray(key)
            key.toInt() to Pt(a.getDouble(0).toFloat(), a.getDouble(1).toFloat())
        }
        val pose = Pose(o.getString("id"), o.getString("name"), o.getString("scene"),
            o.getString("cue"), o.getString("kind"), o.getDouble("ratio").toFloat(), points)
        require(pose.kind in setOf("full", "half", "seat") && pose.ratio in .2f..1.5f)
        val keys = listOf(0, 11, 12, 13, 14, 15, 16, 23, 24, 25, 26, 27, 28)
        require(keys.take(if (pose.kind == "half") 9 else 13).all { points[it]?.visible == true })
        pose
    }.also { list -> require(list.isNotEmpty() && list.distinctBy { it.id }.size == list.size) }
}

internal data class Obstacle(val frame: Frame, val tip: String)
internal data class Advice(
    val source: String, val summary: String, val zoom: Float, val frame: Frame,
    val pose: Pose, val cue: String, val obstacles: List<Obstacle>
)

private fun JSONObject.box(key: String): Frame {
    val a = getJSONArray(key)
    require(a.length() == 4)
    val values = List(4) { (a.get(it) as Number).toFloat() }
    return Frame(values[0], values[1], values[2], values[3]).unit()
}

internal fun parseAdvice(text: String, poses: List<Pose>, source: String): Advice {
    val o = JSONObject(text)
    require(o.get("version") == 2 && o.getString("source") == source)
    val pose = poses.single { it.id == o.getString("matched_pose_id") }
    val avoid = o.getJSONArray("distractions")
    require(avoid.length() <= 5)
    val zoom = (o.get("recommended_zoom") as Number).toFloat()
    require(zoom in listOf(.6f, 1f, 2f, 3.5f))
    val cue = o.getString("action_cue")
    require(cue == pose.cue)
    val summary = o.getString("scene_summary")
    require(summary.isNotBlank() && summary.length <= 250)
    return Advice(source, summary, zoom, o.box("subject_box_2d"), pose, cue,
        List(avoid.length()) {
            val d = avoid.getJSONObject(it)
            Obstacle(d.box("box_2d"), d.getString("avoid_tip").take(180))
        })
}

internal enum class Match(val label: String) {
    EMPTY("等人物入镜"), HIDDEN("请露出主要关节"), LEFT("往画面左侧移"), RIGHT("往画面右侧移"),
    UP("往画面上方移"), DOWN("往画面下方移"), NEAR("靠近镜头一点"), FAR("离镜头远一点"),
    ACTION("站位已对 · 调整动作"), HOLD("保持动作"), GOOD("姿势贴合 · 可以拍了")
}

internal fun evaluate(target: Map<Int, Pt>, seen: Map<Int, Pt>, aspect: Float): Match {
    if (seen.isEmpty()) return Match.EMPTY
    if (target.keys.any { seen[it]?.visible != true }) return Match.HIDDEN
    fun pixels(points: Map<Int, Pt>, i: Int) = points.getValue(i).let { Pt(it.x * aspect, it.y) }
    fun mid(p: Map<Int, Pt>, i: Int) = (pixels(p, i) + pixels(p, i + 1)) * .5f
    val targetChest = mid(target, 11)
    val chest = mid(seen, 11)
    val torso = (targetChest - mid(target, 23)).length
    val actual = (chest - mid(seen, 23)).length
    if (torso < .01f || actual < .01f) return Match.HIDDEN
    val delta = targetChest - chest
    val tolerance = torso * .23f
    if (abs(delta.x) > tolerance) return if (delta.x < 0) Match.LEFT else Match.RIGHT
    if (abs(delta.y) > tolerance) return if (delta.y < 0) Match.UP else Match.DOWN
    if (actual < torso * .78f) return Match.NEAR
    if (actual > torso * 1.23f) return Match.FAR

    val errors = target.keys.map { i ->
        val a = (pixels(target, i) - targetChest) * (1f / torso)
        val b = (pixels(seen, i) - chest) * (1f / actual)
        (a - b).length
    }
    if (errors.max() > .52f || errors.average() > .24) return Match.ACTION
    for (i in listOf(11, 12, 13, 14, 23, 24, 25, 26)) {
        if (i + 2 !in target) continue
        val a = pixels(target, i + 2) - pixels(target, i)
        val b = pixels(seen, i + 2) - pixels(seen, i)
        // Ignore heavily foreshortened target segments.
        if (a.length < torso * .16f) continue
        if (b.length < actual * .08f ||
            (a.x * b.x + a.y * b.y) < .70f * a.length * b.length) return Match.ACTION
    }
    return Match.HOLD
}

internal class StableMatch {
    private var since = 0L
    private var last = 0L
    private var count = 0
    fun feed(value: Match, timeMs: Long): Match {
        if (value != Match.HOLD || timeMs - last !in 1..600) count = 0
        last = timeMs
        if (value != Match.HOLD) return value
        if (count++ == 0) since = timeMs
        return if (count >= 4 && timeMs - since >= 550) Match.GOOD else Match.HOLD
    }
}

internal class TiltFilter {
    private var changed = 0L
    private var candidate = false
    private var tilted = false
    fun update(degrees: Float, now: Long): Boolean {
        val next = degrees > if (tilted) 12f else 21f
        if (next != candidate) {
            candidate = next
            changed = now
        }
        if (now - changed >= 500) tilted = candidate
        return tilted
    }
}

/** Main-thread generation guard. Cancelling invalidates queued and in-flight callbacks. */
internal class RequestGate {
    private var serial = 0L
    private var active: Long? = null
    fun begin(): Long? {
        if (active != null) return null
        return (++serial).also { active = it }
    }
    fun cancel() { active = null }
    fun accept(id: Long): Boolean {
        if (active != id) return false
        active = null
        return true
    }
}
