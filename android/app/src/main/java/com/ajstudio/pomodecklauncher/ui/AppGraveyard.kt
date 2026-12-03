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

private val StoneTop = Color(0xFF30344A)
private val StoneBottom = Color(0xFF1B1E2D)
private val StoneEdge = Color(0xFF454A63)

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

    Box(Modifier.fillMaxSize().background(Bg)) {
        GraveyardWorld(Graveyard.WorldMode.STILL)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xCC040507), Color(0x99040507)))))
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClose).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                    Text("Close", style = PomoText.Small, color = TextMuted)
                }
            }
            Column(Modifier.padding(horizontal = 20.dp)) {
                Text("App graveyard", style = PomoText.Title, color = TextMain)
                Spacer(Modifier.size(4.dp))
                Text("Apps you have not opened for ${Graveyard.UNUSED_DAYS} days rest here.", style = PomoText.Body, color = TextMuted)
            }
            Spacer(Modifier.size(16.dp))
            val list = graves
            when {
                !access -> Notice(Graveyard.NO_ACCESS, "Turn on Usage access") { ctx.startActivity(Ghosts.accessIntent(ctx)) }
                list == null -> Unit
                list.isEmpty() -> Notice(Graveyard.EMPTY, null) {}
                else -> LazyVerticalGrid(
                    GridCells.Fixed(2), Modifier.fillMaxSize().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp),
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

@Composable
private fun Notice(text: String, action: String?, onAction: () -> Unit) {
    Column(Modifier.padding(horizontal = 20.dp)) {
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
    val icon by produceState<ImageBitmap?>(null, g.pkg) {
        value = if (app == null) null else withContext(Dispatchers.Default) { Apps.icon(ctx, app, TextMain.toArgb(), original = true) }
    }
    val shape = RoundedCornerShape(CornerSize(50), CornerSize(50), CornerSize(10.dp), CornerSize(10.dp))
    Box(
        Modifier.fillMaxWidth().clip(shape).background(Brush.verticalGradient(listOf(StoneTop, StoneBottom))).border(1.dp, StoneEdge, shape),
    ) {
        // Carved into the stone: a small cross at the top and a few worn cracks, drawn faint so the name stays first.
        androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
            val w = size.width; val u = 1.dp.toPx()
            val c = Color(0xFF151827)
            drawRect(c, androidx.compose.ui.geometry.Offset(w / 2 - 1.5f * u, 12 * u), androidx.compose.ui.geometry.Size(3 * u, 16 * u))
            drawRect(c, androidx.compose.ui.geometry.Offset(w / 2 - 6 * u, 17 * u), androidx.compose.ui.geometry.Size(12 * u, 3 * u))
            val crack = androidx.compose.ui.graphics.Path().apply { moveTo(w * 0.86f, 30 * u); lineTo(w * 0.80f, 44 * u); lineTo(w * 0.84f, 52 * u); lineTo(w * 0.78f, 66 * u) }
            drawPath(crack, c.copy(alpha = 0.8f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.2f * u))
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0xFF2F5A43).copy(alpha = 0.35f)), size.height - 22 * u, size.height),
                androidx.compose.ui.geometry.Offset(0f, size.height - 22 * u), androidx.compose.ui.geometry.Size(w, 22 * u))
        }
        Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 36.dp, bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(44.dp).alpha(0.8f), contentAlignment = Alignment.Center) {
                icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(38.dp)) }
            }
            Spacer(Modifier.size(8.dp))
            Text(g.label, style = PomoText.BodyStrong, color = TextMain, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            Spacer(Modifier.size(2.dp))
            Text(lastOpened, style = PomoText.Small, color = TextMuted, textAlign = TextAlign.Center, maxLines = 2)
            Spacer(Modifier.size(12.dp))
            StoneButton("Bring back", true, onBack)
            StoneButton("Lay to rest", false, onRest)
        }
    }
}

/** Quiet buttons, so the page reads as a row of stones and not a wall of green. Bring back is the one in colour. */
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