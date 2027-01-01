package com.nikakvo.phonedrive.ui.screens

import android.content.ClipData
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nikakvo.phonedrive.ui.Busy
import com.nikakvo.phonedrive.ui.NameCut
import com.nikakvo.phonedrive.ui.theme.Accent
import com.nikakvo.phonedrive.ui.theme.Background
import com.nikakvo.phonedrive.ui.theme.Ok
import com.nikakvo.phonedrive.usb.UsbState
import kotlinx.coroutines.launch

val LocalSnackbar = staticCompositionLocalOf { SnackbarHostState() }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdTopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    onMenu: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    TopAppBar(
        title = { Text(title) },
        navigationIcon = {
            when {
                onBack != null -> IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                onMenu != null -> IconButton(onClick = onMenu) {
                    Icon(Icons.Filled.Menu, contentDescription = "Open menu")
                }
            }
        },
        actions = actions,
        // No coloured bar: the title sits on the dark ground, actions in grey.
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = Background,
            scrolledContainerColor = Background,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
            actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
    )
}

/**
 * Every dialog of the app. Icon, title and content scroll together and the buttons always stay: in landscape or with a
 * large font nothing is out of reach, however long the content is. No scrolling or lazy list inside [text].
 */
@Composable
fun PdDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    scroll: ScrollState = rememberScrollState(),
    text: @Composable () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        dismissButton = dismissButton,
        text = {
            Column(Modifier.verticalScroll(scroll)) {
                if (icon != null) Box(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 16.dp)) { icon() }
                if (title != null) Box(
                    Modifier.align(if (icon != null) Alignment.CenterHorizontally else Alignment.Start).padding(bottom = 16.dp),
                ) {
                    CompositionLocalProvider(
                        LocalContentColor provides AlertDialogDefaults.titleContentColor,
                        LocalTextStyle provides MaterialTheme.typography.headlineSmall,
                    ) { title() }
                }
                text()
            }
        },
    )
}

@Composable
fun BusyDialog(busy: Busy, onCancel: () -> Unit) {
    PdDialog(
        onDismissRequest = {},
        confirmButton = {
            if (busy.cancellable) TextButton(onClick = onCancel) { Text("CANCEL") }
        },
        text = {
            val p = busy.progress
            if (p == null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(28.dp))
                    Spacer(Modifier.width(20.dp))
                    Text(busy.title)
                }
            } else {
                // Real progress only: the bar moves when a step has really finished. No animation, so the bar
                // always shows the same value as the step line (steps can be milliseconds apart).
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(busy.title)
                    LinearProgressIndicator(
                        progress = { p },
                        modifier = Modifier.fillMaxWidth().height(6.dp),
                        color = if (p >= 1f) Ok else Accent,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        strokeCap = StrokeCap.Round,
                        gapSize = 0.dp,
                        drawStopIndicator = {},
                    )
                    Text(
                        (busy.step ?: "Starting...") + "   ${(p * 100).toInt()} %",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
    )
}

/** Size units offered in size fields. */
enum class SizeUnit(val label: String, val bytes: Long) {
    MB("MB", 1024L * 1024), GB("GB", 1024L * 1024 * 1024)
}

/** Number field + MB/GB unit picker. Returns bytes through [onBytes] (null when the text is not a number). */
@Composable
fun SizeField(
    label: String,
    text: String,
    onText: (String) -> Unit,
    unit: SizeUnit,
    onUnit: (SizeUnit) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { v -> onText(v.filter { it.isDigit() || it == '.' || it == ',' }) },
            label = { Text(label) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.weight(1f),
        )
        Row {
            OutlinedButton(onClick = { open = true }) { Text(unit.label) }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                SizeUnit.entries.forEach { u ->
                    DropdownMenuItem(text = { Text(u.label) }, onClick = { onUnit(u); open = false })
                }
            }
        }
    }
}

/** Number typed in a size field, or null when it is not a number. */
fun sizeNumber(text: String): Double? = text.replace(',', '.').toDoubleOrNull()

fun parseSize(text: String, unit: SizeUnit): Long? {
    val v = text.replace(',', '.').toDoubleOrNull() ?: return null
    if (v <= 0) return null
    return (v * unit.bytes).toLong()
}

@Composable
fun SectionHeader(text: String) {
    Text(
        text,
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 6.dp),
    )
}

/** Returns a function that puts plain text on the clipboard (LocalClipboard, the non-deprecated API). */
@Composable
fun rememberCopyText(): (String) -> Unit {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    return remember(clipboard, scope) {
        { text -> scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("PhoneDrive", text))) } }
    }
}

/**
 * A file name in at most [maxLines] lines, between a fixed [prefix] and [suffix] ("Resize ", "?"). When it does not
 * fit, the name is cut in the middle (NameCut) instead of at the end, so names that differ only at the end ("x.img",
 * "x (2).img") still look different.
 */
@Composable
fun FileName(
    name: String,
    modifier: Modifier = Modifier,
    prefix: String = "",
    suffix: String = "",
    fontWeight: FontWeight? = null,
    maxLines: Int = 2,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
) {
    CutText(
        listOf(name.length), { prefix + NameCut.middle(name, it[0]) + suffix },
        modifier = modifier, color = color, maxLines = maxLines, fontWeight = fontWeight, style = style,
    )
}

/**
 * The hosted image(s) in two lines (more only with a large font), between [prefix] and [suffix]: "a.iso", "a.iso (CD-ROM) + b.img (Writable)".
 * Names that do not fit are cut in the middle, so the end of each name, its mode and the second drive stay visible.
 */
@Composable
fun HostedNames(
    usb: UsbState,
    withModes: Boolean,
    modifier: Modifier = Modifier,
    prefix: String = "",
    suffix: String = "",
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
) {
    val names = usb.drives.map { it.file.substringAfterLast('/') to if (withModes) " (${it.mode?.short})" else "" }
    CutText(
        names.map { it.first.length }, { prefix + NameCut.join(names, it) + suffix },
        modifier = modifier, color = color, maxLines = 2, fontWeight = fontWeight, style = style,
    )
}

/**
 * A text with names of these [lengths] in it. [text] makes it with every name cut to its limit. When the whole text
 * does not fit into [maxLines], the limits are measured for the width the text really has, and again when that width changes. More
 * lines only when even the shortest names do not fit.
 */
@Composable
private fun CutText(
    lengths: List<Int>,
    text: (List<Int>) -> String,
    modifier: Modifier,
    color: Color,
    maxLines: Int,
    fontWeight: FontWeight?,
    style: TextStyle,
) {
    val measurer = rememberTextMeasurer()
    val whole = text(lengths)
    var limits by remember(whole) { mutableStateOf(lengths) }
    var lines by remember(whole) { mutableIntStateOf(maxLines) }
    var width by remember(whole) { mutableIntStateOf(-1) }
    Text(
        text(limits),
        modifier = modifier,
        color = color,
        maxLines = lines,
        overflow = TextOverflow.Ellipsis,
        fontWeight = fontWeight,
        style = style,
        onTextLayout = { r ->
            val on = r.layoutInput
            // Once per width, so this always ends.
            if (on.constraints.maxWidth != width) {
                width = on.constraints.maxWidth
                if (r.hasVisualOverflow || limits != lengths || lines != maxLines) {
                    val (l, n) = NameCut.cut(lengths, maxLines) { tryLimits, tryLines ->
                        !measurer.measure(
                            text = text(tryLimits), style = on.style, overflow = on.overflow, softWrap = on.softWrap,
                            maxLines = tryLines, constraints = on.constraints, layoutDirection = on.layoutDirection,
                            density = on.density, fontFamilyResolver = on.fontFamilyResolver,
                        ).hasVisualOverflow
                    }
                    limits = l
                    lines = n
                }
            }
        },
    )
}
