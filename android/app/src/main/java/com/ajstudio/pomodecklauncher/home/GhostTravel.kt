package com.ajstudio.pomodecklauncher.home

/**
 * The look of a haunt move. The ghost drifts over the grid, pauses over one or two spots as if looking for a
 * place to hide, then slips into the gap. The other apps shift along when it starts the last leg ([flipAt]), so
 * the gap is open when it arrives. Positions are absolute page cells (col, row); the tile subtracts the cell it
 * currently sits in. When the app is first haunted its icon turns into the ghost at the start. No shake, no bounce.
 */
object GhostTravel {
    const val MS = 1400
    const val DWELL = 160
    private const val TURN_END = 0.18f

    private fun smooth(f: Float): Float { val c = f.coerceIn(0f, 1f); return c * c * (3f - 2f * c) }

    /** The first leg leaves at full speed and slows into its stop, so the ghost answers the tap on the same frame. */
    private fun launch(f: Float): Float { val c = 1f - f.coerceIn(0f, 1f); return 1f - c * c * c }

    /** Time of one drift leg between two stops. */
    fun legMs(peeks: Int) = (MS - DWELL * peeks) / (peeks + 1)

    /** When the others start to shift: the start of the last leg. */
    fun flipAt(peeks: Int) = MS - legMs(peeks)

    /** 0 while it is the icon, 1 once it is the ghost. Without [fresh] it is already the ghost. */
    fun morph(t: Int, fresh: Boolean): Float = if (!fresh) 1f else smooth(t.toFloat() / (MS * TURN_END))

    /** The ghost settles for this long after it arrives (a small squash), so the clock runs to [TOTAL_MS]. */
    const val LAND_MS = 200
    const val TOTAL_MS = MS + LAND_MS
    private const val BULGE = 0.28f
    private const val BANK_MAX = 12f
    private const val BOB_CELLS = 0.045f

    /** How the ghost is drawn at a time: position, bank (degrees, leans into travel), bob (cells, only while flying), landing squash. */
    data class Pose(val x: Float, val y: Float, val bankDeg: Float, val bobCells: Float, val scaleX: Float, val scaleY: Float)

    fun pose(path: List<Pair<Int, Int>>, t: Int, cols: Int = Int.MAX_VALUE, rowMin: Int = 0, rowMax: Int = Int.MAX_VALUE): Pose {
        val (x, y) = at(path, t, cols, rowMin, rowMax)
        val a = at(path, t - 20, cols, rowMin, rowMax); val b = at(path, t + 20, cols, rowMin, rowMax)
        val vx = b.first - a.first
        val speed = kotlin.math.sqrt(vx * vx + (b.second - a.second) * (b.second - a.second))
        val bank = (vx * 40f).coerceIn(-BANK_MAX, BANK_MAX)
        // The bob keeps going through the pauses, so the ghost hovers over a stop instead of freezing there.
        val env = if (t <= 0 || t >= MS) 0f else kotlin.math.sin(Math.PI * t / MS).toFloat()
        val bob = kotlin.math.sin(t / 85.0).toFloat() * BOB_CELLS * env * (0.6f + 0.4f * (speed / 0.08f).coerceIn(0f, 1f))
        val u = ((t - MS).toFloat() / LAND_MS).coerceIn(0f, 1f)
        val squash = if (t < MS) 0f else kotlin.math.sin(Math.PI * u).toFloat() * 0.1f
        return Pose(x, y, bank, bob, 1f + squash * 0.8f, 1f - squash)
    }

    /**
     * Absolute cell position (col, row) at [t] ms along [path] (start, peeks, end). Each leg is a gentle arc (sideways
     * bulge, zero at both ends, side alternates per leg) eased in and out. At or after [MS] it is the end.
     * [cols] keeps the arc inside the page's columns; [rowMin] and [rowMax] keep it inside a section's rows.
     */
    fun at(path: List<Pair<Int, Int>>, t: Int, cols: Int = Int.MAX_VALUE, rowMin: Int = 0, rowMax: Int = Int.MAX_VALUE): Pair<Float, Float> {
        val end = path.last()
        if (path.size < 2 || t >= MS) return end.first.toFloat() to end.second.toFloat()
        val leg = legMs(path.size - 2)
        var rest = t.coerceAtLeast(0)
        for (k in 0 until path.size - 1) {
            if (rest < leg) {
                val p = if (k == 0) launch(rest.toFloat() / leg) else smooth(rest.toFloat() / leg)
                val a = path[k]; val b = path[k + 1]
                val dx = (b.first - a.first).toFloat(); val dy = (b.second - a.second).toFloat()
                val len = kotlin.math.sqrt(dx * dx + dy * dy)
                val arc = if (len == 0f) 0f else BULGE * kotlin.math.sin(Math.PI * p).toFloat() * (if (k % 2 == 0) 1f else -1f)
                // arc is a fraction of the leg length, applied along the leg's perpendicular
                val x = a.first + dx * p - dy * arc
                val y = a.second + dy * p + dx * arc
                return x.coerceIn(0f, (cols - 1).coerceAtLeast(0).toFloat()) to y.coerceIn(rowMin.coerceAtLeast(0).toFloat(), maxOf(rowMin, rowMax).coerceAtLeast(0).toFloat())
            }
            rest -= leg
            if (k < path.size - 2) {
                if (rest < DWELL) return path[k + 1].let { it.first.toFloat() to it.second.toFloat() }
                rest -= DWELL
            }
        }
        return end.first.toFloat() to end.second.toFloat()
    }

    /** With animations off the old order is kept this long, so three quick taps on the old cell still reach the haunted app. */
    const val STILL_HOLD_MS = 1500

    /** When the others shift after a flee starts. */
    fun flipDelayMs(peeks: Int, still: Boolean) = if (still) STILL_HOLD_MS else flipAt(peeks)

    fun enabled(animatorScale: Float) = animatorScale != 0f
}
