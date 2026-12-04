package com.ajstudio.pomodecklauncher.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.ajstudio.pomodecklauncher.chat.Attach
import com.ajstudio.pomodecklauncher.domain.QuickFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One finger line on the picture, in picture pixels so it lands in the same place on the saved image. */
private class Line(val color: Color, val width: Float, val points: MutableList<Offset> = mutableListOf())

private val Inks = listOf(Color(0xFF05EC8C), Color(0xFFD03535), Color(0xFFFFD54A), Color(0xFFFFFFFF))

/**
 * Draw over a screenshot before it goes in the chat: circle a thing, underline a word.
 * Four inks, Undo, Clear, Cancel, and Add to chat, which flattens the lines into the picture and attaches it.
 */
@Composable
fun MarkupScreen(path: String, onAdd: (QuickFile) -> Unit, onCancel: () -> Unit) {
    BackHandler(onBack = onCancel)
    val ctx = LocalContext.current
    val bmp by produceState<Bitmap?>(null, path) { value = withContext(Dispatchers.IO) { runCatching { BitmapFactory.decodeFile(path) }.getOrNull() } }
    val lines = remember { mutableStateListOf<Line>() }
    var ink by remember { mutableStateOf(Inks[0]) }
    var tick by remember { mutableStateOf(0) } // redraw while a line grows
    var saving by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(Bg)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Cancel", style = PomoText.BodyStrong, color = TextMuted,
                    modifier = Modifier.clip(RoundedCornerShape(99.dp)).clickable(role = Role.Button, onClick = onCancel).padding(horizontal = 12.dp, vertical = 14.dp))
                Spacer(Modifier.weight(1f))
                Text("Draw on it", style = PomoText.BodyStrong, color = TextMain)
                Spacer(Modifier.weight(1f))
                Text("Undo", style = PomoText.BodyStrong, color = if (lines.isEmpty()) TextMuted.copy(alpha = 0.4f) else TextMain,
                    modifier = Modifier.clip(RoundedCornerShape(99.dp)).clickable(enabled = lines.isNotEmpty(), role = Role.Button) { lines.removeAt(lines.lastIndex) }
                        .padding(horizontal = 12.dp, vertical = 14.dp))
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                val b = bmp
                if (b != null) {
                    // Fit the picture in the space, and keep the scale to turn touches into picture pixels.
                    val boxW = constraints.maxWidth.toFloat(); val boxH = constraints.maxHeight.toFloat()
                    val k = minOf(boxW / b.width, boxH / b.height)
                    val dw = b.width * k; val dh = b.height * k
                    val ox = (boxW - dw) / 2; val oy = (boxH - dh) / 2
                    val img = remember(b) { b.asImageBitmap() }
                    Box(Modifier.fillMaxSize()) {
                        Image(img, contentDescription = "Screenshot", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                        Canvas(Modifier.fillMaxSize().pointerInput(ink) {
                            detectDragGestures(
                                onDragStart = { p -> lines += Line(ink, 6f / k).also { it.points += Offset((p.x - ox) / k, (p.y - oy) / k) }; tick++ },
                                onDrag = { ch, _ -> lines.lastOrNull()?.points?.add(Offset((ch.position.x - ox) / k, (ch.position.y - oy) / k)); tick++ },
                            )
                        }.semantics { contentDescription = "Drawing area. Drag a finger to draw." }) {
                            tick.let { }
                            for (l in lines) {
                                if (l.points.size < 2) { l.points.firstOrNull()?.let { drawCircle(l.color, l.width * k / 2, Offset(ox + it.x * k, oy + it.y * k)) }; continue }
                                val path = androidx.compose.ui.graphics.Path().apply {
                                    moveTo(ox + l.points[0].x * k, oy + l.points[0].y * k)
                                    for (i in 1 until l.points.size) lineTo(ox + l.points[i].x * k, oy + l.points[i].y * k)
                                }
                                drawPath(path, l.color, style = Stroke(l.width * k, cap = StrokeCap.Round, join = StrokeJoin.Round))
                            }
                        }
                    }
                }
            }
            // Tools on one row, the one action on its own wide row below: nothing competes with Add to chat.
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Inks.forEach { c ->
                    val on = c == ink
                    Box(Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.RadioButton) { ink = c }
                        .semantics { stateDescription = if (on) "Selected" else "Not selected"; contentDescription = "Ink" },
                        contentAlignment = Alignment.Center) {
                        Box(Modifier.size(if (on) 30.dp else 24.dp).background(c, CircleShape).then(if (on) Modifier.border(2.dp, TextMain, CircleShape) else Modifier))
                    }
                }
                Spacer(Modifier.weight(1f))
                Text("Clear", style = PomoText.Small, color = if (lines.isEmpty()) TextMuted.copy(alpha = 0.4f) else TextMuted,
                    modifier = Modifier.clip(RoundedCornerShape(99.dp)).border(1.dp, Separator, RoundedCornerShape(99.dp))
                        .clickable(enabled = lines.isNotEmpty(), role = Role.Button) { lines.clear() }.padding(horizontal = 14.dp, vertical = 10.dp))
            }
            val press = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
            val down by press.collectIsPressedAsState()
            val sc by androidx.compose.animation.core.animateFloatAsState(if (down) 0.97f else 1f, label = "addPress")
            val ready = bmp != null && !saving
            Box(Modifier.fillMaxWidth().padding(16.dp)) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp)
                        .graphicsLayer { scaleX = sc; scaleY = sc }
                        // A soft green glow under the button, so it reads as the way forward.
                        .shadow(if (ready) 18.dp else 0.dp, RoundedCornerShape(28.dp), ambientColor = Green, spotColor = Green)
                        .clip(RoundedCornerShape(28.dp))
                        .background(if (ready) androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color(0xFF05EC8C), Color(0xFF02C977)))
                            else androidx.compose.ui.graphics.SolidColor(Surface2))
                        .clickable(interactionSource = press, indication = null, enabled = ready, role = Role.Button) {
                            val b = bmp ?: return@clickable
                            saving = true
                            // Flatten the lines into a copy of the picture and attach it.
                            val out = b.copy(Bitmap.Config.ARGB_8888, true)
                            val cv = android.graphics.Canvas(out)
                            for (l in lines) {
                                val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                                    color = l.color.toArgb(); strokeWidth = l.width; style = android.graphics.Paint.Style.STROKE
                                    strokeCap = android.graphics.Paint.Cap.ROUND; strokeJoin = android.graphics.Paint.Join.ROUND
                                }
                                val ap = android.graphics.Path()
                                l.points.forEachIndexed { i, pt -> if (i == 0) ap.moveTo(pt.x, pt.y) else ap.lineTo(pt.x, pt.y) }
                                if (l.points.size == 1) ap.lineTo(l.points[0].x + 0.1f, l.points[0].y)
                                cv.drawPath(ap, p)
                            }
                            onAdd(Attach.saveImage(ctx, out))
                        }
                        .semantics { contentDescription = if (lines.isEmpty()) "Add screenshot to chat" else "Add screenshot with drawing to chat" }
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                ) {
                    val ink2 = if (ready) Color(0xFF04120C) else TextMuted
                    // A small picture-into-chat mark: a rounded frame with an arrow rising out of it.
                    Canvas(Modifier.size(20.dp)) {
                        val w = 2.dp.toPx()
                        drawRoundRect(ink2, topLeft = Offset(0f, size.height * 0.35f), size = androidx.compose.ui.geometry.Size(size.width, size.height * 0.65f),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()), style = Stroke(w))
                        drawLine(ink2, Offset(size.width / 2, size.height * 0.75f), Offset(size.width / 2, 0f), w, StrokeCap.Round)
                        drawLine(ink2, Offset(size.width / 2, 0f), Offset(size.width * 0.28f, size.height * 0.22f), w, StrokeCap.Round)
                        drawLine(ink2, Offset(size.width / 2, 0f), Offset(size.width * 0.72f, size.height * 0.22f), w, StrokeCap.Round)
                    }
                    Spacer(Modifier.size(10.dp))
                    Text(if (saving) "Adding..." else "Add to chat", style = PomoText.BodyStrong, color = ink2)
                    if (lines.isNotEmpty() && !saving) {
                        Spacer(Modifier.size(8.dp))
                        Text("with drawing", style = PomoText.Small, color = ink2.copy(alpha = 0.7f))
                    }
                }
            }
        }
    }
}
