package com.waeasysticker.app.ui.capture

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.waeasysticker.app.data.StickerPack
import com.waeasysticker.app.processing.CutoutResult
import com.waeasysticker.app.processing.DetectedBox
import com.waeasysticker.app.processing.RegionSelectionMath
import com.waeasysticker.app.processing.StickerBitmapProcessor
import com.waeasysticker.app.ui.theme.GlowCyan
import com.waeasysticker.app.ui.theme.WhatsAppGreen
import com.waeasysticker.app.ui.theme.WhatsAppTeal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.hypot

data class OverlaySavedState(
    val pack: StickerPack,
    val alreadyInWhatsApp: Boolean,
    val syncedToWhatsApp: Boolean = false
)

@Composable
fun StickerCaptureOverlay(
    screenshot: Bitmap,
    detectedBoxes: List<DetectedBox>,
    packs: List<StickerPack>,
    initialPackId: String,
    initialUseCutout: Boolean,
    initialWhiteOutline: Boolean,
    isProcessing: Boolean,
    cutoutResult: CutoutResult?,
    savedState: OverlaySavedState?,
    onTapPoint: (bitmapX: Float, bitmapY: Float) -> Unit,
    onCircleDragComplete: (points: List<Pair<Float, Float>>, box: DetectedBox) -> Unit,
    onClearSelection: () -> Unit,
    onSaveToWhatsApp: (finalBitmap512: Bitmap, packId: String) -> Unit,
    onSyncPackToWhatsApp: (StickerPack) -> Unit,
    onOpenWhatsApp: () -> Unit,
    onDismiss: () -> Unit
) {
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    val strokePoints = remember { mutableStateListOf<Offset>() }
    var lastTapPoint by remember { mutableStateOf<Offset?>(null) }

    var useCutout by remember(cutoutResult) {
        mutableStateOf(initialUseCutout && cutoutResult?.cutoutBitmap != null)
    }
    var addWhiteOutline by remember(cutoutResult) { mutableStateOf(initialWhiteOutline) }
    var selectedPackId by remember(initialPackId, packs) {
        mutableStateOf(
            packs.firstOrNull { it.identifier == initialPackId }?.identifier
                ?: packs.firstOrNull()?.identifier.orEmpty()
        )
    }
    var previewBitmap512 by remember { mutableStateOf<Bitmap?>(null) }

    // Re-render the exact 512x512 WhatsApp sticker preview whenever toggles change
    LaunchedEffect(cutoutResult, useCutout, addWhiteOutline) {
        val res = cutoutResult
        if (res == null) {
            previewBitmap512 = null
            return@LaunchedEffect
        }
        val activeSource = if (useCutout && res.cutoutBitmap != null) {
            res.cutoutBitmap
        } else {
            res.fullCropBitmap
        }
        val isRectFull = !(useCutout && res.cutoutBitmap != null)
        previewBitmap512 = withContext(Dispatchers.Default) {
            StickerBitmapProcessor.formatToWhatsAppCanvas(
                source = activeSource,
                addWhiteOutline = addWhiteOutline,
                roundedFullRect = isRectFull
            )
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "edgeGlow")
    val glowPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glowPhase"
    )

    val screenshotImageBitmap = remember(screenshot) { screenshot.asImageBitmap() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { viewSize = it }
    ) {
        // 1. Frozen screenshot background
        Image(
            bitmap = screenshotImageBitmap,
            contentDescription = "Captured screen",
            contentScale = ContentScale.FillBounds,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(cutoutResult, isProcessing, viewSize) {
                    if (cutoutResult != null || isProcessing) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        strokePoints.clear()
                        strokePoints.add(down.position)
                        var totalDistance = 0f
                        var prev = down.position

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull() ?: break
                            if (!change.pressed) {
                                break
                            }
                            val pos = change.position
                            val dist = hypot(pos.x - prev.x, pos.y - prev.y)
                            if (dist >= 4f) {
                                totalDistance += dist
                                strokePoints.add(pos)
                                prev = pos
                            }
                            change.consume()
                        }

                        if (viewSize.width > 0 && viewSize.height > 0) {
                            val scaleX = screenshot.width.toFloat() / viewSize.width.toFloat()
                            val scaleY = screenshot.height.toFloat() / viewSize.height.toFloat()

                            if (totalDistance < 38f) {
                                // Single tap -> auto-detect image / AI subject
                                lastTapPoint = down.position
                                strokePoints.clear()
                                onTapPoint(down.position.x * scaleX, down.position.y * scaleY)
                            } else {
                                // Circle / lasso / drag selection
                                val bmpPoints = strokePoints.map { (it.x * scaleX) to (it.y * scaleY) }
                                val box = RegionSelectionMath.computeBoundsFromPoints(
                                    points = bmpPoints,
                                    screenWidth = screenshot.width,
                                    screenHeight = screenshot.height
                                )
                                if (box != null) {
                                    onCircleDragComplete(bmpPoints, box)
                                } else {
                                    lastTapPoint = down.position
                                    onTapPoint(down.position.x * scaleX, down.position.y * scaleY)
                                }
                                strokePoints.clear()
                            }
                        }
                    }
                }
        )

        // 2. Circle-to-Sticker luminous overlay & bounding highlights
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Subtle dim scrim so glow and highlights pop
            drawRect(color = Color.Black.copy(alpha = if (cutoutResult != null) 0.45f else 0.14f))

            // Animated luminous edge glow (Circle-to-Search vibe in WhatsApp green/cyan)
            val borderBrush = Brush.sweepGradient(
                colors = listOf(
                    WhatsAppGreen.copy(alpha = 0.75f + 0.2f * glowPhase),
                    GlowCyan.copy(alpha = 0.85f),
                    WhatsAppTeal.copy(alpha = 0.75f),
                    Color(0xFF93F9B9).copy(alpha = 0.8f),
                    WhatsAppGreen.copy(alpha = 0.75f + 0.2f * glowPhase)
                )
            )
            drawRect(
                brush = borderBrush,
                style = Stroke(width = 14.dp.toPx())
            )

            if (viewSize.width > 0 && viewSize.height > 0) {
                val invScaleX = size.width / screenshot.width.toFloat()
                val invScaleY = size.height / screenshot.height.toFloat()

                // Subtle guides on detected tappable images when waiting for tap
                if (cutoutResult == null && !isProcessing) {
                    detectedBoxes
                        .filter {
                            it.width >= 90 && it.height >= 90 &&
                                it.area < screenshot.width.toLong() * screenshot.height.toLong() * 0.85
                        }
                        .take(12)
                        .forEach { box ->
                            drawRoundRect(
                                color = Color.White.copy(alpha = 0.35f),
                                topLeft = Offset(box.left * invScaleX, box.top * invScaleY),
                                size = Size(box.width * invScaleX, box.height * invScaleY),
                                cornerRadius = CornerRadius(12.dp.toPx()),
                                style = Stroke(
                                    width = 1.5.dp.toPx(),
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 12f))
                                )
                            )
                        }
                }

                // Selected region highlight
                val selectedBox = cutoutResult?.selectedBox
                if (selectedBox != null) {
                    drawRoundRect(
                        color = WhatsAppGreen,
                        topLeft = Offset(selectedBox.left * invScaleX, selectedBox.top * invScaleY),
                        size = Size(selectedBox.width * invScaleX, selectedBox.height * invScaleY),
                        cornerRadius = CornerRadius(14.dp.toPx()),
                        style = Stroke(width = 3.dp.toPx())
                    )
                }

                // Active finger circle/lasso trail
                if (strokePoints.size > 1) {
                    val path = Path().apply {
                        moveTo(strokePoints.first().x, strokePoints.first().y)
                        for (i in 1 until strokePoints.size) {
                            lineTo(strokePoints[i].x, strokePoints[i].y)
                        }
                    }
                    drawPath(
                        path = path,
                        color = WhatsAppGreen.copy(alpha = 0.35f),
                        style = Stroke(
                            width = 18.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                    drawPath(
                        path = path,
                        color = Color.White,
                        style = Stroke(
                            width = 5.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }

                // Tap ripple while segmenting
                val tap = lastTapPoint
                if (isProcessing && tap != null) {
                    drawCircle(
                        color = WhatsAppGreen.copy(alpha = 0.35f),
                        radius = (34f + 26f * glowPhase).dp.toPx(),
                        center = tap
                    )
                    drawCircle(
                        color = Color.White,
                        radius = 16.dp.toPx(),
                        center = tap,
                        style = Stroke(width = 3.dp.toPx())
                    )
                }
            }
        }

        // 3. Top instruction pill + close button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = Color(0xCC111B21),
                shape = RoundedCornerShape(999.dp),
                shadowElevation = 6.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoFixHigh,
                        contentDescription = null,
                        tint = WhatsAppGreen,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = when {
                            isProcessing -> "Cutting out sticker..."
                            cutoutResult != null -> "Preview & send to WhatsApp"
                            else -> "Tap any image or circle it"
                        },
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(Color(0xCC111B21))
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Close overlay",
                    tint = Color.White
                )
            }
        }

        // 4. Center spinner while AI cutout runs
        AnimatedVisibility(
            visible = isProcessing,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Surface(
                color = Color(0xE6111B21),
                shape = RoundedCornerShape(20.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        color = WhatsAppGreen,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "Extracting subject...",
                        color = Color.White,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // 5. Sticker preview & 1-tap WhatsApp export bottom sheet
        AnimatedVisibility(
            visible = cutoutResult != null && !isProcessing,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            StickerPreviewSheet(
                previewBitmap = previewBitmap512,
                hasCutout = cutoutResult?.cutoutBitmap != null,
                statusNote = cutoutResult?.statusNote,
                useCutout = useCutout,
                onToggleCutout = { useCutout = it },
                addWhiteOutline = addWhiteOutline,
                onToggleWhiteOutline = { addWhiteOutline = it },
                packs = packs,
                selectedPackId = selectedPackId,
                onSelectPack = { selectedPackId = it },
                savedState = savedState,
                onPickAgain = onClearSelection,
                onSaveClick = {
                    val bmp = previewBitmap512
                    if (bmp != null) {
                        onSaveToWhatsApp(bmp, selectedPackId)
                    }
                },
                onSyncClick = { pack -> onSyncPackToWhatsApp(pack) },
                onOpenWhatsApp = onOpenWhatsApp,
                onDone = onDismiss
            )
        }
    }
}

@Composable
private fun StickerPreviewSheet(
    previewBitmap: Bitmap?,
    hasCutout: Boolean,
    statusNote: String?,
    useCutout: Boolean,
    onToggleCutout: (Boolean) -> Unit,
    addWhiteOutline: Boolean,
    onToggleWhiteOutline: (Boolean) -> Unit,
    packs: List<StickerPack>,
    selectedPackId: String,
    onSelectPack: (String) -> Unit,
    savedState: OverlaySavedState?,
    onPickAgain: () -> Unit,
    onSaveClick: () -> Unit,
    onSyncClick: (StickerPack) -> Unit,
    onOpenWhatsApp: () -> Unit,
    onDone: () -> Unit
) {
    var packMenuExpanded by remember { mutableStateOf(false) }
    val selectedPack = packs.firstOrNull { it.identifier == selectedPackId } ?: packs.firstOrNull()

    Surface(
        color = Color(0xFF111B21),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        shadowElevation = 16.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Drag handle indicator
            Box(
                modifier = Modifier
                    .width(40.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.25f))
            )
            Spacer(Modifier.height(14.dp))

            // Sticker preview over checkerboard transparency pattern
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(136.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(20.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    CheckerboardBackground(modifier = Modifier.fillMaxSize())
                    if (previewBitmap != null) {
                        Image(
                            bitmap = previewBitmap.asImageBitmap(),
                            contentDescription = "Sticker preview",
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(6.dp),
                            contentScale = ContentScale.Fit
                        )
                    } else {
                        CircularProgressIndicator(color = WhatsAppGreen, modifier = Modifier.size(28.dp))
                    }
                }

                Spacer(Modifier.width(16.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (savedState != null) "Sticker saved!" else "Ready for WhatsApp",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )

                    if (statusNote != null && !hasCutout) {
                        Text(
                            text = statusNote,
                            color = Color(0xFFAEBAC1),
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }

                    // Mode toggles (Cutout vs Full + White Outline)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = useCutout,
                            onClick = { if (hasCutout) onToggleCutout(!useCutout) },
                            enabled = hasCutout,
                            label = {
                                Text(
                                    text = if (useCutout) "Cutout" else "Full",
                                    fontSize = 12.sp
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (useCutout) Icons.Rounded.AutoFixHigh else Icons.Rounded.Crop,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = WhatsAppGreen.copy(alpha = 0.22f),
                                selectedLabelColor = WhatsAppGreen,
                                selectedLeadingIconColor = WhatsAppGreen,
                                labelColor = Color(0xFFE9EDEF)
                            )
                        )

                        FilterChip(
                            selected = addWhiteOutline,
                            onClick = { onToggleWhiteOutline(!addWhiteOutline) },
                            label = { Text("Border", fontSize = 12.sp) },
                            leadingIcon = if (addWhiteOutline) {
                                {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            } else null,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Color.White.copy(alpha = 0.18f),
                                selectedLabelColor = Color.White,
                                selectedLeadingIconColor = Color.White,
                                labelColor = Color(0xFFAEBAC1)
                            )
                        )
                    }

                    // Pack selector
                    if (selectedPack != null && savedState == null) {
                        Box {
                            Surface(
                                color = Color(0xFF1F2C34),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.clickable { packMenuExpanded = true }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Folder,
                                        contentDescription = null,
                                        tint = WhatsAppGreen,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = selectedPack.name,
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            DropdownMenu(
                                expanded = packMenuExpanded,
                                onDismissRequest = { packMenuExpanded = false }
                            ) {
                                packs.forEach { pack ->
                                    DropdownMenuItem(
                                        text = { Text("${pack.name} (${pack.realStickerCount})") },
                                        onClick = {
                                            onSelectPack(pack.identifier)
                                            packMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            if (savedState == null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onPickAgain,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(0.38f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = Color.White
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Repick", color = Color.White)
                    }

                    Button(
                        onClick = onSaveClick,
                        enabled = previewBitmap != null,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = WhatsAppGreen,
                            contentColor = Color(0xFF003919)
                        ),
                        modifier = Modifier.weight(0.62f)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Add to WhatsApp",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            } else {
                Text(
                    text = if (savedState.syncedToWhatsApp) {
                        "Synced to \"${savedState.pack.name}\" — ready to send in WhatsApp!"
                    } else {
                        "Saved to \"${savedState.pack.name}\". Tap Sync if WhatsApp didn't update yet."
                    },
                    color = Color(0xFFAEBAC1),
                    fontSize = 13.sp,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onPickAgain,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(0.42f)
                    ) {
                        Text("Make another", color = Color.White)
                    }
                    Button(
                        onClick = {
                            if (savedState.syncedToWhatsApp) {
                                onOpenWhatsApp()
                            } else {
                                onSyncClick(savedState.pack)
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = WhatsAppGreen,
                            contentColor = Color(0xFF003919)
                        ),
                        modifier = Modifier.weight(0.58f)
                    ) {
                        Text(
                            text = if (savedState.syncedToWhatsApp) "Open WhatsApp" else "Sync to WhatsApp",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CheckerboardBackground(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val tile = 12.dp.toPx()
        val cols = (size.width / tile).toInt() + 1
        val rows = (size.height / tile).toInt() + 1
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val isLight = (r + c) % 2 == 0
                drawRect(
                    color = if (isLight) Color(0xFF2B3940) else Color(0xFF1F2C34),
                    topLeft = Offset(c * tile, r * tile),
                    size = Size(tile, tile)
                )
            }
        }
    }
}
