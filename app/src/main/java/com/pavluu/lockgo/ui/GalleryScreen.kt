// SPDX-License-Identifier: GPL-3.0-or-later
@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package com.pavluu.lockgo.ui

import android.graphics.Bitmap
import android.net.Uri
import android.util.Size
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material3.ToggleFloatingActionButtonDefaults.animateIcon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.pavluu.lockgo.R
import com.pavluu.lockgo.domain.GalleryMedia
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class TileSize(val label: Int, val min: Dp) {
    Small(R.string.thumbnail_small, 92.dp), Medium(R.string.thumbnail_medium, 124.dp), Large(R.string.thumbnail_large, 176.dp);

    fun next() = entries[(ordinal + 1) % entries.size]
}

@Composable
internal fun GalleryGrid(
    modifier: Modifier, scroll: LazyGridState, media: List<GalleryMedia>, size: TileSize, selected: Set<String>,
    select: (Set<String>) -> Unit, open: (List<Uri>) -> Unit, pick: () -> Unit,
) {
    val selecting = selected.isNotEmpty()
    val haptics = rememberHaptics()
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = size.min), modifier = modifier, state = scroll,
        contentPadding = pagePadding(extraBottom = 112.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item("header", span = { GridItemSpan(maxLineSpan) }) {
            if (media.isEmpty()) EmptyGallery(pick)
            else Text(stringResource(R.string.gallery_selection_hint),
                Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        itemsIndexed(media, key = { _, item -> item.uri }) { index, item ->
            val isSelected = item.uri in selected
            val toggle = { select(if (isSelected) selected - item.uri else selected + item.uri) }
            GalleryTile(
                item = item, position = index + 1, selecting = selecting, isSelected = isSelected,
                modifier = Modifier.animateItem(),
                onClick = {
                    if (selecting) { haptics.tick(); toggle() }
                    else open((media.drop(index) + media.take(index)).map { Uri.parse(it.uri) })
                },
                onLongClick = { haptics.longPress(); toggle() },
            )
        }
    }
}

@Composable
private fun EmptyGallery(pick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MorphBadge(MaterialShapes.Flower, 176.dp, colors.primaryContainer) {
            Icon(painterResource(R.drawable.symbol_photo_library), null, Modifier.size(64.dp), colors.onPrimaryContainer)
        }
        Text(stringResource(R.string.gallery_empty_title), style = MaterialTheme.typography.headlineSmallEmphasized, textAlign = TextAlign.Center)
        Text(stringResource(R.string.gallery_empty_detail),
            style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
        ActionButton(stringResource(R.string.gallery_choose_media), pick, icon = R.drawable.symbol_add)
        Text(stringResource(R.string.gallery_share_hint),
            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun GalleryMenu(
    expanded: Boolean, change: (Boolean) -> Unit, tileSize: TileSize, add: () -> Unit, openAll: () -> Unit, resize: () -> Unit,
) {
    val haptics = rememberHaptics()
    val menuLabel = stringResource(R.string.gallery_menu)
    val expandedLabel = stringResource(R.string.expanded)
    val collapsedLabel = stringResource(R.string.collapsed)
    FloatingActionButtonMenu(
        expanded = expanded,

        modifier = Modifier.offset(x = 16.dp, y = 16.dp),
        button = {
            ToggleFloatingActionButton(
                checked = expanded, onCheckedChange = { haptics.toggle(it); change(it) },
                modifier = Modifier.semantics {
                    contentDescription = menuLabel
                    stateDescription = if (expanded) expandedLabel else collapsedLabel
                },
            ) {
                val icon by remember { derivedStateOf { if (checkedProgress > 0.5f) R.drawable.symbol_close else R.drawable.symbol_add } }
                Icon(painterResource(icon), null, Modifier.animateIcon({ checkedProgress }))
            }
        },
    ) {
        FloatingActionButtonMenuItem(onClick = { haptics.press(); change(false); add() },
            icon = { Symbol(R.drawable.symbol_add) }, text = { Text(stringResource(R.string.gallery_add_media)) })
        FloatingActionButtonMenuItem(onClick = { haptics.press(); change(false); openAll() },
            icon = { Symbol(R.drawable.symbol_slideshow) }, text = { Text(stringResource(R.string.gallery_view_all)) })
        FloatingActionButtonMenuItem(onClick = { haptics.tick(); resize() },
            icon = { Symbol(R.drawable.symbol_grid_view) }, text = { Text(stringResource(R.string.thumbnail_size, stringResource(tileSize.label))) })
    }
}

@Composable
internal fun SelectionToolbar(count: Int, open: () -> Unit, remove: () -> Unit, cancel: () -> Unit) {
    HorizontalFloatingToolbar(
        expanded = true,
        colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
        floatingActionButton = {
            FloatingToolbarDefaults.VibrantFloatingActionButton(onClick = open) {
                Symbol(R.drawable.symbol_slideshow, stringResource(R.string.gallery_view_selection))
            }
        },
    ) {
        SymbolButton(R.drawable.symbol_close, stringResource(R.string.clear_selection), cancel)
        Text(stringResource(R.string.selected_count, count), Modifier.align(Alignment.CenterVertically).padding(horizontal = 8.dp),
            style = MaterialTheme.typography.titleMediumEmphasized)
        SymbolButton(R.drawable.symbol_delete, stringResource(R.string.gallery_remove), remove)
    }
}

@Composable
private fun GalleryTile(
    item: GalleryMedia, position: Int, selecting: Boolean, isSelected: Boolean,
    onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier = Modifier,
) {
    val uri = remember(item.uri) { Uri.parse(item.uri) }
    val video = item.mime.startsWith("video/")
    val label = if (video) stringResource(R.string.video_number, position) else stringResource(R.string.photo_number, position)
    val colors = MaterialTheme.colorScheme

    val corner by animateIntAsState(if (isSelected) 50 else 16, MaterialTheme.motionScheme.fastSpatialSpec(), label = "tile corner")
    val scale by animateFloatAsState(if (isSelected) 0.88f else 1f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "tile scale")
    Box(
        modifier.aspectRatio(1f).graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(corner.coerceIn(0, 50))).background(colors.surfaceContainerHighest)
            .combinedClickable(
                onClickLabel = if (selecting) stringResource(R.string.select) else stringResource(R.string.open),
                onLongClickLabel = stringResource(R.string.select), onClick = onClick, onLongClick = onLongClick,
            )
            .semantics { contentDescription = label; selected = isSelected },
        contentAlignment = Alignment.Center,
    ) {
        if (video) {
            val context = LocalContext.current
            val frame by produceState<Bitmap?>(null, uri) {
                value = withContext(Dispatchers.IO) {
                    runCatching { context.contentResolver.loadThumbnail(uri, Size(320, 320), null) }.getOrNull()
                }
            }
            frame?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            Surface(color = colors.secondaryContainer, shape = CircleShape) {
                Symbol(R.drawable.symbol_play_arrow, modifier = Modifier.padding(8.dp))
            }
        } else {
            var failed by remember(uri) { mutableStateOf(false) }
            if (failed) Symbol(R.drawable.symbol_photo_library)
            else AsyncImage(model = uri, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(), onError = { failed = true })
        }
        AnimatedVisibility(
            isSelected, Modifier.align(Alignment.Center),
            enter = scaleIn(MaterialTheme.motionScheme.fastSpatialSpec()) + fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
            exit = scaleOut(MaterialTheme.motionScheme.fastSpatialSpec()) + fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
        ) {
            Surface(Modifier.size(48.dp), shape = MaterialShapes.Cookie9Sided.toShape(), color = colors.primary,
                contentColor = colors.onPrimary) {
                Box(contentAlignment = Alignment.Center) { Symbol(R.drawable.symbol_check) }
            }
        }
    }
}
