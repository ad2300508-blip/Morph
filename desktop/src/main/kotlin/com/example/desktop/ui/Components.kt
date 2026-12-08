package com.example.desktop.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.desktop.service.Files
import com.example.desktop.theme.OmniAccent
import com.example.desktop.theme.OmniAccentSoft
import com.example.desktop.theme.OmniBorder
import com.example.desktop.theme.OmniDanger
import com.example.desktop.theme.OmniDangerSoft
import com.example.desktop.theme.OmniOnAccent
import com.example.desktop.theme.OmniSurface
import com.example.desktop.theme.OmniSurface2
import com.example.desktop.theme.OmniText
import com.example.desktop.theme.OmniTextMuted
import com.example.desktop.theme.RadiusCard
import com.example.desktop.theme.RadiusMd
import com.example.desktop.theme.RadiusSm
import com.example.desktop.theme.motionSpec
import com.example.desktop.theme.tweenSpec
import java.io.File

/** Hover state + hand cursor for anything clickable on desktop. */
@Composable
fun Modifier.hoverClick(source: MutableInteractionSource, enabled: Boolean = true, onClick: () -> Unit): Modifier =
    this
        .hoverable(source, enabled)
        .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
        .clickable(interactionSource = source, indication = LocalIndication.current, enabled = enabled, onClick = onClick)

@Composable
fun IconTile(icon: ImageVector, tint: Color, size: Int = 44) {
    Box(
        modifier = Modifier.size(size.dp).clip(RoundedCornerShape((size * 0.3f).dp)).background(tint.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size((size * 0.52f).dp))
    }
}

@Composable
fun ToolHeader(title: String, subtitle: String, icon: ImageVector, tint: Color, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
        IconButton(onClick = onBack, modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Indietro (Esc)", tint = OmniText)
        }
        Spacer(Modifier.width(8.dp))
        IconTile(icon, tint)
        Spacer(Modifier.width(14.dp))
        Column {
            Text(title, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = OmniText)
            Text(subtitle, fontSize = 14.sp, color = OmniTextMuted)
        }
    }
}

@Composable
fun Panel(modifier: Modifier = Modifier, title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(RadiusCard))
            .background(OmniSurface)
            .border(1.dp, OmniBorder, RoundedCornerShape(RadiusCard))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (title != null) Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = OmniText)
        content()
    }
}

/**
 * Big dashed target: click to pick, or drop files from Explorer anywhere on the window
 * (it lights up while something is being dragged).
 */
@Composable
fun DropZone(
    title: String,
    hint: String,
    tint: Color,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onPickFiles: () -> Unit,
    onPickFolder: (() -> Unit)? = null
) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val active = hovered || DropBus.dragging
    val borderColor by animateColorAsState(if (active) tint else OmniBorder, tweenSpec())
    val fill by animateColorAsState(if (active) tint.copy(alpha = 0.08f) else OmniSurface, tweenSpec())
    val lift by animateFloatAsState(if (DropBus.dragging) 1.02f else 1f, motionSpec(dampingRatio = 0.6f))
    Box(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { scaleX = lift; scaleY = lift }
            .clip(RoundedCornerShape(RadiusCard))
            .background(fill)
            .drawBehind {
                drawRoundRect(
                    color = borderColor,
                    cornerRadius = CornerRadius(RadiusCard.toPx()),
                    style = Stroke(width = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f)))
                )
            }
            .hoverClick(source, onClick = onPickFiles)
            .padding(if (compact) 16.dp else 36.dp),
        contentAlignment = Alignment.Center
    ) {
        if (compact) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Default.NoteAdd, contentDescription = null, tint = tint)
                Text(if (DropBus.dragging) "Rilascia per aggiungere" else title, color = OmniText, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                if (onPickFolder != null) {
                    TextButton(onClick = onPickFolder) {
                        Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Cartella")
                    }
                }
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                IconTile(Icons.Default.UploadFile, tint, size = 64)
                Text(if (DropBus.dragging) "Rilascia qui i file" else title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = OmniText)
                Text(hint, fontSize = 13.sp, color = OmniTextMuted)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 6.dp)) {
                    Button(
                        onClick = onPickFiles,
                        colors = ButtonDefaults.buttonColors(containerColor = tint, contentColor = Color.White),
                        shape = RoundedCornerShape(RadiusMd)
                    ) { Text("Scegli file") }
                    if (onPickFolder != null) {
                        OutlinedButton(onClick = onPickFolder, shape = RoundedCornerShape(RadiusMd)) {
                            Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Scegli cartella")
                        }
                    }
                }
            }
        }
    }
}

fun iconFor(name: String): ImageVector = when (name.substringAfterLast('.', "").lowercase()) {
    "pdf" -> Icons.Default.PictureAsPdf
    "jpg", "jpeg", "png", "bmp", "gif", "webp", "heic", "tif", "tiff", "svg" -> Icons.Default.Image
    "mp3", "wav", "m4a", "aac", "ogg", "flac", "opus" -> Icons.Default.AudioFile
    "mp4", "mkv", "mov", "avi", "webm", "wmv" -> Icons.Default.Movie
    "zip", "7z", "rar", "gz", "tar" -> Icons.Default.FolderZip
    "doc", "docx", "txt", "md", "odt", "rtf", "xls", "xlsx", "ppt", "pptx", "csv" -> Icons.Default.Description
    else -> Icons.Default.InsertDriveFile
}

@Composable
fun FileRow(
    name: String,
    detail: String,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit = {},
    onRemove: (() -> Unit)? = null
) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val bg by animateColorAsState(if (hovered) OmniSurface2 else Color.Transparent, tweenSpec(140))
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(RadiusSm))
            .background(bg)
            .hoverable(source)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(iconFor(name), contentDescription = null, tint = OmniTextMuted, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name, color = OmniText, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, color = OmniTextMuted, fontSize = 12.sp, maxLines = 1)
        }
        trailing()
        if (onRemove != null) {
            IconButton(onClick = onRemove, modifier = Modifier.size(32.dp).pointerHoverIcon(PointerIcon.Hand)) {
                Icon(Icons.Default.Close, contentDescription = "Rimuovi", tint = OmniTextMuted, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** Pill-shaped single choice, the desktop twin of the Android segmented control. */
@Composable
fun <T> Segmented(options: List<T>, selected: T, label: (T) -> String, enabled: Boolean = true, onSelect: (T) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(RadiusSm))
            .background(OmniSurface2)
            .padding(4.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.5f },
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            val bg by animateColorAsState(if (isSelected) OmniSurface else Color.Transparent, tweenSpec(160))
            val fg by animateColorAsState(if (isSelected) OmniText else OmniTextMuted, tweenSpec(160))
            val source = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(RadiusSm - 3.dp))
                    .background(bg)
                    .then(if (isSelected) Modifier.border(1.dp, OmniBorder, RoundedCornerShape(RadiusSm - 3.dp)) else Modifier)
                    .hoverClick(source, enabled = enabled) { onSelect(option) }
                    .padding(vertical = 8.dp, horizontal = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(label(option), color = fg, fontSize = 13.sp, fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
            }
        }
    }
}

/** Choice card with title + hint, for the few options that need explaining. */
@Composable
fun ChoiceCard(title: String, hint: String, selected: Boolean, tint: Color, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val border by animateColorAsState(if (selected) tint else if (hovered) OmniTextMuted else OmniBorder, tweenSpec(160))
    val bg by animateColorAsState(if (selected) tint.copy(alpha = 0.08f) else OmniSurface, tweenSpec(160))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(RadiusSm))
            .background(bg)
            .border(BorderStroke(if (selected) 2.dp else 1.dp, border), RoundedCornerShape(RadiusSm))
            .hoverClick(source, onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(18.dp).clip(CircleShape).border(2.dp, if (selected) tint else OmniTextMuted, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            val dot by animateFloatAsState(if (selected) 1f else 0f, motionSpec(dampingRatio = 0.6f))
            Box(Modifier.size(9.dp).graphicsLayer { scaleX = dot; scaleY = dot }.clip(CircleShape).background(tint))
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, color = OmniText, fontWeight = FontWeight.Medium, fontSize = 14.sp)
            Text(hint, color = OmniTextMuted, fontSize = 12.sp)
        }
    }
}

@Composable
fun SwitchRow(title: String, checked: Boolean, hint: String? = null, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().graphicsLayer { alpha = if (enabled) 1f else 0.5f }
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = OmniText, fontSize = 14.sp)
            if (hint != null) Text(hint, color = OmniTextMuted, fontSize = 12.sp)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(checkedTrackColor = OmniAccent, checkedThumbColor = OmniOnAccent),
            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
        )
    }
}

@Composable
fun SliderRow(title: String, value: Int, range: IntRange, suffix: String = "", enabled: Boolean = true, onChange: (Int) -> Unit) {
    Column(Modifier.graphicsLayer { alpha = if (enabled) 1f else 0.5f }) {
        Row {
            Text(title, color = OmniText, fontSize = 14.sp, modifier = Modifier.weight(1f))
            Text("$value$suffix", color = OmniAccent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.toInt()) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            enabled = enabled,
            colors = SliderDefaults.colors(thumbColor = OmniAccent, activeTrackColor = OmniAccent),
            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
        )
    }
}

@Composable
fun NameField(value: String, placeholder: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        placeholder = { Text(placeholder, color = OmniTextMuted) },
        label = { Text("Nome del risultato") },
        shape = RoundedCornerShape(RadiusSm),
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = OmniAccent, unfocusedBorderColor = OmniBorder),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
fun OutputFolderRow(folder: File, onChange: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Text("Salva in", color = OmniTextMuted, fontSize = 12.sp)
            Text(folder.path, color = OmniText, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        TextButton(onClick = onChange) { Text("Cambia") }
    }
}

/** Main action with an inline spinner while running; Esc/Annulla cancels. */
@Composable
fun ActionButton(text: String, running: Boolean, enabled: Boolean, tint: Color, onClick: () -> Unit, onCancel: () -> Unit) {
    if (running) {
        OutlinedButton(
            onClick = onCancel,
            shape = RoundedCornerShape(RadiusMd),
            modifier = Modifier.fillMaxWidth().height(50.dp)
        ) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = tint)
            Spacer(Modifier.width(10.dp))
            Text("Annulla")
        }
    } else {
        Button(
            onClick = onClick,
            enabled = enabled,
            colors = ButtonDefaults.buttonColors(containerColor = tint, contentColor = Color.White),
            shape = RoundedCornerShape(RadiusMd),
            modifier = Modifier.fillMaxWidth().height(50.dp).pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
        ) {
            Text(text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        }
    }
}

@Composable
fun ProgressPanel(visible: Boolean, fraction: Float, label: String, tint: Color) {
    val animated by animateFloatAsState(fraction.coerceIn(0f, 1f), tweenSpec(260))
    AnimatedVisibility(visible, enter = expandVertically(motionSpec()) + fadeIn(), exit = shrinkVertically(motionSpec()) + fadeOut()) {
        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LinearProgressIndicator(
                progress = { animated },
                color = tint,
                trackColor = OmniSurface2,
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape)
            )
            Text(label, color = OmniTextMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun ErrorBanner(message: String?, onDismiss: () -> Unit) {
    AnimatedVisibility(message != null, enter = expandVertically(motionSpec()) + fadeIn(), exit = shrinkVertically(motionSpec()) + fadeOut()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(RadiusSm))
                .background(OmniDangerSoft)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = OmniDanger)
            Spacer(Modifier.width(10.dp))
            Text(message.orEmpty(), color = OmniText, fontSize = 13.sp, modifier = Modifier.weight(1f))
            IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.Close, contentDescription = "Chiudi", tint = OmniTextMuted, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
fun SummaryChip(text: String) {
    Box(
        Modifier.clip(CircleShape).background(OmniAccentSoft).padding(horizontal = 12.dp, vertical = 5.dp)
    ) {
        Text(text, color = OmniAccent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun EmptyHint(text: String) {
    Box(Modifier.fillMaxWidth().heightIn(min = 80.dp), contentAlignment = Alignment.Center) {
        Text(text, color = OmniTextMuted, fontSize = 13.sp)
    }
}

fun sizeLabel(bytes: Long): String = Files.formatSize(bytes)
