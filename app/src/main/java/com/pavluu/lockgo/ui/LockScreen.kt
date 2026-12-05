// SPDX-License-Identifier: GPL-3.0-or-later
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.pavluu.lockgo.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pavluu.lockgo.R

internal fun Drawable.toImageBitmap(px: Int = 192): ImageBitmap {
    val bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    setBounds(0, 0, px, px)
    draw(Canvas(bitmap))
    return bitmap.asImageBitmap()
}

@Composable
fun StatusScreen(
    title: String, description: String, action: String, perform: () -> Unit,
    appIcon: ImageBitmap? = null,
) {
    val colors = MaterialTheme.colorScheme

    var shape by remember { mutableStateOf(MaterialShapes.Circle) }
    LaunchedEffect(Unit) { shape = MaterialShapes.Cookie9Sided }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.safeDrawingPadding().padding(24.dp).widthIn(max = 420.dp).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(224.dp), contentAlignment = Alignment.Center) {
                MorphBadge(shape, 208.dp, colors.primaryContainer, spinning = true) {
                    Icon(painterResource(R.drawable.symbol_lock), null, Modifier.size(80.dp), colors.onPrimaryContainer)
                }
                if (appIcon != null) Surface(
                    Modifier.align(Alignment.BottomEnd).size(76.dp),
                    shape = MaterialTheme.shapes.largeIncreased, color = colors.surfaceContainerHighest, shadowElevation = 6.dp,
                ) { Image(appIcon, null, Modifier.fillMaxSize().padding(12.dp)) }
            }
            Spacer(Modifier.height(8.dp))
            Text(title, style = MaterialTheme.typography.headlineMediumEmphasized, textAlign = TextAlign.Center)
            Text(description, style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            ActionButton(action, perform, tonal = true)
        }
    }
}
