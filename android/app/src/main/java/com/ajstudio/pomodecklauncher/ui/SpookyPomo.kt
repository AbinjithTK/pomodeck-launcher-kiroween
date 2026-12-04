package com.ajstudio.pomodecklauncher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import com.ajstudio.pomodecklauncher.domain.FaceSignal
import com.ajstudio.pomodecklauncher.domain.Mood
import com.ajstudio.pomodecklauncher.domain.SpookyMotion
import com.ajstudio.pomodecklauncher.domain.SpookyPose
import com.ajstudio.pomodecklauncher.domain.Visemes

private val Lantern = Color(0xFF05EC8C)
private const val PI = kotlin.math.PI

/** How far a press-and-hold on Pomo has charged, 0..1. The lantern inside brightens with it. */
object HoldCharge { val value = kotlinx.coroutines.flow.MutableStateFlow(0f) }

/**
 * The hold cue for the spooky Pomo: a green glow powers up behind it while the finger is down.
 * The aura swells and brightens, and motes of light spiral in toward Pomo, faster as it charges.
 * At the threshold the gathered light bursts outward once and the menu opens. Letting go early fades it back.
 * [charge] is the hold progress 0..1, [pop] the burst 0..1 (1 when no burst is playing). Reduced motion keeps only the glow.
 */
@Composable
fun HoldGlow(charge: Float, pop: Float, still: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier.clearAndSetSemantics {}) {
        val c = center
        val r = size.minDimension / 2f
        val face = r * 0.66f // the face fills about two thirds of this box
        val e = charge * charge * (3f - 2f * charge) // ease in and out
        if (e > 0.005f) {
            val ar = face * (1.05f + 0.45f * e)
            drawCircle(Brush.radialGradient(listOf(Lantern.copy(alpha = 0.55f * e), Lantern.copy(alpha = 0.18f * e), Color.Transparent), c, ar), ar, c)
            drawCircle(Brush.radialGradient(listOf(Color(0xFFCFFFE8).copy(alpha = 0.28f * e * e), Color.Transparent), c, face * 0.9f), face * 0.9f, c)
            if (!still) for (i in 0 until 12) {
                // Each mote joins a little after the one before it, then spirals inward as the charge builds.
                val k = ((charge - i * 0.035f) / (1f - i * 0.035f)).coerceIn(0f, 1f)
                if (k <= 0f) continue
                val ang = (i * 30f + charge * 420f + i * 11f) * (PI.toFloat() / 180f)
                val rad = face * (1.55f - 0.6f * k) + (i % 3) * 3f * density
                val p = c + Offset(kotlin.math.cos(ang) * rad, kotlin.math.sin(ang) * rad)
                val a = (k * (1f - 0.4f * k)).coerceIn(0f, 1f)
                drawCircle(Lantern.copy(alpha = 0.35f * a), (4f + (i % 2) * 1.5f) * density, p)
                drawCircle(Color(0xFFE6FFF3).copy(alpha = 0.9f * a), (1.4f + (i % 2) * 0.6f) * density, p)
            }
        }
        if (pop < 1f) {
            // The burst: the gathered light blooms out and the motes fly away and fade.
            val t = pop
            val br = face * (1.0f + 0.9f * t)
            drawCircle(Brush.radialGradient(listOf(Lantern.copy(alpha = 0.5f * (1f - t)), Color.Transparent), c, br), br, c)
            if (!still) for (i in 0 until 12) {
                val ang = (i * 30f + 420f + i * 11f) * (PI.toFloat() / 180f)
                val rad = face * (0.95f + 1.0f * t)
                val p = c + Offset(kotlin.math.cos(ang) * rad, kotlin.math.sin(ang) * rad)
                drawCircle(Color(0xFFE6FFF3).copy(alpha = 0.9f * (1f - t)), (1.8f * (1f - t) + 0.6f) * density, p)
            }
        }
    }
}

/** One part of the traced art, parsed once. */
private class ArtPart(val path: Path, val color: Color, val bounds: Rect)

private fun parse(list: List<ArtShape>): List<ArtPart> = list.map {
    val p = PathParser().parsePathString(it.d).toPath()
    ArtPart(p, Color(it.color).copy(alpha = it.alpha), p.getBounds())
}

/** The art split into the pieces that move on their own. Built once for the whole app. */
private object Parts {
    val shoulder = parse(SpookyPomoArt.shoulder)
    val body = parse(SpookyPomoArt.body)
    val cracks = parse(SpookyPomoArt.cracks)
    val leaves = parse(SpookyPomoArt.leaves)
    val fog = parse(SpookyPomoArt.fog)
    private val lids = parse(SpookyPomoArt.lids)
    private val halo = parse(SpookyPomoArt.halo)
    private val glow = parse(SpookyPomoArt.glow)
    // The mouth sits lower on the face than the eyes.
    private fun isMouth(s: ArtPart) = s.bounds.center.y > MOUTH_Y
    private fun isLeftEye(s: ArtPart) = !isMouth(s) && s.bounds.center.x < 505f
    val mouth = Triple(halo.filter(::isMouth), glow.filter(::isMouth), lids.filter(::isMouth))
    val leftEye = Triple(halo.filter(::isLeftEye), glow.filter(::isLeftEye), lids.filter(::isLeftEye))
    val rightEye = Triple(halo.filter { !isMouth(it) && !isLeftEye(it) }, glow.filter { !isMouth(it) && !isLeftEye(it) }, lids.filter { !isMouth(it) && !isLeftEye(it) })

    const val MOUTH_Y = 575f
    // Pivots on the 1024 canvas.
    val base = Offset(512f, 820f)       // where it sits; breathing and tilt happen around here
    val stem = Offset(470f, 290f)       // the leaves sway around the stem
    val mouthTop = Offset(530f, 575f)   // the mouth opens downward from its top edge
    val leftEyeAt = Offset(425f, 540f)
    val rightEyeAt = Offset(578f, 488f)
    // The part of the canvas the tomato and its fog fill; the face is fitted to this square.
    val view = Rect(160f, 150f, 870f, 860f)
}

/**
 * The spooky Pomo: the Kiroween tomato, carved, with a green lantern light inside. It breathes, its leaves sway,
 * the light inside flickers and now and then sputters, the eyes squeeze in a slow blink, the lit mouth opens with
 * each sound while it speaks, it hops when happy, tilts and leaks light through its cracks while it thinks,
 * and fog drifts at its feet. With [live] off it holds one still frame. Drawing only: the caller labels it.
 */
@Composable
fun SpookyPomoFace(mood: Mood?, size: Dp, modifier: Modifier = Modifier, asking: Boolean = false, live: Boolean = true) {
    val mouth by FaceSignal.mouth.collectAsState()
    val talking by FaceSignal.talking.collectAsState()
    val listening by FaceSignal.listening.collectAsState()
    val time = rememberSceneTime(live, still = 2f, frameMs = 16L)
    val parts = remember { Parts }
    val charge by HoldCharge.value.collectAsState()
    Canvas(modifier.requiredSize(size).graphicsLayer().clearAndSetSemantics {}) {
        val t = time.value
        val base = if (live) SpookyMotion.pose(t, mood, asking, listening && !talking, talking, mouth)
            else SpookyPose(glow = 0.8f)
        // Holding Pomo powers the lantern up along with the glow behind it.
        val pose = base.copy(glow = (base.glow + (1f - base.glow) * charge).coerceIn(0f, 1f))
        drawSpooky(parts, pose)
    }
}

private fun DrawScope.drawSpooky(p: Parts, pose: SpookyPose) {
    val v = Parts.view
    val k = size.minDimension / v.width
    translate((size.width - v.width * k) / 2f, (size.height - v.height * k) / 2f) {
        scale(k, k, Offset.Zero) {
            translate(-v.left, -v.top) { scene(p, pose) }
        }
    }
}

private fun DrawScope.fill(list: List<ArtPart>, alpha: Float = 1f) {
    for (s in list) drawPath(s.path, s.color.copy(alpha = 1f), alpha = (s.color.alpha * alpha).coerceIn(0f, 1f))
}

private fun DrawScope.scene(p: Parts, pose: SpookyPose) {
    val glow = pose.glow
    // The lantern lights the dark around it.
    val halo = Offset(512f, 560f)
    drawCircle(Brush.radialGradient(listOf(Lantern.copy(alpha = 0.16f * glow), Color.Transparent), halo, 470f), 470f, halo)

    // Fog behind it drifts the other way from the fog in front, so it reads as depth.
    translate(-pose.fog * 1024f * 0.6f, 0f) { fill(p.fog, 0.35f) }

    translate(0f, -pose.hop * 700f) {
        rotate(pose.tilt, Parts.base) {
            scale(1f - pose.breathe / 2f, 1f + pose.breathe, Parts.base) {
                clipRect(600f, 180f, 860f, 420f) { fill(p.shoulder) }
                fill(p.body)
                fill(p.cracks)
                // Thinking: light seeps out along the cracks.
                if (pose.cracks > 0.01f) for (s in p.cracks) {
                    drawPath(s.path, Lantern.copy(alpha = 0.35f * pose.cracks), style = Stroke(14f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawPath(s.path, Lantern.copy(alpha = 0.85f * pose.cracks))
                }
                rotate(pose.sway, Parts.stem) { fill(p.leaves) }

                // The light inside shows through the carved eyes and mouth.
                eye(p.leftEye, Parts.leftEyeAt, pose)
                eye(p.rightEye, Parts.rightEyeAt, pose)
                val open = pose.mouth
                scale(1f + 0.08f * open, 1f + 0.55f * open, Parts.mouthTop) {
                    val g = (glow + 0.25f * open).coerceAtMost(1f)
                    fill(p.mouth.first, g)
                    fill(p.mouth.second, g)
                    fill(p.mouth.third)
                }
                val mc = Offset(530f, 605f + 18f * open)
                drawCircle(Brush.radialGradient(listOf(Lantern.copy(alpha = (0.22f + 0.25f * open) * glow), Color.Transparent), mc, 120f), 120f, mc)
            }
        }
    }
    // Fog in front, drifting slowly across its feet.
    translate(pose.fog * 1024f, 0f) { fill(p.fog, 0.92f) }
}

private fun DrawScope.eye(e: Triple<List<ArtPart>, List<ArtPart>, List<ArtPart>>, at: Offset, pose: SpookyPose) {
    val squeeze = pose.blink
    val g = pose.glow * (1f - 0.75f * squeeze)
    scale(1f + 0.04f * squeeze, 1f - 0.45f * squeeze, at) {
        fill(e.first, g)
        fill(e.second, g)
        fill(e.third)
    }
    drawCircle(Brush.radialGradient(listOf(Lantern.copy(alpha = 0.30f * g), Color.Transparent), at, 95f), 95f, at)
}
