package cn.xiapai.viewfinder

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class GuidanceTest {
    private val catalog = parseCatalog(File("../../resources/poses/catalog.json").readText())
    private val pose = catalog.first()
    private val target = pose.targets(Frame.offline, .69f)

    @Test fun canonicalCatalog() {
        assertTrue(catalog.size >= 20)
        assertEquals(setOf("full", "half", "seat"), catalog.map { it.kind }.toSet())
        for (p in catalog) {
            assertTrue(p.cue.isNotBlank() && p.name.isNotBlank() && p.scene.isNotBlank())
            for (aspect in listOf(.46f, .75f, 1f, 1.8f)) {
                val pts = p.targets(Frame.offline, aspect)
                assertTrue(pts.values.all { it.visible })
                assertEquals(Match.HOLD, evaluate(pts, pts, aspect))
            }
        }
    }

    @Test fun cropAndTransform() {
        val f = Frame(0f, 0f, 1f, 1f)
        assertEquals(f, f.centerCrop(.75f, .75f))
        val wide = f.centerCrop(1.5f, .75f)
        assertEquals(Frame(-.5f, 0f, 1.5f, 1f), wide)
        assertEquals(Pt(.5f, .5f), wide.center)
        assertEquals(Frame(0f, -.5f, 1f, 1.5f), f.centerCrop(.75f, 1.5f))
        assertEquals(Pt(0f, 0f), f.project(Pt(0f, 0f)))
        assertEquals(Pt(1f, 1f), f.project(Pt(1f, 1f)))
        assertEquals(Pt(1f, 0f), f.project(Pt(1f, 0f)))
        assertEquals(Pt(0f, 1f), f.project(Pt(0f, 1f)))
    }

    @Test fun pointsFollowDraggedFigure() {
        val moved = Frame.offline.move(Pt(.05f, -.02f), .85f)
        val next = pose.targets(moved, .69f)
        for ((id, p) in target) {
            val expected = moved.center + (p - Frame.offline.center) * .85f
            assertEquals(expected.x, next.getValue(id).x, .00001f)
            assertEquals(expected.y, next.getValue(id).y, .00001f)
        }
        for (offset in listOf(-3f, 0f, 3f)) {
            moved.move(Pt(offset, offset), 30f).unit()
            moved.move(Pt(offset, offset), .01f).unit()
        }
    }

    @Test fun missingOrOccludedBody() {
        assertEquals(Match.EMPTY, evaluate(target, emptyMap(), .69f))
        assertEquals(Match.HIDDEN, evaluate(target, target - 15, .69f))
        val weak = target + (16 to target.getValue(16).copy(confidence = .3f))
        assertEquals(Match.HIDDEN, evaluate(target, weak, .69f))
        assertEquals(Match.HIDDEN, evaluate(target, target + (0 to Pt(-.1f, .2f)), .69f))
    }

    @Test fun positionAndActionDiffer() {
        val wrong = target + (15 to Pt(.6f, .71f))
        assertEquals(Match.ACTION, evaluate(target, wrong, .69f))
        val shift = target.mapValues { it.value + Pt(.12f, 0f) }
        assertEquals(Match.LEFT, evaluate(target, shift, .69f))
        val small = target.mapValues { Pt(.5f, .31f) + (it.value - Pt(.5f, .31f)) * .5f }
        assertEquals(Match.NEAR, evaluate(target, small, .69f))
    }

    @Test fun noGreenWithoutStableFrames() {
        val filter = StableMatch()
        for (t in listOf(100L, 300L, 510L)) assertEquals(Match.HOLD, filter.feed(Match.HOLD, t))
        assertEquals(Match.GOOD, filter.feed(Match.HOLD, 700))
        assertEquals(Match.EMPTY, filter.feed(Match.EMPTY, 800))
        assertEquals(Match.HOLD, filter.feed(Match.HOLD, 900))
        assertEquals(Match.HOLD, filter.feed(Match.HOLD, 1800))
    }

    @Test fun tiltDebounces() {
        val f = TiltFilter()
        assertFalse(f.update(-30f, 0))
        assertFalse(f.update(26f, 100))
        assertFalse(f.update(25f, 450))
        assertTrue(f.update(26f, 610))
        assertTrue(f.update(18f, 800))
        assertTrue(f.update(0f, 900))
        assertFalse(f.update(0f, 1410))
    }

    @Test fun cancelledCallsNeverWin() {
        val gate = RequestGate()
        val obsolete = gate.begin()!!
        assertNull(gate.begin())
        gate.cancel()
        val fresh = gate.begin()!!
        assertFalse(gate.accept(obsolete))
        assertTrue(gate.accept(fresh))
        assertFalse(gate.accept(fresh))
    }

    @Test fun rejectInvalidAdvice() {
        val sample = """{"version":2,"source":"mock","scene_summary":"示例","recommended_zoom":1,
            "matched_pose_id":"hall_turn","action_cue":"${pose.cue}",
            "subject_box_2d":[0.32,0.18,0.68,0.92],"distractions":[]}"""
        assertEquals(pose, parseAdvice(sample, catalog, "mock").pose)
        for (bad in listOf(sample.replace("0.32", "320"), sample.replace("0.68", "0.12"),
            sample.replace("hall_turn", "unknown"), sample.replace("mock", "qwen"),
            sample.replace("0.92", "1.2"), "bad", sample.replace("\"version\":2", "\"version\":1"))) {
            assertTrue(runCatching { parseAdvice(bad, catalog, "mock") }.isFailure)
        }
    }
}
