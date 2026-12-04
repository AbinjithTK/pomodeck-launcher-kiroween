package com.ajstudio.pomodecklauncher.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import com.ajstudio.pomodecklauncher.data.SqliteUsageStore
import com.ajstudio.pomodecklauncher.domain.TourHint
import com.ajstudio.pomodecklauncher.domain.TourHints
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The store behind the show-once tips. */
internal fun tourHints(c: android.content.Context): TourHints {
    val s = SqliteUsageStore.get(c.applicationContext)
    return TourHints({ s.meta(it)?.takeIf { v -> v.isNotEmpty() } }, { k, v -> s.setMeta(k, v) })
}

/**
 * A small tip that appears the first time [hint] comes up, then never again. It is marked seen as it shows, so
 * a second visit stays quiet even if it was not dismissed. The x closes it at once.
 */
@Composable
fun TourHintChip(hint: TourHint, text: String, modifier: Modifier = Modifier, autoHideMs: Long = 0L) {
    val ctx = LocalContext.current
    var show by remember(hint) { mutableStateOf(false) }
    LaunchedEffect(hint) { show = withContext(Dispatchers.IO) { tourHints(ctx).takeOnce(hint) } }
    // Counts only the time the app is in front, so a tip set off by opening another app is still there on return.
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(show) {
        if (show && autoHideMs > 0) owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { delay(autoHideMs); show = false }
    }
    AnimatedVisibility(show, modifier, enter = fadeIn(), exit = fadeOut()) {
        Row(
            Modifier.widthIn(max = 340.dp).background(Surface1, RoundedCornerShape(50)).border(1.dp, Green.copy(alpha = 0.5f), RoundedCornerShape(50))
                .padding(start = 16.dp).semantics { contentDescription = "Tip. $text" },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text, style = PomoText.Small, color = TextMain)
            Box(
                Modifier.size(Tokens.MinTouch).clickable(role = Role.Button) { show = false }.semantics { contentDescription = "Dismiss tip" },
                contentAlignment = Alignment.Center,
            ) { Text("\u2715", color = TextMuted, style = PomoText.Small) }
        }
    }
}
