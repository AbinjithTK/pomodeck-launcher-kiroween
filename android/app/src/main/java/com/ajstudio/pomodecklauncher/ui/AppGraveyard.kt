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
    var picked by remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
    BackHandler(enabled = picked != null) { picked = null }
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
                    GridCells.Fixed(4), Modifier.fillMaxSize().padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(28.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 48.dp),
                ) {
                    items(list, key = { it.pkg }) { g -> Stone(g, byPkg[g.pkg]) { picked = g.pkg } }
                }
            }
        }
        val g = graves?.firstOrNull { it.pkg == picked }
        if (g != null) GraveCard(
            g, Graveyard.lastOpenedText(g.lastUsed) { fmt.format(Date(it)) },
            onBack = { Ghosts.keep(ctx, g.pkg); picked = null; tick++; onChanged() },
            onRest = { picked = null; ctx.startActivity(Ghosts.uninstallIntent(g.pkg)) },
            onDismiss = { picked = null },
        )
    }
}

/** The details of one grave and its two choices, in a dark card at the bottom. Tapping outside closes it. */
@Composable
private fun GraveCard(g: Graveyard.Grave, lastOpened: String, onBack: () -> Unit, onRest: () -> Unit, onDismiss: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color(0x99000000)).clickable(interactionSource = null, indication = null, onClick = onDismiss)) {
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(Surface1)
                .clickable(interactionSource = null, indication = null) {}
                .navigationBarsPadding().padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 16.dp),
        ) {
            Text(g.label, style = PomoText.Title, color = TextMain, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.size(6.dp))
            Text(lastOpened, style = PomoText.Body, color = TextMuted)
            Graveyard.sizeText(g.bytes)?.let { Text("Takes $it", style = PomoText.Body, color = TextMuted) }
            Spacer(Modifier.size(20.dp))
            StoneButton("Bring back", true, onBack)
            Spacer(Modifier.size(4.dp))
            StoneButton("Lay to rest", false, onRest)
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
        // Only a thin fog along the bottom of the screen.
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

/**
 * One resting app, the same size and spacing as a tile on home. The plate has a rounded top like a headstone,
 * the app's glyph is cut into it (a dark glyph with a thin light edge below it), and the haunt ghost rests at its corner.
 * The name sits under it like every home label. Tap to see when it was last opened, its size, and the two choices.
 */
@Composable
private fun Stone(g: Graveyard.Grave, app: AppEntry?, onTap: () -> Unit) {
    val ctx = LocalContext.current
    val carved by produceState<Pair<ImageBitmap, ImageBitmap>?>(null, g.pkg) {
        value = if (app == null) null else withContext(Dispatchers.Default) {
            val dark = Apps.icon(ctx, app, Color(0xFF05070A).toArgb(), original = false)
            val edge = Apps.icon(ctx, app, Color(0xFF2E3540).toArgb(), original = false)
            if (dark != null && edge != null) dark to edge else null
        }
    }
    val stone = RoundedCornerShape(topStart = PlateSize / 2, topEnd = PlateSize / 2, bottomStart = PlateRadius * 0.6f, bottomEnd = PlateRadius * 0.6f)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClickLabel = "Show choices", onClick = onTap).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(PlateSize + 10.dp, PlateSize + 6.dp)) {
            Box(
                Modifier.align(Alignment.BottomCenter).size(PlateSize, PlateSize + 4.dp).clip(stone)
                    .background(Brush.verticalGradient(listOf(Color(0xFF1B2029), Surface2)))
                    .border(1.dp, Color(0xFF232933), stone),
                contentAlignment = Alignment.Center,
            ) {
                carved?.let { (dark, edge) ->
                    Box(Modifier.padding(top = 6.dp)) {
                        Image(edge, contentDescription = null, modifier = Modifier.padding(top = 1.dp).size(28.dp))
                        Image(dark, contentDescription = null, modifier = Modifier.padding(bottom = 1.dp).size(28.dp))
                    }
                }
            }
            GhostSprite(Modifier.align(Alignment.TopEnd).size(20.dp).alpha(0.9f))
        }
        Spacer(Modifier.size(6.dp))
        Text(g.label, style = PomoText.Small, color = TextMain, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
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