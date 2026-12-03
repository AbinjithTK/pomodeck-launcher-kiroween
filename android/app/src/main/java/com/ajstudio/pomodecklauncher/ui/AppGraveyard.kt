package com.ajstudio.pomodecklauncher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.sin
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ajstudio.pomodecklauncher.data.AppEntry
import com.ajstudio.pomodecklauncher.data.Apps
import com.ajstudio.pomodecklauncher.data.Ghosts
import com.ajstudio.pomodecklauncher.domain.Graveyard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale


/**
 * Apps not opened for 21 days rest here as gravestones. Bring back keeps the app solid on home.
 * Lay to rest opens Android's own uninstall screen, so nothing is removed without a second yes.
 */
@Composable
fun AppGraveyardScreen(apps: List<AppEntry>, onChanged: () -> Unit, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    // Back from the uninstall screen: read the list again, so a removed app is gone from it.
    val life = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(life) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        life.addObserver(o)
        onDispose { life.removeObserver(o) }
    }
    val access = remember(tick) { Ghosts.hasAccess(ctx) }
    val graves by produceState<List<Graveyard.Grave>?>(null, tick, apps) {
        value = withContext(Dispatchers.Default) { Ghosts.graves(ctx, apps) }
    }
    val byPkg = remember(apps) { apps.associateBy { it.component.packageName } }
    val fmt = remember { SimpleDateFormat("d MMMM yyyy", Locale.getDefault()) }

    val still = reducedMotion()
    Box(Modifier.fillMaxSize().background(Bg)) {
        GraveyardScenery(animate = !still)
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClose).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                    Text("Close", style = PomoText.Small, color = TextMuted)
                }
            }
            Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp)) {
                Text("App graveyard", style = PomoText.Title, color = TextMain)
                Spacer(Modifier.size(6.dp))
                val list = graves
                val line = if (access && !list.isNullOrEmpty()) Graveyard.summary(list) else "Apps you have not opened for ${Graveyard.UNUSED_DAYS} days rest here."
                Text(line, style = PomoText.Body, color = TextMuted)
            }
            Spacer(Modifier.size(36.dp))
            val list = graves
            when {
                !access -> Notice(Graveyard.NO_ACCESS, "Turn on Usage access") { ctx.startActivity(Ghosts.accessIntent(ctx)) }
                list == null -> Unit
                list.isEmpty() -> Notice(Graveyard.EMPTY, null) {}
                else -> LazyVerticalGrid(
                    GridCells.Fixed(2), Modifier.fillMaxSize().padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(36.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 48.dp),
                ) {
                    items(list, key = { it.pkg }) { g ->
                        val app = byPkg[g.pkg]
                        Stone(
                            g, app, Graveyard.lastOpenedText(g.lastUsed) { fmt.format(Date(it)) },
                            onBack = { Ghosts.keep(ctx, g.pkg); tick++; onChanged() },
                            onRest = { ctx.startActivity(Ghosts.uninstallIntent(g.pkg)) },
                        )
                    }
                }
            }
        }
    }
}

/**
 * The page's setting, kept far back: a low hill under the title with a few small stones and a bare tree on it,
 * the ground darkening toward the bottom, and fog drifting along the foot of the screen. Nothing sits behind text.
 */
@Composable
private fun GraveyardScenery(animate: Boolean) {
    val time = rememberSceneTime(animate, still = 5f, frameMs = 50L)
    androidx.compose.foundation.Canvas(Modifier.fillMaxSize().graphicsLayer()) {
        val w = size.width; val h = size.height; val d = density
        val t = time.value
        // A faint green haze high on the right, as if the tower's lamp were somewhere off the page.
        drawCircle(Brush.radialGradient(listOf(Green.copy(alpha = 0.06f), Color.Transparent), Offset(w * 0.92f, h * 0.05f), w * 0.55f), w * 0.55f, Offset(w * 0.92f, h * 0.05f))
        // The far hill, just under the title block.
        val hillY = h * 0.215f
        val hill = Path().apply {
            moveTo(0f, hillY + 10 * d)
            cubicTo(w * 0.25f, hillY - 8 * d, w * 0.55f, hillY + 14 * d, w * 0.78f, hillY - 2 * d)
            cubicTo(w * 0.88f, hillY - 8 * d, w * 0.96f, hillY, w, hillY + 2 * d)
            lineTo(w, hillY + 40 * d); lineTo(0f, hillY + 40 * d); close()
        }
        drawPath(hill, Brush.verticalGradient(listOf(Color(0xFF0C0F13), Bg), hillY - 8 * d, hillY + 40 * d))
        val far = Color(0xFF151A21)
        for ((fx, sz) in listOf(0.52f to 1f, 0.60f to 0.8f, 0.67f to 0.9f, 0.86f to 0.75f)) {
            val x = w * fx; val y = hillY + (if (fx < 0.7f) 6f else -2f) * d
            val sw = 6 * d * sz; val sh = 9 * d * sz
            drawRoundRect(far, Offset(x - sw / 2, y - sh), Size(sw, sh), CornerRadius(sw / 2, sw / 2))
        }
        // A bare tree at the left end of the hill.
        val tx = w * 0.14f; val ty = hillY + 4 * d
        drawLine(far, Offset(tx, ty), Offset(tx + 2 * d, ty - 30 * d), strokeWidth = 2.4f * d, cap = StrokeCap.Round)
        drawLine(far, Offset(tx + 1.5f * d, ty - 18 * d), Offset(tx - 9 * d, ty - 28 * d), strokeWidth = 1.5f * d, cap = StrokeCap.Round)
        drawLine(far, Offset(tx + 1.8f * d, ty - 23 * d), Offset(tx + 11 * d, ty - 33 * d), strokeWidth = 1.3f * d, cap = StrokeCap.Round)
        drawLine(far, Offset(tx - 5 * d, ty - 24 * d), Offset(tx - 8 * d, ty - 34 * d), strokeWidth = 1.0f * d, cap = StrokeCap.Round)
        // Fog over the hill and along the bottom of the screen.
        fog(w * 0.45f + (if (animate) sin(t * 0.06f) * 16 * d else 0f), hillY + 6 * d, w * 0.60f, 10 * d, 0.05f)
        fog(w * 0.30f + (if (animate) sin(t * 0.05f + 1f) * 20 * d else 0f), h * 0.96f, w * 0.70f, 34 * d, 0.06f)
        fog(w * 0.80f + (if (animate) sin(t * 0.04f + 3f) * 24 * d else 0f), h * 0.90f, w * 0.55f, 26 * d, 0.045f)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.fog(cx: Float, cy: Float, halfW: Float, halfH: Float, a: Float) {
    translate(cx, cy) {
        scale(halfW / halfH, 1f, Offset.Zero) {
            drawCircle(Brush.radialGradient(listOf(Color(0xFFC3CCD6).copy(alpha = a), Color.Transparent), Offset.Zero, halfH), halfH, Offset.Zero)
        }
    }
}

@Composable
private fun Notice(text: String, action: String?, onAction: () -> Unit) {
    Column(Modifier.padding(horizontal = 24.dp)) {
        Text(text, style = PomoText.Body, color = TextMain)
        if (action != null) {
            Spacer(Modifier.size(16.dp))
            Box(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(99.dp)).background(Green).clickable(role = Role.Button, onClick = onAction).padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
                Text(action, style = PomoText.BodyStrong, color = Color(0xFF04120C))
            }
        }
    }
}

@Composable
private fun Stone(g: Graveyard.Grave, app: AppEntry?, lastOpened: String, onBack: () -> Unit, onRest: () -> Unit) {
    val ctx = LocalContext.current
    // One-colour glyph, like every icon on home, so the stone is the only thing with a texture.
    val icon by produceState<ImageBitmap?>(null, g.pkg) {
        value = if (app == null) null else withContext(Dispatchers.Default) { Apps.icon(ctx, app, TextMain.toArgb(), original = false) }
    }
    // A headstone with a rounded top on a small mound of earth. The words stay upright and full contrast.
    val tilt = remember(g.pkg) { ((g.pkg.hashCode() % 5) - 2) * 0.35f }
    val size = Graveyard.sizeText(g.bytes)
    Column(
        Modifier.fillMaxWidth().drawBehind { headstone(tilt) },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 34.dp, bottom = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(30.dp).alpha(0.85f)) }
            }
            Spacer(Modifier.size(10.dp))
            Text(g.label, style = PomoText.BodyStrong, color = TextMain, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            Spacer(Modifier.size(4.dp))
            Text(lastOpened, style = PomoText.Small, color = TextMuted, textAlign = TextAlign.Center, maxLines = 2)
            if (size != null) Text("Takes $size", style = PomoText.Small, color = TextMuted, textAlign = TextAlign.Center, maxLines = 1)
            Spacer(Modifier.size(14.dp))
            StoneButton("Bring back", true, onBack)
            Spacer(Modifier.size(2.dp))
            StoneButton("Lay to rest", false, onRest)
        }
    }
}

/** Drawn behind a stone's words: its shadow, a mound of earth at the foot, the slab itself and a cross cut near the top. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.headstone(tilt: Float) {
    val w = size.width; val h = size.height; val d = density
    // The mound and its shadow, a little wider than the stone.
    drawOval(Color(0x99000000), Offset(-6 * d, h - 12 * d), Size(w + 12 * d, 22 * d))
    drawOval(Brush.verticalGradient(listOf(Color(0xFF0F1318), Color(0xFF07090B)), h - 14 * d, h + 8 * d), Offset(-2 * d, h - 14 * d), Size(w + 4 * d, 20 * d))
    rotate(tilt, Offset(w / 2, h)) {
        val r = w / 2
        val bottom = h - 6 * d
        val slab = Path().apply {
            moveTo(0f, bottom); lineTo(0f, r); arcTo(androidx.compose.ui.geometry.Rect(0f, 0f, w, 2 * r), 180f, 180f, false); lineTo(w, bottom); close()
        }
        drawPath(slab, Brush.verticalGradient(listOf(Color(0xFF1C2129), Color(0xFF12161C), Color(0xFF0E1116)), 0f, bottom))
        drawPath(slab, Color(0xFF262C35), style = Stroke(1.dp.toPx()))
        // An inner line, the way a carved stone has a border cut into its face.
        val inset = 6 * d
        val inner = Path().apply {
            moveTo(inset, bottom - inset); lineTo(inset, r)
            arcTo(androidx.compose.ui.geometry.Rect(inset, inset, w - inset, 2 * r - inset), 180f, 180f, false)
            lineTo(w - inset, bottom - inset)
        }
        drawPath(inner, Color(0xFF1A1F27), style = Stroke(0.8f * d))
        val cx = w / 2; val cy = 16 * d
        drawLine(Color(0xFF0A0C10), Offset(cx, cy - 6 * d), Offset(cx, cy + 7 * d), strokeWidth = 2 * d)
        drawLine(Color(0xFF0A0C10), Offset(cx - 4.5f * d, cy - 1.5f * d), Offset(cx + 4.5f * d, cy - 1.5f * d), strokeWidth = 2 * d)
        // A few blades of grass at the foot.
        val grass = Color(0xFF0D1410)
        for (gx in floatArrayOf(0.08f, 0.14f, 0.83f, 0.9f)) {
            val x = w * gx
            drawLine(grass, Offset(x, bottom + 2 * d), Offset(x + (if (gx < 0.5f) -2f else 2f) * d, bottom - 6 * d), strokeWidth = 1.2f * d, cap = StrokeCap.Round)
        }
    }
}

/** Quiet buttons, so the page is not a wall of green. Bring back is the one in colour. */
@Composable
private fun StoneButton(label: String, primary: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(99.dp)
    Box(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(shape)
            .then(if (primary) Modifier.background(Green.copy(alpha = 0.14f)).border(1.dp, Green.copy(alpha = 0.55f), shape) else Modifier)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = PomoText.Small.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = if (primary) Green else TextMuted) }
}

/** A small tombstone and "Graveyard" at the left of the page dots. Opens the app graveyard. */
@Composable
internal fun GraveButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(99.dp)).clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.foundation.Canvas(Modifier.size(13.dp, 17.dp)) {
            val w = size.width; val h = size.height
            val p = androidx.compose.ui.graphics.Path().apply {
                moveTo(0f, h); lineTo(0f, w / 2); arcTo(androidx.compose.ui.geometry.Rect(0f, 0f, w, w), 180f, 180f, false); lineTo(w, h); close()
            }
            drawPath(p, TextMuted)
            drawLine(Color(0xFF040507), androidx.compose.ui.geometry.Offset(w / 2, h * 0.28f), androidx.compose.ui.geometry.Offset(w / 2, h * 0.68f), strokeWidth = 1.6.dp.toPx())
            drawLine(Color(0xFF040507), androidx.compose.ui.geometry.Offset(w * 0.28f, h * 0.42f), androidx.compose.ui.geometry.Offset(w * 0.72f, h * 0.42f), strokeWidth = 1.6.dp.toPx())
        }
        Spacer(Modifier.width(6.dp))
        Text("Graveyard", style = PomoText.Small, color = TextMuted)
    }
}