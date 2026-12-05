// SPDX-License-Identifier: GPL-3.0-or-later
@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package com.pavluu.lockgo.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import com.pavluu.lockgo.R

internal val LocalPagePadding = compositionLocalOf { PaddingValues() }

@Composable
internal fun pagePadding(extraBottom: Dp = 24.dp, extraTop: Dp = 0.dp): PaddingValues {
    val inner = LocalPagePadding.current
    val direction = LocalLayoutDirection.current
    return PaddingValues(
        start = inner.calculateStartPadding(direction) + 16.dp,
        top = inner.calculateTopPadding() + 8.dp + extraTop,
        end = inner.calculateEndPadding(direction) + 16.dp,
        bottom = inner.calculateBottomPadding() + extraBottom,
    )
}

@Composable
internal fun Symbol(id: Int, description: String? = null, modifier: Modifier = Modifier) {
    Icon(painterResource(id), description, modifier.size(24.dp))
}

@Composable
internal fun ActionButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: Int? = null, tonal: Boolean = false,
    enabled: Boolean = true,
) {
    val haptics = rememberHaptics()
    val click = { haptics.press(); onClick() }
    val height = ButtonDefaults.MediumContainerHeight
    val shapes = ButtonDefaults.shapesFor(height)
    val padding = ButtonDefaults.contentPaddingFor(height, hasStartIcon = icon != null)
    val sized = modifier.fillMaxWidth().heightIn(min = height)
    val content: @Composable RowScope.() -> Unit = {
        if (icon != null) {
            Icon(painterResource(icon), null, Modifier.size(ButtonDefaults.iconSizeFor(height)))
            Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(height)))
        }
        Text(text, style = ButtonDefaults.textStyleFor(height))
    }
    if (tonal) FilledTonalButton(onClick = click, shapes = shapes, modifier = sized, enabled = enabled, contentPadding = padding, content = content)
    else Button(onClick = click, shapes = shapes, modifier = sized, enabled = enabled, contentPadding = padding, content = content)
}

@Composable
internal fun QuietButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, danger: Boolean = false) {
    val haptics = rememberHaptics()
    TextButton(
        onClick = { haptics.press(); onClick() }, shapes = ButtonDefaults.shapes(), modifier = modifier,
        colors = if (danger) ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
        else ButtonDefaults.textButtonColors(),
    ) { Text(text) }
}

@Composable
internal fun SymbolButton(icon: Int, description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val haptics = rememberHaptics()
    IconButton(onClick = { haptics.press(); onClick() }, shapes = IconButtonDefaults.shapes(), modifier = modifier) { Symbol(icon, description) }
}

@Composable
internal fun <T> ConnectedChoice(
    options: List<T>, selected: T, label: @Composable (T) -> String, select: (T) -> Unit, modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val toggleColors = toggleButtonColors()
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
        options.forEachIndexed { index, option ->
            ToggleButton(
                checked = option == selected,
                onCheckedChange = { if (option != selected) haptics.tick(); select(option) },
                modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
                colors = toggleColors,
                shapes = when (index) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
            ) { Text(label(option), maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center) }
        }
    }
}

@Composable
internal fun toggleButtonColors(
    checked: Color = MaterialTheme.colorScheme.primary, onChecked: Color = MaterialTheme.colorScheme.onPrimary,
): ToggleButtonColors = ToggleButtonDefaults.colors(
    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
    checkedContainerColor = checked, checkedContentColor = onChecked,
)

private class MorphShape(private val morph: Morph, private val progress: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = Path()
        morph.toPath(progress = progress, path = path)
        val matrix = Matrix()
        matrix.scale(size.width, size.height)
        path.transform(matrix)
        path.translate(size.center - path.getBounds().center)
        return Outline.Generic(path)
    }
}

@Composable
internal fun MorphButton(
    polygon: RoundedPolygon, size: Dp, container: Color, content: Color, description: String, onClick: () -> Unit,
    modifier: Modifier = Modifier, body: @Composable BoxScope.() -> Unit,
) {
    var from by remember { mutableStateOf(polygon) }
    var to by remember { mutableStateOf(polygon) }
    val progress = remember { Animatable(1f) }
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    LaunchedEffect(polygon) {
        if (polygon != to) {
            progress.snapTo(0f)
            from = to
            to = polygon
        }
        progress.animateTo(1f, spatial)
    }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 0.92f else 1f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "press")
    val color by animateColorAsState(container, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "button color")
    val morph = remember(from, to) { Morph(from, to) }
    Surface(
        onClick = onClick, shape = MorphShape(morph, progress.value), color = color, contentColor = content,
        interactionSource = interaction,
        modifier = modifier.size(size).graphicsLayer { scaleX = press; scaleY = press }
            .semantics { contentDescription = description },
    ) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center, content = body) }
}

@Composable
internal fun MorphBadge(
    polygon: RoundedPolygon, size: Dp, color: Color, modifier: Modifier = Modifier, spinning: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    var from by remember { mutableStateOf(polygon) }
    var to by remember { mutableStateOf(polygon) }
    val progress = remember { Animatable(1f) }
    val enter = remember { Animatable(0.6f) }
    val spatial = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    LaunchedEffect(Unit) { enter.animateTo(1f, spatial) }
    LaunchedEffect(polygon) {
        if (polygon != to) {
            progress.snapTo(0f)
            from = to
            to = polygon
        }
        progress.animateTo(1f, spatial)
    }
    val morph = remember(from, to) { Morph(from, to) }
    Box(modifier.size(size).graphicsLayer { scaleX = enter.value; scaleY = enter.value }, contentAlignment = Alignment.Center) {
        val angle = if (spinning) {
            val spin = rememberInfiniteTransition(label = "badge")
            spin.animateFloat(0f, 360f, infiniteRepeatable(tween(18_000, easing = LinearEasing)), label = "angle")
        } else null
        Spacer(Modifier.matchParentSize().drawWithCache {
            val path = Path()
            val matrix = Matrix()
            onDrawBehind {
                morph.toPath(progress = progress.value, path = path)
                matrix.reset()
                matrix.scale(this.size.width, this.size.height)
                path.transform(matrix)
                path.translate(this.size.center - path.getBounds().center)
                rotate(angle?.value ?: 0f) { drawPath(path, color) }
            }
        })
        content()
    }
}

@Composable
internal fun LockGoSheet(title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val state = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
    ModalBottomSheet(onDismissRequest = close, sheetState = state, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(
            Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(bottom = 24.dp).semantics { paneTitle = title },
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, Modifier.padding(horizontal = 8.dp).semantics { heading() },
                style = MaterialTheme.typography.headlineSmallEmphasized)
            content()
        }
    }
}

@Composable
internal fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp).semantics { heading() },
        style = MaterialTheme.typography.titleSmallEmphasized, color = MaterialTheme.colorScheme.primary)
}

@Composable
internal fun SegmentedGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap), content = content)
}

@Composable
internal fun InfoItem(
    index: Int, count: Int, icon: Int, title: String, detail: String? = null,
    onClick: (() -> Unit)? = null, colors: ListItemColors = ListItemDefaults.segmentedColors(),
    trailing: (@Composable () -> Unit)? = if (onClick == null) null else ({ Symbol(R.drawable.symbol_chevron_right) }),
) {
    val haptics = rememberHaptics()
    val shapes = ListItemDefaults.segmentedShapes(index, count)
    val leading: @Composable () -> Unit = { Symbol(icon) }
    val supporting: (@Composable () -> Unit)? = detail?.let { { Text(it) } }
    if (onClick != null) SegmentedListItem(onClick = { haptics.press(); onClick() }, shapes = shapes, colors = colors,
        leadingContent = leading, supportingContent = supporting, trailingContent = trailing) { Text(title) }
    else SegmentedListItem(shapes = shapes, colors = colors,
        leadingContent = leading, supportingContent = supporting, trailingContent = trailing) { Text(title) }
}

@Composable
internal fun SwitchItem(
    index: Int, count: Int, title: String, on: Boolean, change: (Boolean) -> Unit,
    icon: Int? = null, detail: String? = null, enabled: Boolean = true,
) {
    val haptics = rememberHaptics()
    SegmentedListItem(
        checked = on, onCheckedChange = { haptics.toggle(it); change(it) }, shapes = ListItemDefaults.segmentedShapes(index, count),
        enabled = enabled, colors = ListItemDefaults.segmentedColors(),
        leadingContent = icon?.let { { Symbol(it) } },
        supportingContent = detail?.let { { Text(it) } },
        trailingContent = { LockSwitch(on, enabled) },
    ) { Text(title) }
}

@Composable
internal fun LockSwitch(on: Boolean, enabled: Boolean = true) {
    Switch(
        checked = on, onCheckedChange = null, enabled = enabled,
        thumbContent = {
            Icon(painterResource(if (on) R.drawable.symbol_check else R.drawable.symbol_close), null,
                Modifier.size(SwitchDefaults.IconSize))
        },
    )
}
