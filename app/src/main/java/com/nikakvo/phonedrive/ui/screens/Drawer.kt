package com.nikakvo.phonedrive.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.AddBox
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SnippetFolder
import androidx.compose.material.icons.outlined.Usb
import androidx.compose.material3.DrawerDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nikakvo.phonedrive.BuildConfig
import com.nikakvo.phonedrive.R
import com.nikakvo.phonedrive.ui.theme.Accent
import com.nikakvo.phonedrive.ui.theme.AccentSoft
import com.nikakvo.phonedrive.ui.theme.CdPurple
import com.nikakvo.phonedrive.ui.theme.DataTeal
import com.nikakvo.phonedrive.ui.theme.LinuxYellow
import com.nikakvo.phonedrive.ui.theme.Ok
import com.nikakvo.phonedrive.ui.theme.OnAccentSoft
import com.nikakvo.phonedrive.ui.theme.Warn
import com.nikakvo.phonedrive.ui.theme.WindowsBlue
import com.nikakvo.phonedrive.usb.Link
import com.nikakvo.phonedrive.usb.UsbState

/** One entry of the side menu. */
data class DrawerItem(val label: String, val icon: ImageVector, val tint: Color, val onClick: () -> Unit)

private val Pink = Color(0xFFF48FB1)

/**
 * Side menu: a circuit-board picture with the app name and what is hosted, then the destinations with
 * coloured icons. [items] come from the main screen (it knows which ones apply, e.g. no Create image
 * without a folder).
 */
@Composable
fun PhoneDriveDrawer(usb: UsbState?, items: List<DrawerItem>, current: String) {
    // 300 dp for the menu itself: in landscape the camera cutout or the navigation bar at this side comes on top.
    val side = DrawerDefaults.windowInsets.asPaddingValues().calculateStartPadding(LocalLayoutDirection.current)
    ModalDrawerSheet(
        drawerContainerColor = Color(0xFF0F1312),
        // The container is not a theme colour, so the content colour must be given (else text turns black).
        drawerContentColor = MaterialTheme.colorScheme.onSurface,
        drawerShape = RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp),
        modifier = Modifier.width(300.dp + side),
    ) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            DrawerHeader(usb)
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items.forEachIndexed { i, item ->
                    // A thin line between "where to go" and the app's own pages.
                    if (item.label == "Settings") HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                    val selected = item.label == current
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                            .background(if (selected) AccentSoft else Color.Transparent)
                            .clickable(onClick = item.onClick)
                            .padding(horizontal = 14.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(item.icon, null, tint = if (selected) Accent else item.tint, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(18.dp))
                        Text(
                            item.label,
                            color = if (selected) OnAccentSoft else MaterialTheme.colorScheme.onSurface,
                            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                        )
                    }
                    if (i == items.lastIndex) Spacer(Modifier.height(8.dp))
                }
            }
            Text(
                "No internet permission - everything stays on the phone",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
            )
        }
    }
}

/** The menu's items with their colours, built by the main screen. */
fun drawerItems(
    hasFolder: Boolean,
    onImages: () -> Unit, onStatus: () -> Unit, onCreate: () -> Unit, onFolder: () -> Unit,
    onSettings: () -> Unit, onHelp: () -> Unit, onAbout: () -> Unit, onRelease: () -> Unit,
): List<DrawerItem> = buildList {
    add(DrawerItem("Images", Icons.AutoMirrored.Outlined.ViewList, Accent, onImages))
    add(DrawerItem("Status", Icons.Outlined.Usb, Ok, onStatus))
    if (hasFolder) add(DrawerItem("Create image", Icons.Outlined.AddBox, Warn, onCreate))
    add(DrawerItem("Images folder", Icons.Outlined.SnippetFolder, CdPurple, onFolder))
    add(DrawerItem("Settings", Icons.Outlined.Settings, WindowsBlue, onSettings))
    add(DrawerItem("Help", Icons.AutoMirrored.Outlined.HelpOutline, DataTeal, onHelp))
    add(DrawerItem("About", Icons.Outlined.Info, Pink, onAbout))
    add(DrawerItem("Check for new release", Icons.Outlined.NewReleases, LinuxYellow, onRelease))
}

@Composable
private fun DrawerHeader(usb: UsbState?) {
    Box(Modifier.fillMaxWidth().heightIn(min = 230.dp).background(Color(0xFF07181B))) {
        // Some traces start outside the picture: without the clip they show beside it in landscape.
        CircuitArt(Modifier.matchParentSize().clipToBounds())
        Column(
            Modifier.align(Alignment.BottomStart).padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(56.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xFF0B2A30))
                        .border(1.dp, Color(0xFF2D6A73), RoundedCornerShape(18.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.ic_launcher_foreground), null, tint = Color.Unspecified,
                        modifier = Modifier.size(56.dp))
                }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text("PhoneDrive", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                        color = Color.White)
                    Text("Version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF8FB7BC))
                }
            }
            // What is hosted right now, from the live state (same words as the status card).
            val color = when {
                usb == null || !usb.loaded -> MaterialTheme.colorScheme.onSurfaceVariant
                usb.exposed && usb.link == Link.CONNECTED -> Ok
                else -> Warn
            }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xEB111A17))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(color))
                Spacer(Modifier.width(10.dp))
                val style = MaterialTheme.typography.bodySmall
                val textColor = color.copy(alpha = 0.9f)
                if (usb == null || !usb.loaded) Text(
                    if (usb == null) "Reading USB state..." else "Not hosting any images", style = style, color = textColor,
                ) else HostedNames(usb, withModes = color == Ok, style = style, color = textColor)
            }
        }
    }
}

/**
 * The header picture: faint circuit-board traces with a few glowing nodes and a small USB sign, drawn in
 * code (no image file, nothing loaded). Kept pale so the text over it stays easy to read.
 */
@Composable
private fun CircuitArt(modifier: Modifier) {
    Canvas(modifier) {
        val sx = size.width / 300f
        val sy = size.height / 230f
        fun p(x: Float, y: Float) = Offset(x * sx, y * sy)
        val trace = Color(0xFF173F45)
        val stroke = Stroke(width = 1.5f * sx, cap = StrokeCap.Round)
        val lines = listOf(
            listOf(-10f to 40f, 70f to 40f, 90f to 60f, 150f to 60f, 165f to 45f, 315f to 45f),
            listOf(-10f to 78f, 30f to 78f, 48f to 96f, 138f to 96f, 160f to 74f, 220f to 74f, 240f to 94f, 310f to 94f),
            listOf(120f to -10f, 120f to 20f, 138f to 38f, 138f to 78f),
            listOf(210f to -10f, 210f to 42f, 194f to 58f, 194f to 102f),
            listOf(260f to 60f, 260f to 100f, 240f to 120f, 200f to 120f),
            listOf(-10f to 120f, 45f to 120f, 59f to 134f, 109f to 134f),
            listOf(175f to 140f, 235f to 140f, 253f to 122f, 313f to 122f),
            listOf(40f to -10f, 40f to 16f, 52f to 28f, 82f to 28f),
        )
        lines.forEach { pts ->
            val path = Path().apply {
                pts.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(x * sx, y * sy) else lineTo(x * sx, y * sy) }
            }
            drawPath(path, trace, style = stroke)
        }
        val node = Accent.copy(alpha = 0.55f)
        listOf(90f to 60f, 165f to 45f, 138f to 78f, 194f to 102f, 240f to 120f, 82f to 28f, 109f to 134f, 253f to 122f)
            .forEachIndexed { i, (x, y) -> drawCircle(node, radius = (if (i == 2) 3.5f else 2.8f) * sx, center = p(x, y)) }
        listOf(138f to 78f, 165f to 45f, 240f to 120f).forEachIndexed { i, (x, y) ->
            drawCircle(Accent.copy(alpha = 0.10f), radius = (if (i == 0) 12f else 9f) * sx, center = p(x, y))
        }
        // Small USB sign in the corner.
        val usb = Ok.copy(alpha = 0.55f)
        val us = Stroke(width = 1.5f * sx, cap = StrokeCap.Round)
        drawLine(usb, p(248f, 22f), p(248f, 50f), us.width, StrokeCap.Round)
        drawLine(usb, p(248f, 22f), p(242f, 30f), us.width, StrokeCap.Round)
        drawLine(usb, p(248f, 22f), p(254f, 30f), us.width, StrokeCap.Round)
        drawPath(Path().apply { moveTo(248f * sx, 38f * sy); lineTo(240f * sx, 38f * sy); lineTo(240f * sx, 33f * sy) }, usb, style = us)
        drawPath(Path().apply { moveTo(248f * sx, 42f * sy); lineTo(256f * sx, 42f * sy); lineTo(256f * sx, 38f * sy) }, usb, style = us)
    }
}
