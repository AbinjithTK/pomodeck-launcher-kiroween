package com.ajstudio.pomodecklauncher.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ajstudio.pomodecklauncher.home.SectionHeaderH

/**
 * The small muted name above one row of apps. In edit mode a tap renames it ([onClick]) and a long press opens
 * the section menu ([menu]: Rename, Delete, Move up, Move down). [hot] lights it while an app is dragged over the section.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun SectionHeader(
    name: String, modifier: Modifier = Modifier, hot: Boolean = false, onClick: (() -> Unit)? = null, menu: SectionMenu? = null,
) {
    var open by remember { mutableStateOf(false) }
    Box(
        modifier.fillMaxWidth().height(SectionHeaderH)
            .then(if (onClick != null) Modifier.combinedClickable(onClick = onClick, onLongClick = { if (menu != null) open = true }) else Modifier)
            .semantics { contentDescription = if (onClick != null) "$name, section name, tap to rename, long press for more" else "$name, section" },
        contentAlignment = Alignment.BottomStart,
    ) {
        Text(name.uppercase(), fontSize = Tokens.Type.CAPTION.sp.sp, fontFamily = Mono, fontWeight = FontWeight.Medium, color = if (hot) Green else TextMuted,
            letterSpacing = (Tokens.Type.CAPTION.sp / 8f).sp, maxLines = 1, modifier = Modifier.padding(start = 6.dp, bottom = 6.dp))
        if (menu != null) DropdownMenu(open, { open = false }, containerColor = Surface1) {
            @Composable fun item(label: String, enabled: Boolean = true, run: () -> Unit) =
                DropdownMenuItem({ Text(label, color = if (enabled) TextMain else TextMuted) }, { open = false; run() }, enabled = enabled, modifier = Modifier.height(48.dp))
            item("Rename", run = menu.rename)
            item("Move up", menu.canUp, menu.up)
            item("Move down", menu.canDown, menu.down)
            item("Delete", run = menu.delete)
        }
    }
}

class SectionMenu(val rename: () -> Unit, val delete: () -> Unit, val up: () -> Unit, val down: () -> Unit, val canUp: Boolean, val canDown: Boolean)

/** The edit mode control under the last section. */
@Composable
internal fun NewSectionButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.height(48.dp).clickable(onClick = onClick).padding(horizontal = 6.dp).semantics { contentDescription = "New section" }, contentAlignment = Alignment.CenterStart) {
        Text("+ New section", fontSize = Tokens.Type.BODY.sp.sp, fontWeight = FontWeight.Medium, color = Green)
    }
}

/** Rename a section: one short name, kept as typed when it is not empty. */
@Composable
internal fun RenameSectionDialog(current: String, onSave: (String) -> Unit, onCancel: () -> Unit, heading: String = "Section name") {
    var text by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = Surface1,
        title = { Text(heading, color = TextMain, fontSize = Tokens.Type.BODY.sp.sp) },
        text = {
            BasicTextField(
                text, { text = it.take(com.ajstudio.pomodecklauncher.domain.Sections.MAX_NAME) }, singleLine = true,
                textStyle = TextStyle(color = TextMain, fontSize = Tokens.Type.BODY.sp.sp), cursorBrush = SolidColor(Green),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton({ onSave(text) }) { Text("Save", color = Green) } },
        dismissButton = { TextButton(onCancel) { Text("Cancel", color = TextMuted) } },
    )
}
