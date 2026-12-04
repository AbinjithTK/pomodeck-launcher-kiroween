package com.ajstudio.pomodecklauncher.domain

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/**
 * A deterministic wandering path for one ghost. Waypoints are joined by cubic Hermite curves whose tangents are the
 * bisector of the way in and the way out, so direction and speed change gradually and never jump. Between visible
 * stretches the ghost may leave through a random edge, stay away 2 to 5 seconds and come back from another edge.
 * Ask for any time; the path extends itself in order. Positions are 0..1 across the page.
 */
class GhostTrack(seed: Long, private val cols: Int = 4, private val rows: Int = 5) {
    private class Wp(val x: Float, val y: Float, val vx: Float, val vy: Float, val t: Long)
    private class Piece(val t0: Long, val t1: Long, val pts: List<Wp>, val away: Boolean)

    private val rnd = Random(seed)
    private val pieces = ArrayList<Piece>()
    private var end = 0L
    private var cur = 0
    private var cx = 0.1f + 0.8f * rnd.nextFloat()
    private var cy = 0.1f + 0.8f * rnd.nextFloat()
    private var dir = rnd.nextFloat() * 6.2832f
    private var reentering = false

    private fun inside(x: Float, y: Float) = x in 0.03f..0.97f && y in 0.03f..0.97f
    private fun out(x: Float, y: Float) = x < 0f || x > 1f || y < 0f || y > 1f
    private fun norm(x: Float, y: Float): Pair<Float, Float>? { val l = hypot(x, y); return if (l < 0.12f) null else (x / l to y / l) }

    private fun outside(edge: Int, along: Float): Pair<Float, Float> = when (edge) {
        0 -> -0.12f to along
        1 -> 1.12f to along
        2 -> along to -0.12f
        else -> along to 1.12f
    }

    private fun extend() {
        val first = pieces.isEmpty()
        val raw = ArrayList<Triple<Float, Float, Float>>() // x, y, speed
        // Lower top speed and gentler turns than before, so the wandering reads as a slow drift.
        val base = 0.28f + 0.14f * rnd.nextFloat()
        fun sp() = (base + 0.08f * (rnd.nextFloat() - 0.5f)).coerceIn(0.24f, 0.45f)
        var x = cx; var y = cy; var d = dir
        raw += Triple(x, y, sp())
        if (reentering) {
            reentering = false
            // Back on screen: it heads for a random cell and lingers there a moment before wandering again (visual only).
            val ex = (rnd.nextInt(cols) + 0.5f) / cols; val ey = (rnd.nextInt(rows) + 0.5f) / rows
            raw += Triple(ex, ey, 0.25f)
            val a0 = rnd.nextFloat() * 6.2832f
            raw += Triple((ex + cos(a0) * 0.08f).coerceIn(0.03f, 0.97f), (ey + sin(a0) * 0.06f).coerceIn(0.03f, 0.97f), 0.24f)
            raw += Triple((ex + cos(a0 + 2.4f) * 0.08f).coerceIn(0.03f, 0.97f), (ey + sin(a0 + 2.4f) * 0.06f).coerceIn(0.03f, 0.97f), 0.26f)
            x = raw.last().first; y = raw.last().second; d = a0 + 2.4f
        }
        val n = 3 + rnd.nextInt(3)
        for (i in 0 until n) {
            var ok = false
            var nx = x; var ny = y; var nd = d
            for (k in 0 until 16) {
                val turn = (rnd.nextFloat() - 0.5f) * 2f * 1.2f
                val len = 0.3f + 0.3f * rnd.nextFloat()
                nd = d + (if (k >= 8) -turn else turn)
                nx = x + cos(nd) * len; ny = y + sin(nd) * len
                if (inside(nx, ny)) { ok = true; break }
            }
            if (!ok) { nd = atan2(0.5f - y, 0.5f - x); nx = x + cos(nd) * 0.3f; ny = y + sin(nd) * 0.3f }
            x = nx.coerceIn(0.03f, 0.97f); y = ny.coerceIn(0.03f, 0.97f); d = nd
            raw += Triple(x, y, sp())
        }
        val leaves = (end > 2500 || !first) && rnd.nextFloat() < 0.55f
        if (leaves) {
            val (ox, oy) = outside(rnd.nextInt(4), rnd.nextFloat())
            raw += Triple(ox, oy, 0.5f)
        }
        val ts = LongArray(raw.size)
        var tt = end
        for (i in raw.indices) {
            if (i > 0) {
                val a = raw[i - 1]; val b = raw[i]
                val len = hypot(b.first - a.first, b.second - a.second).coerceAtLeast(0.05f)
                tt += (len / ((a.third + b.third) / 2f) * 1000f).toLong().coerceAtLeast(450L)
            }
            ts[i] = tt
        }
        val wps = ArrayList<Wp>()
        for (i in raw.indices) {
            val p = raw[i]
            val din = if (i > 0) norm(p.first - raw[i - 1].first, p.second - raw[i - 1].second) else null
            val dout = if (i < raw.size - 1) norm(raw[i + 1].first - p.first, raw[i + 1].second - p.second) else null
            val b = if (din != null && dout != null) (norm(din.first + dout.first, din.second + dout.second) ?: dout) else (din ?: dout ?: (1f to 0f))
            wps += Wp(p.first, p.second, b.first * p.third, b.second * p.third, ts[i])
        }
        pieces += Piece(ts.first(), ts.last(), wps, false)
        end = ts.last()
        if (leaves) {
            val away = 2100L + rnd.nextInt(2300)
            val l = raw.last()
            pieces += Piece(end, end + away, listOf(Wp(l.first, l.second, 0f, 0f, end)), true)
            end += away
            val (ex, ey) = outside(rnd.nextInt(4), rnd.nextFloat())
            cx = ex; cy = ey; dir = atan2(0.5f - ey, 0.5f - ex); reentering = true
        } else { cx = x; cy = y; dir = d }
    }

    fun at(tMs: Long): GhostWander.Pose {
        val t = tMs.coerceAtLeast(0L)
        while (end <= t || pieces.isEmpty()) extend()
        if (cur >= pieces.size) cur = 0
        // Trails and the bank look a little back in time: step back rather than scan from the start.
        while (cur > 0 && pieces[cur].t0 > t) cur--
        while (pieces[cur].t1 <= t) cur++
        val pc = pieces[cur]
        if (pc.away) { val w = pc.pts[0]; return GhostWander.Pose(w.x, w.y, GhostWander.Phase.AWAY, 0f, 0f) }
        var i = 0
        while (i < pc.pts.size - 2 && pc.pts[i + 1].t <= t) i++
        val a = pc.pts[i]; val b = pc.pts[i + 1]
        val dt = (b.t - a.t) / 1000f
        val u = ((t - a.t) / 1000f / dt).coerceIn(0f, 1f)
        val u2 = u * u; val u3 = u2 * u
        val h00 = 2 * u3 - 3 * u2 + 1; val h10 = u3 - 2 * u2 + u; val h01 = -2 * u3 + 3 * u2; val h11 = u3 - u2
        var x = h00 * a.x + h10 * dt * a.vx + h01 * b.x + h11 * dt * b.vx
        var y = h00 * a.y + h10 * dt * a.vy + h01 * b.y + h11 * dt * b.vy
        val d00 = 6 * u2 - 6 * u; val d10 = 3 * u2 - 4 * u + 1; val d01 = -6 * u2 + 6 * u; val d11 = 3 * u2 - 2 * u
        val vx = (d00 * a.x + d10 * dt * a.vx + d01 * b.x + d11 * dt * b.vx) / dt
        val vy = (d00 * a.y + d10 * dt * a.vy + d01 * b.y + d11 * dt * b.vy) / dt
        val endsOut = out(pc.pts.last().x, pc.pts.last().y)
        val startsOut = out(pc.pts.first().x, pc.pts.first().y)
        // The last stretch before leaving eases straight out, so a ghost that has left the screen never dips back in.
        if (endsOut && i == pc.pts.size - 2) { val e = u * u * (3f - 2f * u) * 0.5f + u * 0.5f; x = a.x + (b.x - a.x) * e; y = a.y + (b.y - a.y) * e }
        val phase = when {
            endsOut && i == pc.pts.size - 2 -> GhostWander.Phase.LEAVING
            startsOut && i == 0 -> GhostWander.Phase.ENTERING
            else -> GhostWander.Phase.WANDER
        }
        if (phase == GhostWander.Phase.WANDER || (phase == GhostWander.Phase.ENTERING && u > 0.4f)) { x = x.coerceIn(0f, 1f); y = y.coerceIn(0f, 1f) }
        return GhostWander.Pose(x, y, phase, vx, vy)
    }
}
