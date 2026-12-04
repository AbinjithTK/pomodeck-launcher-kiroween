package com.ajstudio.pomodecklauncher.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ajstudio.pomodecklauncher.HomeViewModel
import com.ajstudio.pomodecklauncher.domain.Onboarding
import com.ajstudio.pomodecklauncher.domain.SettingsEntry
import com.ajstudio.pomodecklauncher.domain.SettingsMap
import com.ajstudio.pomodecklauncher.domain.SettingsSection
import com.ajstudio.pomodecklauncher.ui.Bg
import com.ajstudio.pomodecklauncher.ui.Green
import com.ajstudio.pomodecklauncher.ui.PomoText
import com.ajstudio.pomodecklauncher.ui.Separator
import com.ajstudio.pomodecklauncher.ui.Surface1
import com.ajstudio.pomodecklauncher.ui.Surface2
import com.ajstudio.pomodecklauncher.ui.TextMain
import com.ajstudio.pomodecklauncher.ui.TextMuted
import com.ajstudio.pomodecklauncher.ui.Tokens

internal val CloudBlue = Color(0xFF3C82E6)
private val Touch = Tokens.MinTouch
internal val RowMin = 72.dp

/** A scrolling page body with roomy side margins. */
@Composable
internal fun Page(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Tokens.Space.S5)) {
        content()
        Spacer(Modifier.height(48.dp))
    }
}

@Composable
internal fun Body(text: String, color: Color = TextMain) = Text(text, style = PomoText.Body, color = color)

@Composable
internal fun Small(text: String, color: Color = TextMuted) = Text(text, style = PomoText.Small, color = color)

@Composable
internal fun SectionTitle(text: String) =
    Text(text, style = PomoText.BodyStrong, color = TextMain, modifier = Modifier.padding(top = Tokens.Space.S5, bottom = Tokens.Space.S2))

/** A soft group of rows. */
@Composable
internal fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth().background(Surface1, RoundedCornerShape(20.dp)).padding(horizontal = Tokens.Space.S4)) { content() }
}

@Composable
internal fun Rule() = Box(Modifier.fillMaxWidth().height(1.dp).background(Separator))

@Composable
internal fun Toggle(on: Boolean, label: String, onChange: (Boolean) -> Unit) =
    Switch(on, onChange, modifier = Modifier.semantics { contentDescription = label }, colors = SwitchDefaults.colors(
        checkedThumbColor = Bg, checkedTrackColor = Green, uncheckedThumbColor = TextMuted,
        uncheckedTrackColor = Surface2, uncheckedBorderColor = Separator,
    ))

@Composable
internal fun Chip(label: String, on: Boolean, onClick: () -> Unit) =
    Box(Modifier.heightIn(min = Touch).clip(RoundedCornerShape(99.dp))
        .then(if (on) Modifier.background(Green, RoundedCornerShape(99.dp)) else Modifier.border(1.dp, Separator, RoundedCornerShape(99.dp)))
        .clickable(role = Role.RadioButton, onClick = onClick).padding(horizontal = Tokens.Space.S4), contentAlignment = Alignment.Center) {
        Text(label, style = PomoText.Small.copy(fontWeight = FontWeight.SemiBold), color = if (on) Bg else TextMain)
    }

@Composable
internal fun PillButton(label: String, primary: Boolean = true, onClick: () -> Unit) =
    Box(Modifier.heightIn(min = Touch).clip(RoundedCornerShape(99.dp))
        .then(if (primary) Modifier.background(Green, RoundedCornerShape(99.dp)) else Modifier.border(1.dp, Separator, RoundedCornerShape(99.dp)))
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
        Text(label, style = PomoText.BodyStrong, color = if (primary) Bg else TextMain)
    }

/** A small chevron drawn as two strokes. One colour, no text arrow. */
@Composable
internal fun Chevron() = Canvas(Modifier.size(width = 10.dp, height = 16.dp)) {
    val w = 2.dp.toPx()
    drawLine(TextMuted, Offset(1.dp.toPx(), 1.dp.toPx()), Offset(size.width - 1.dp.toPx(), size.height / 2), strokeWidth = w, cap = StrokeCap.Round)
    drawLine(TextMuted, Offset(size.width - 1.dp.toPx(), size.height / 2), Offset(1.dp.toPx(), size.height - 1.dp.toPx()), strokeWidth = w, cap = StrokeCap.Round)
}

/**
 * One setting per row: its plain name and one short line from [SettingsMap]. [control] sits on the
 * right (a switch or one short button); [below] holds choices that need room (chips), under the text.
 * [onClick] makes the whole row a button.
 */
@Composable
internal fun SettingRow(
    id: String, status: String? = null, onClick: (() -> Unit)? = null,
    below: (@Composable () -> Unit)? = null, control: @Composable () -> Unit = {},
) {
    val e: SettingsEntry = SettingsMap.byId(id)
    Column(
        Modifier.fillMaxWidth().heightIn(min = RowMin)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(vertical = Tokens.Space.S4),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = Tokens.Space.S4)) {
                Text(e.label, style = PomoText.Body, color = TextMain)
                Text(status ?: e.help, style = PomoText.Small, color = TextMuted, modifier = Modifier.padding(top = Tokens.Space.S1))
            }
            control()
        }
        if (below != null) { Spacer(Modifier.height(Tokens.Space.S3)); below() }
    }
}

/** A row that opens a deeper page. */
@Composable
internal fun NavRow(id: String, status: String? = null, onClick: () -> Unit) =
    SettingRow(id, status, onClick) { Chevron() }

/** The last row of a section page: rarer settings live one tap away. [names] lists them in plain words. */
@Composable
internal fun MoreRow(names: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = RowMin).clickable(role = Role.Button, onClick = onClick).padding(vertical = Tokens.Space.S4),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = Tokens.Space.S4)) {
            Text("More", style = PomoText.Body, color = TextMain)
            Text(names, style = PomoText.Small, color = TextMuted, modifier = Modifier.padding(top = Tokens.Space.S1))
        }
        Chevron()
    }
}

/** One-colour glyph for a section, drawn with strokes in a soft tile. */
@Composable
internal fun SectionGlyph(section: SettingsSection) {
    Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Surface2), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(22.dp)) {
            val w = size.width; val h = size.height
            val sw = 2.dp.toPx()
            val st = Stroke(width = sw, cap = StrokeCap.Round)
            val r = CornerRadius(3.dp.toPx())
            fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
                drawLine(Green, Offset(x1 * w, y1 * h), Offset(x2 * w, y2 * h), sw, StrokeCap.Round)
            when (section) {
                SettingsSection.HOME -> {
                    line(0.1f, 0.5f, 0.5f, 0.12f); line(0.5f, 0.12f, 0.9f, 0.5f)
                    line(0.22f, 0.42f, 0.22f, 0.9f); line(0.78f, 0.42f, 0.78f, 0.9f); line(0.22f, 0.9f, 0.78f, 0.9f)
                }
                SettingsSection.POMO -> {
                    drawCircle(Green, w * 0.42f, center, style = st)
                    drawCircle(Green, sw, Offset(w * 0.36f, h * 0.42f)); drawCircle(Green, sw, Offset(w * 0.64f, h * 0.42f))
                    line(0.36f, 0.66f, 0.64f, 0.66f)
                }
                SettingsSection.FOCUS -> {
                    drawCircle(Green, w * 0.42f, center, style = st); drawCircle(Green, w * 0.2f, center, style = st)
                    drawCircle(Green, sw, center)
                }
                SettingsSection.WIDGETS -> {
                    val s = w * 0.36f
                    listOf(0.08f to 0.08f, 0.56f to 0.08f, 0.08f to 0.56f, 0.56f to 0.56f).forEach { (x, y) ->
                        drawRoundRect(Green, Offset(x * w, y * h), Size(s, s), r, style = st)
                    }
                }
                SettingsSection.PRIVACY -> {
                    drawRoundRect(Green, Offset(w * 0.16f, h * 0.44f), Size(w * 0.68f, h * 0.48f), r, style = st)
                    drawArc(Green, 180f, 180f, false, Offset(w * 0.3f, h * 0.1f), Size(w * 0.4f, h * 0.5f), style = st)
                }
                SettingsSection.ABOUT -> {
                    drawCircle(Green, w * 0.42f, center, style = st)
                    drawCircle(Green, sw, Offset(w * 0.5f, h * 0.3f)); line(0.5f, 0.46f, 0.5f, 0.74f)
                }
            }
        }
    }
}

/** Haunted hour's glyph: a crescent moon, same tile and stroke as [SectionGlyph]. */
@Composable
internal fun MoonGlyph() {
    Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Surface2), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(22.dp)) {
            val w = size.width
            val a = androidx.compose.ui.graphics.Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(w * 0.08f, w * 0.08f), Size(w * 0.84f, w * 0.84f))) }
            val b = androidx.compose.ui.graphics.Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(w * 0.34f, -w * 0.06f), Size(w * 0.8f, w * 0.8f))) }
            drawPath(androidx.compose.ui.graphics.Path.combine(androidx.compose.ui.graphics.PathOperation.Difference, a, b), Green, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
        }
    }
}

/** A back chevron, two strokes, pointing left. */
@Composable
internal fun BackChevron() = Canvas(Modifier.size(width = 10.dp, height = 16.dp)) {
    val w = 2.dp.toPx()
    drawLine(TextMain, Offset(size.width - 1.dp.toPx(), 1.dp.toPx()), Offset(1.dp.toPx(), size.height / 2), strokeWidth = w, cap = StrokeCap.Round)
    drawLine(TextMain, Offset(1.dp.toPx(), size.height / 2), Offset(size.width - 1.dp.toPx(), size.height - 1.dp.toPx()), strokeWidth = w, cap = StrokeCap.Round)
}

/** The name Pomo answers to. Saved when the keyboard's Done is pressed. Stays on this phone. */
@Composable
internal fun PomoNameField(vm: HomeViewModel) {
    var text by remember { mutableStateOf(vm.pomoName()) }
    BasicTextField(
        value = text, onValueChange = { text = it.take(Onboarding.MAX_NAME) }, singleLine = true,
        textStyle = PomoText.Body.copy(color = TextMain),
        cursorBrush = SolidColor(Green),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { vm.setPomoName(text); text = Onboarding.cleanName(text) }),
        modifier = Modifier.fillMaxWidth().height(Touch).clip(RoundedCornerShape(12.dp)).background(Surface2)
            .padding(horizontal = 12.dp).wrapContentHeight(Alignment.CenterVertically).semantics { contentDescription = "Pomo's name" },
    )
}
