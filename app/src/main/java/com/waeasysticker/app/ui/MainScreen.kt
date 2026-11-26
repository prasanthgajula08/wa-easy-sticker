package com.waeasysticker.app.ui

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.waeasysticker.app.BuildConfig
import com.waeasysticker.app.data.StickerItem
import com.waeasysticker.app.data.StickerPack
import com.waeasysticker.app.data.UserSettings
import com.waeasysticker.app.data.WhatsAppPackSpec
import com.waeasysticker.app.ui.capture.CheckerboardBackground
import com.waeasysticker.app.ui.theme.WhatsAppGreen
import com.waeasysticker.app.update.UpdateStatus
import java.io.File

data class SetupStatus(
    val isDefaultAssistant: Boolean,
    val isAccessibilityRunning: Boolean,
    val isWhatsAppInstalled: Boolean,
    val whitelistedPackIds: Set<String>
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    packs: List<StickerPack>,
    settings: UserSettings,
    status: SetupStatus,
    updateStatus: UpdateStatus,
    resolveStickerFile: (packId: String, fileName: String) -> File,
    onAddPackToWhatsApp: (StickerPack) -> Unit,
    onCreatePack: (name: String) -> Unit,
    onDeletePack: (packId: String) -> Unit,
    onDeleteSticker: (packId: String, fileName: String) -> Unit,
    onSetDefaultPack: (packId: String) -> Unit,
    onPickTestImage: () -> Unit,
    onOpenAssistantSettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onUpdateSettings: ((UserSettings) -> UserSettings) -> Unit,
    onCheckForUpdates: () -> Unit,
    onInstallUpdate: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var showCreatePackDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "WA Easy Sticker",
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (status.isDefaultAssistant || status.isAccessibilityRunning) {
                                "Screen capture ready"
                            } else {
                                "Enable a capture trigger in Setup"
                            },
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    if (selectedTab == 0) {
                        IconButton(onClick = { showCreatePackDialog = true }) {
                            Icon(Icons.Rounded.Add, contentDescription = "New sticker pack")
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onPickTestImage,
                icon = { Icon(Icons.Rounded.Image, contentDescription = null) },
                text = { Text("Try on Photo") },
                containerColor = WhatsAppGreen,
                contentColor = Color(0xFF003919)
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Rounded.Layers, contentDescription = null) },
                    label = { Text("Sticker Packs") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                    label = { Text("Triggers & Setup") }
                )
            }
        }
    ) { innerPadding ->
        if (selectedTab == 0) {
            PacksTab(
                modifier = Modifier.padding(innerPadding),
                packs = packs,
                defaultPackId = settings.defaultPackId,
                status = status,
                updateStatus = updateStatus,
                resolveStickerFile = resolveStickerFile,
                onAddPackToWhatsApp = onAddPackToWhatsApp,
                onSetDefaultPack = onSetDefaultPack,
                onDeletePack = onDeletePack,
                onDeleteSticker = onDeleteSticker,
                onInstallUpdate = onInstallUpdate,
                onGoToSetup = { selectedTab = 1 }
            )
        } else {
            SetupTab(
                modifier = Modifier.padding(innerPadding),
                settings = settings,
                status = status,
                updateStatus = updateStatus,
                onOpenAssistantSettings = onOpenAssistantSettings,
                onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                onUpdateSettings = onUpdateSettings,
                onCheckForUpdates = onCheckForUpdates,
                onInstallUpdate = onInstallUpdate
            )
        }
    }

    if (showCreatePackDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreatePackDialog = false },
            title = { Text("New Sticker Pack") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Pack name") },
                    placeholder = { Text("e.g., Memes, Pets, Friends") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (name.isNotBlank()) {
                            onCreatePack(name.trim())
                            showCreatePackDialog = false
                        }
                    }
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreatePackDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun PacksTab(
    modifier: Modifier,
    packs: List<StickerPack>,
    defaultPackId: String,
    status: SetupStatus,
    updateStatus: UpdateStatus,
    resolveStickerFile: (packId: String, fileName: String) -> File,
    onAddPackToWhatsApp: (StickerPack) -> Unit,
    onSetDefaultPack: (packId: String) -> Unit,
    onDeletePack: (packId: String) -> Unit,
    onDeleteSticker: (packId: String, fileName: String) -> Unit,
    onInstallUpdate: () -> Unit,
    onGoToSetup: () -> Unit
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (updateStatus is UpdateStatus.Available || updateStatus is UpdateStatus.Downloading) {
            item(key = "update_banner") {
                UpdateAvailableBanner(
                    updateStatus = updateStatus,
                    onInstallUpdate = onInstallUpdate
                )
            }
        }

        if (!status.isDefaultAssistant && !status.isAccessibilityRunning) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    ),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Set up bottom-bar sticker capture",
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Enable Digital Assistant (long-press bottom bar) or the Edge Handle / Quick Settings Tile so you can tap any image on screen to turn it into a sticker.",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = onGoToSetup) {
                            Text("Open Setup")
                        }
                    }
                }
            }
        }

        items(packs, key = { it.identifier }) { pack ->
            val isDefault = pack.identifier == defaultPackId
            val isAdded = status.whitelistedPackIds.contains(pack.identifier)
            StickerPackCard(
                pack = pack,
                isDefault = isDefault,
                isAddedInWhatsApp = isAdded,
                resolveStickerFile = resolveStickerFile,
                onAddToWhatsApp = { onAddPackToWhatsApp(pack) },
                onSetDefault = { onSetDefaultPack(pack.identifier) },
                onDeletePack = if (pack.identifier != WhatsAppPackSpec.DEFAULT_PACK_ID) {
                    { onDeletePack(pack.identifier) }
                } else null,
                onDeleteSticker = { file -> onDeleteSticker(pack.identifier, file) }
            )
        }
    }
}

@Composable
private fun StickerPackCard(
    pack: StickerPack,
    isDefault: Boolean,
    isAddedInWhatsApp: Boolean,
    resolveStickerFile: (packId: String, fileName: String) -> File,
    onAddToWhatsApp: () -> Unit,
    onSetDefault: () -> Unit,
    onDeletePack: (() -> Unit)?,
    onDeleteSticker: (fileName: String) -> Unit
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = pack.name,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (isDefault) {
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                color = WhatsAppGreen.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text(
                                    text = "Default",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = WhatsAppGreen,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = "${pack.realStickerCount} captured • ${pack.stickers.size}/30 in pack",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (!isDefault) {
                    TextButton(onClick = onSetDefault) {
                        Text("Set default", fontSize = 12.sp)
                    }
                }
                if (onDeletePack != null) {
                    IconButton(onClick = onDeletePack) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = "Delete pack",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // 4-column sticker grid (up to 8 visible directly, or all chunks of 4)
            val rows = pack.stickers.chunked(4)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                rows.forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowItems.forEach { item ->
                            StickerTile(
                                modifier = Modifier.weight(1f),
                                file = resolveStickerFile(pack.identifier, item.fileName),
                                item = item,
                                onDelete = if (!item.isPlaceholder) {
                                    { onDeleteSticker(item.fileName) }
                                } else null
                            )
                        }
                        repeat(4 - rowItems.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                if (isAddedInWhatsApp) {
                    OutlinedButton(
                        onClick = onAddToWhatsApp,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = WhatsAppGreen,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Added in WhatsApp • Sync")
                    }
                } else {
                    Button(
                        onClick = onAddToWhatsApp,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = WhatsAppGreen,
                            contentColor = Color(0xFF003919)
                        )
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Add Pack to WhatsApp", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun StickerTile(
    modifier: Modifier,
    file: File,
    item: StickerItem,
    onDelete: (() -> Unit)?
) {
    val bitmap = remember(file.absolutePath, file.lastModified()) {
        if (file.exists()) BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() else null
    }
    var showDelete by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(14.dp))
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(enabled = onDelete != null) { showDelete = !showDelete },
        contentAlignment = Alignment.Center
    ) {
        CheckerboardBackground(modifier = Modifier.fillMaxSize())
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = "Sticker",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp),
                contentScale = ContentScale.Fit,
                alpha = if (item.isPlaceholder) 0.5f else 1f
            )
        }
        if (item.isPlaceholder) {
            Surface(
                color = Color(0xAA000000),
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 3.dp)
            ) {
                Text(
                    text = "Starter",
                    fontSize = 9.sp,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                )
            }
        }
        if (showDelete && onDelete != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xBB000000)),
                contentAlignment = Alignment.Center
            ) {
                IconButton(onClick = {
                    showDelete = false
                    onDelete()
                }) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = "Remove sticker",
                        tint = Color(0xFFFF6B6B)
                    )
                }
            }
        }
    }
}

@Composable
private fun SetupTab(
    modifier: Modifier,
    settings: UserSettings,
    status: SetupStatus,
    updateStatus: UpdateStatus,
    onOpenAssistantSettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onUpdateSettings: ((UserSettings) -> UserSettings) -> Unit,
    onCheckForUpdates: () -> Unit,
    onInstallUpdate: () -> Unit
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            TriggerCard(
                icon = Icons.Rounded.Gesture,
                title = "1. Long-Press Bottom Bar (Assistant)",
                badgeText = if (status.isDefaultAssistant) "Active" else "Not set",
                badgeActive = status.isDefaultAssistant,
                description = "Set WA Easy Sticker as your Default Digital Assistant so holding the bottom gesture bar (or swiping from a bottom corner) freezes any screen and lets you tap an image to make a WhatsApp sticker.\n\nTip for Pixel & Samsung: If Google's Circle to Search intercepts the bottom bar, either turn off Circle to Search in Navigation settings, OR keep Circle to Search and use Trigger #2 below!",
                actionLabel = "Open Digital Assistant Settings",
                onAction = onOpenAssistantSettings
            )
        }

        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.TouchApp,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "2. Edge Handle & Silent Tile Capture",
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            modifier = Modifier.weight(1f)
                        )
                        StatusBadge(
                            text = if (status.isAccessibilityRunning) "Running" else "Off",
                            active = status.isAccessibilityRunning
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Want to keep Circle to Search on the bottom bar? Enable WA Easy Sticker's Accessibility Capture to get a subtle translucent pill on the screen edge (tap or hold it anytime) AND instant popup-free capture from the Quick Settings Tile.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))

                    Button(
                        onClick = onOpenAccessibilitySettings,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            if (status.isAccessibilityRunning) "Manage Accessibility Service"
                            else "Enable Accessibility Capture"
                        )
                    }

                    Spacer(Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Show Edge Pill Handle", fontWeight = FontWeight.Medium)
                            Text(
                                text = "Subtle green pill along screen edge",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.edgeHandleEnabled,
                            enabled = status.isAccessibilityRunning,
                            onCheckedChange = { enabled ->
                                onUpdateSettings { it.copy(edgeHandleEnabled = enabled) }
                            }
                        )
                    }

                    if (settings.edgeHandleEnabled && status.isAccessibilityRunning) {
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = !settings.edgeHandleOnRight,
                                onClick = { onUpdateSettings { it.copy(edgeHandleOnRight = false) } },
                                label = { Text("Left edge") }
                            )
                            FilterChip(
                                selected = settings.edgeHandleOnRight,
                                onClick = { onUpdateSettings { it.copy(edgeHandleOnRight = true) } },
                                label = { Text("Right edge") }
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Vertical position (closer to bottom bar = right)",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Slider(
                            value = settings.edgeHandleVerticalBias,
                            onValueChange = { v ->
                                onUpdateSettings { it.copy(edgeHandleVerticalBias = v) }
                            },
                            valueRange = 0.25f..0.88f
                        )
                    }
                }
            }
        }

        item {
            TriggerCard(
                icon = Icons.Rounded.Widgets,
                title = "3. Quick Settings Tile",
                badgeText = "Built-in",
                badgeActive = true,
                description = "Swipe down your Quick Settings shade, tap the pencil (Edit), and drag the \"Make Sticker\" tile into your top shortcuts. Tap it on any app to capture an image into a WhatsApp sticker.",
                actionLabel = null,
                onAction = {}
            )
        }

        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.AutoFixHigh,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "Default Sticker Style",
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("AI Cutout by default", fontWeight = FontWeight.Medium)
                            Text(
                                text = "Remove background automatically on tap",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.cutoutByDefault,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(cutoutByDefault = v) } }
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("White sticker outline", fontWeight = FontWeight.Medium)
                            Text(
                                text = "Add a classic crisp white die-cut border",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.whiteOutlineByDefault,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(whiteOutlineByDefault = v) } }
                        )
                    }
                }
            }
        }

        item(key = "section_app_updates") {
            AppUpdatesCard(
                settings = settings,
                updateStatus = updateStatus,
                onToggleAutoCheck = { enabled ->
                    onUpdateSettings { it.copy(autoCheckUpdates = enabled) }
                },
                onUpdateRepoSlug = { slug ->
                    onUpdateSettings { it.copy(updateRepoSlug = slug.trim()) }
                },
                onCheckForUpdates = onCheckForUpdates,
                onInstallUpdate = onInstallUpdate
            )
        }
    }
}

@Composable
private fun UpdateAvailableBanner(
    updateStatus: UpdateStatus,
    onInstallUpdate: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SystemUpdate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                when (updateStatus) {
                    is UpdateStatus.Available -> {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Update ${updateStatus.info.tagName} ready",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Text(
                                text = "Tap to download and install",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.8f)
                            )
                        }
                        Button(
                            onClick = onInstallUpdate,
                            shape = CircleShape
                        ) {
                            Text("Update")
                        }
                    }
                    is UpdateStatus.Downloading -> {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Downloading ${updateStatus.info.tagName}… ${updateStatus.progressPercent}%",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Spacer(Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { updateStatus.progressPercent / 100f },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(CircleShape)
                            )
                        }
                    }
                    else -> Unit
                }
            }
        }
    }
}

@Composable
private fun AppUpdatesCard(
    settings: UserSettings,
    updateStatus: UpdateStatus,
    onToggleAutoCheck: (Boolean) -> Unit,
    onUpdateRepoSlug: (String) -> Unit,
    onCheckForUpdates: () -> Unit,
    onInstallUpdate: () -> Unit
) {
    var repoDraft by remember(settings.updateRepoSlug) {
        mutableStateOf(settings.updateRepoSlug)
    }
    var showRepoEditor by remember { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (showRepoEditor) 180f else 0f,
        label = "repo_chevron"
    )
    val isBusy = updateStatus is UpdateStatus.Checking || updateStatus is UpdateStatus.Downloading

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.SystemUpdate,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "App Updates • v${BuildConfig.VERSION_NAME}",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Auto-check GitHub Releases", fontWeight = FontWeight.Medium)
                    Text(
                        text = "Shows a 1-tap Update banner whenever a newer APK is published.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(10.dp))
                Switch(
                    checked = settings.autoCheckUpdates,
                    onCheckedChange = onToggleAutoCheck
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            )

            val updateSubtitle = when (updateStatus) {
                is UpdateStatus.Checking -> "Checking GitHub Releases…"
                is UpdateStatus.UpToDate -> "You're on the latest version (v${BuildConfig.VERSION_NAME})"
                is UpdateStatus.Available -> "Version ${updateStatus.info.tagName} ready — tap to install"
                is UpdateStatus.Downloading -> "Downloading ${updateStatus.info.tagName}… ${updateStatus.progressPercent}%"
                is UpdateStatus.Error -> updateStatus.message
                UpdateStatus.Idle -> "Tap to check for a newer release"
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !isBusy) {
                        if (updateStatus is UpdateStatus.Available) {
                            onInstallUpdate()
                        } else {
                            onCheckForUpdates()
                        }
                    }
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (updateStatus is UpdateStatus.Available) {
                                "Install ${updateStatus.info.tagName}"
                            } else {
                                "Check for updates"
                            },
                            fontWeight = FontWeight.SemiBold,
                            color = if (updateStatus is UpdateStatus.Available) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = updateSubtitle,
                            fontSize = 12.sp,
                            color = when (updateStatus) {
                                is UpdateStatus.Error -> MaterialTheme.colorScheme.error
                                is UpdateStatus.UpToDate -> WhatsAppGreen
                                is UpdateStatus.Available -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    when (updateStatus) {
                        is UpdateStatus.Checking -> CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp
                        )
                        is UpdateStatus.Available -> Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "Update",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                        else -> Icon(
                            imageVector = Icons.Rounded.SystemUpdate,
                            contentDescription = "Check for updates",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                if (updateStatus is UpdateStatus.Downloading) {
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { updateStatus.progressPercent / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CircleShape)
                    )
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showRepoEditor = !showRepoEditor }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("GitHub repository", fontWeight = FontWeight.Medium)
                    Text(
                        text = settings.updateRepoSlug.ifBlank { "Not configured" },
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (showRepoEditor) "Collapse" else "Expand",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.rotate(chevronRotation)
                )
            }

            AnimatedVisibility(visible = showRepoEditor) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = repoDraft,
                        onValueChange = { repoDraft = it },
                        label = { Text("GitHub repository (owner/repo)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    FilledTonalButton(
                        onClick = {
                            onUpdateRepoSlug(repoDraft)
                            showRepoEditor = false
                        },
                        shape = CircleShape
                    ) {
                        Text("Save repo")
                    }
                }
            }
        }
    }
}

@Composable
private fun TriggerCard(
    icon: ImageVector,
    title: String,
    badgeText: String,
    badgeActive: Boolean,
    description: String,
    actionLabel: String?,
    onAction: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = title,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    modifier = Modifier.weight(1f)
                )
                StatusBadge(text = badgeText, active = badgeActive)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = description,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (actionLabel != null) {
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = onAction,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(text: String, active: Boolean) {
    Surface(
        color = if (active) WhatsAppGreen.copy(alpha = 0.16f) else Color(0x22888888),
        shape = RoundedCornerShape(999.dp)
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (active) WhatsAppGreen else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}
