// SPDX-License-Identifier: GPL-3.0-or-later
@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package com.pavluu.lockgo.ui

import android.app.ActivityManager
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.shape.CircleShape
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.WindowManager
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.IntentCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import com.pavluu.lockgo.LocalizedActivity
import com.pavluu.lockgo.R
import com.pavluu.lockgo.lockGo
import com.pavluu.lockgo.shield.BiometricAuthManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class ViewerItem(val uri: Uri, val mime: String)

class ViewerActivity : LocalizedActivity() {
    private var media by mutableStateOf<List<ViewerItem>?>(null)
    private var covered by mutableStateOf(false)
    private var error by mutableStateOf("")
    private var confirmedExit = false
    private var offerPin by mutableStateOf(false)
    private var pinned by mutableStateOf(false)
    private lateinit var auth: BiometricAuthManager
    private val manager get() = getSystemService(ActivityManager::class.java)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lockGoEdgeToEdge()
        if (!debuggable()) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        auth = BiometricAuthManager(this)
        covered = savedInstanceState?.getBoolean("covered") ?: false
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (media.isNullOrEmpty()) finish() else exit()
            }
        })
        setContent {
            DeviceLockGoTheme(this) {
                val items = media
                Surface(Modifier.fillMaxSize()) {
                    when {
                        items == null -> Box(contentAlignment = Alignment.Center) { ContainedLoadingIndicator() }
                        items.isEmpty() -> StatusScreen(getString(R.string.lockgo_gallery), error, getString(R.string.back), ::finish)
                        covered -> StatusScreen(getString(R.string.media_hidden), error.ifBlank { getString(R.string.verify_to_view_selection) },
                            getString(R.string.verify_and_show), ::unlock)
                        else -> Viewer(items, pinned, offerPin, error, ::exit, ::pin)
                    }
                }
            }
        }
        lifecycleScope.launch {
            if (!BiometricAuthManager.available(this@ViewerActivity)) {
                error = getString(R.string.viewer_needs_screen_lock)
                media = emptyList()
                return@launch
            }
            val candidates = extractUris(intent)
            val usable = withContext(Dispatchers.IO) { candidates.mapNotNull(::readItem) }
            offerPin = try {
                lockGo.settings.current().settings.pinViewer
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                false
            }
            if (usable.isEmpty()) error = getString(R.string.no_readable_media)
            else if (usable.size < candidates.size) error = getString(R.string.some_media_unavailable)
            media = usable
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        val wasPinned = pinned
        pinned = manager.lockTaskModeState == ActivityManager.LOCK_TASK_MODE_PINNED
        if (wasPinned && !pinned && !confirmedExit) covered = true
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && !confirmedExit && !media.isNullOrEmpty()) covered = true
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("covered", covered || !media.isNullOrEmpty())
        super.onSaveInstanceState(outState)
    }

    private fun unlock() {
        auth.authenticate(getString(R.string.authenticate_to_view)) { ok, message ->
            if (isFinishing || isDestroyed) return@authenticate
            if (ok) { covered = false; error = "" }
            else error = message.orEmpty()
        }
    }

    private fun exit() {
        auth.authenticate(getString(R.string.authenticate_to_exit_viewer)) { ok, message ->
            if (isFinishing || isDestroyed) return@authenticate
            if (!ok) {
                error = message.orEmpty()
                return@authenticate
            }
            confirmedExit = true
            if (manager.lockTaskModeState == ActivityManager.LOCK_TASK_MODE_PINNED) {
                if (runCatching { stopLockTask() }.isFailure) {
                    confirmedExit = false
                    covered = true
                    error = getString(R.string.unpin_with_system_gesture)
                    return@authenticate
                }
            }
            finishAndRemoveTask()
        }
    }

    private fun pin() {
        if (manager.lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE) return
        runCatching { startLockTask() }.onFailure { error = getString(R.string.pinning_failed) }
    }

    private fun readItem(uri: Uri): ViewerItem? = runCatching {
        if (uri.scheme != "content" || uri.authority.isNullOrBlank() ||
            checkUriPermission(uri, android.os.Process.myPid(), android.os.Process.myUid(),
                Intent.FLAG_GRANT_READ_URI_PERMISSION) != PackageManager.PERMISSION_GRANTED) return null
        val mime = contentResolver.getType(uri)?.lowercase() ?: return null
        if (!mime.startsWith("image/") && !mime.startsWith("video/")) return null
        contentResolver.openAssetFileDescriptor(uri, "r")?.use { ViewerItem(uri, mime) }
    }.getOrNull()

    private fun extractUris(intent: Intent): List<Uri> {
        val uris = linkedSetOf<Uri>()
        runCatching {
            when (intent.action) {
                Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let(uris::add)
                Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    ?.take(MAX_MEDIA)?.let(uris::addAll)
                else -> return emptyList()
            }
            intent.clipData?.let { clip ->
                for (index in 0 until minOf(clip.itemCount, MAX_MEDIA)) clip.getItemAt(index).uri?.let(uris::add)
            }
        }
        return uris.take(MAX_MEDIA)
    }

    companion object {
        private const val MAX_MEDIA = 30

        fun intentFor(context: Context, uris: List<Uri>): Intent =
            Intent(context, ViewerActivity::class.java).setAction(Intent.ACTION_SEND_MULTIPLE)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris.take(MAX_MEDIA)))
                .apply {
                    if (uris.isNotEmpty()) {
                        clipData = ClipData.newRawUri("LockGo", uris.first()).apply {
                            uris.drop(1).take(MAX_MEDIA - 1).forEach { addItem(ClipData.Item(it)) }
                        }
                    }
                }
    }
}

@Composable
private fun Viewer(items: List<ViewerItem>, pinned: Boolean, autoPin: Boolean, message: String, exit: () -> Unit, pin: () -> Unit) {
    val pager = rememberPagerState(pageCount = { items.size })
    val colors = MaterialTheme.colorScheme
    val haptics = rememberHaptics()
    val insets = WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout)
    var zoomed by remember { mutableStateOf(false) }
    LaunchedEffect(pager.currentPage) { zoomed = false }
    // The "pin while viewing" setting asks Android for pinning right away.
    LaunchedEffect(autoPin) { if (autoPin && !pinned) pin() }
    // Controls sit above and below the media, never on top of it.
    Column(Modifier.fillMaxSize().background(colors.surfaceContainerLowest).windowInsetsPadding(insets)) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            FilledTonalIconButton(
                onClick = { haptics.press(); exit() }, shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.align(Alignment.CenterStart).size(48.dp),
            ) { Symbol(R.drawable.symbol_close, stringResource(R.string.verify_to_close_gallery)) }
            Surface(Modifier.align(Alignment.Center), shape = CircleShape, color = colors.surfaceContainerHigh) {
                Text(stringResource(R.string.gallery_page_number, pager.currentPage + 1, items.size),
                    Modifier.padding(horizontal = 20.dp, vertical = 10.dp), style = MaterialTheme.typography.titleMediumEmphasized)
            }
        }
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), pageSpacing = 12.dp,
            userScrollEnabled = !zoomed, key = { items[it].uri.toString() }) { page ->
            val item = items[page]
            val active = page == pager.settledPage
            if (item.mime.startsWith("video/") && !active) Box(Modifier.fillMaxSize())
            else ZoomableMedia(item, page + 1) { if (page == pager.currentPage) zoomed = it }
        }
        if (message.isNotBlank()) Text(message, Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
            style = MaterialTheme.typography.bodyMedium, color = colors.error, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun ZoomableMedia(item: ViewerItem, number: Int, onZoom: (Boolean) -> Unit) {
    var scale by remember(item.uri) { mutableFloatStateOf(1f) }
    var offset by remember(item.uri) { mutableStateOf(Offset.Zero) }
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var failed by remember(item.uri) { mutableStateOf(false) }
    val reportZoom by rememberUpdatedState(onZoom)
    val video = item.mime.startsWith("video/")
    Box(Modifier.fillMaxSize().clipToBounds().onSizeChanged { viewport = it }
        .pointerInput(item.uri) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val pressed = event.changes.count { it.pressed && it.previousPressed }
                    val pan = event.calculatePan()
                    val zoom = event.calculateZoom()
                    if (pressed >= 2 || (scale > 1f && pan != Offset.Zero)) {
                        val old = scale
                        val next = (old * zoom).coerceIn(1f, 5f)
                        val center = Offset(viewport.width / 2f, viewport.height / 2f)
                        val relative = event.calculateCentroid(useCurrent = false) - center
                        val nextOffset = relative - (relative - offset) * (next / old) + pan
                        val boundX = viewport.width * (next - 1) / 2f
                        val boundY = viewport.height * (next - 1) / 2f
                        offset = Offset(nextOffset.x.coerceIn(-boundX, boundX), nextOffset.y.coerceIn(-boundY, boundY))
                        scale = next
                        reportZoom(next > 1f)
                        event.changes.filter { it.positionChanged() }.forEach { it.consume() }
                    }
                } while (event.changes.any { it.pressed })
            }
        }, contentAlignment = Alignment.Center) {
        val transform = Modifier.fillMaxSize().graphicsLayer(scaleX = scale, scaleY = scale,
            translationX = offset.x, translationY = offset.y)
        if (video) Video(item, Modifier.fillMaxSize(), transform)
        else if (failed) Text(stringResource(R.string.photo_load_failed))
        else AsyncImage(model = item.uri, contentDescription = stringResource(R.string.photo_number, number),
            modifier = transform, contentScale = ContentScale.Fit, onError = { failed = true })
        if (scale > 1f) {
            FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = {
                scale = 1f
                offset = Offset.Zero
                reportZoom(false)
            }, modifier = Modifier.align(Alignment.TopEnd).padding(12.dp)) { Text(stringResource(R.string.original_size)) }
        }
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun Video(item: ViewerItem, modifier: Modifier, transform: Modifier) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val shutterColor = colors.surfaceContainerLowest.toArgb()
    var error by remember(item.uri) { mutableStateOf(false) }
    var playing by remember(item.uri) { mutableStateOf(false) }
    var position by remember(item.uri) { mutableFloatStateOf(0f) }
    var length by remember(item.uri) { mutableFloatStateOf(0f) }
    var seeking by remember(item.uri) { mutableStateOf(false) }
    val player = remember(item.uri) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.Builder().setUri(item.uri).setMimeType(item.mime).build())
            prepare()
        }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(errorValue: PlaybackException) { error = true }
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                playing = playWhenReady && player.playbackState != Player.STATE_ENDED
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                playing = player.playWhenReady && playbackState != Player.STATE_ENDED
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener); player.release() }
    }
    LaunchedEffect(player) {
        while (true) {
            length = player.duration.coerceAtLeast(0).toFloat()
            if (!seeking) position = player.currentPosition.toFloat().coerceIn(0f, length)
            delay(300)
        }
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        if (error) Text(stringResource(R.string.video_playback_failed))
        else {
            Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                AndroidView(
                    factory = { LayoutInflater.from(it).inflate(R.layout.player, null) as PlayerView },
                    update = {
                        it.setShutterBackgroundColor(shutterColor)
                        it.player = player
                    },
                    onRelease = { it.player = null },
                    modifier = Modifier.background(colors.surfaceContainerLowest).then(transform),
                )
            }
            val range = length.coerceAtLeast(1f)

            val slider = remember(item.uri, range) { SliderState(value = position.coerceIn(0f, range), trackRange = 0f..range) }
            LaunchedEffect(slider, position) { if (!seeking) slider.value = position.coerceIn(0f, range) }
            Surface(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp),
                shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainerHigh) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FilledIconButton(shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(56.dp), onClick = {
                        if (playing) player.pause()
                        else {
                            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
                            player.play()
                        }
                    }) {
                        Symbol(if (playing) R.drawable.symbol_pause else R.drawable.symbol_play_arrow,
                            if (playing) stringResource(R.string.pause) else stringResource(R.string.play))
                    }
                    Slider(
                        state = slider,
                        onValueChange = { slider.value = it; position = it; seeking = true },
                        onValueChangeFinished = { player.seekTo(slider.value.toLong()); seeking = false },
                        enabled = length > 0,
                        modifier = Modifier.weight(1f),
                    )
                    Text(clock(position) + " / " + clock(length), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

private fun clock(millis: Float): String {
    val seconds = millis.toLong() / 1000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}
