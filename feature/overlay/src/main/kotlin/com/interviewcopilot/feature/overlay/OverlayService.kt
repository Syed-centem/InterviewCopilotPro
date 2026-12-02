package com.interviewcopilot.feature.overlay

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.interviewcopilot.core.audio.CopilotCommand
import com.interviewcopilot.core.audio.SessionBus
import com.interviewcopilot.core.database.repository.UserPreferencesRepository
import com.interviewcopilot.core.model.AiAnswerState
import com.interviewcopilot.core.model.UserPreferences
import com.interviewcopilot.core.ui.RichAnswerBody
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt

@AndroidEntryPoint
class OverlayService : Service() {

    @Inject lateinit var sessionBus: SessionBus
    @Inject lateinit var prefsRepository: UserPreferencesRepository

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var windowManager: WindowManager? = null
    private var overlayView: ComposeView? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        windowManager = getSystemService(WindowManager::class.java)
        attachOverlayWindow()
        sessionBus.setOverlayVisible(true)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_HIDE) {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun attachOverlayWindow() {
        val density = resources.displayMetrics.density
        val initialWidth = (330 * density).roundToInt()
        val initialHeight = (300 * density).roundToInt()

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (24 * density).roundToInt()
            y = (110 * density).roundToInt()
        }
        layoutParams = params

        val owner = OverlayLifecycleOwner().apply { onCreate() }
        lifecycleOwner = owner

        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                OverlayRootContent(
                    initialWidthDp = 330f,
                    initialHeightDp = 300f,
                    onMoveBy = { dx, dy ->
                        params.x += dx.roundToInt()
                        params.y += dy.roundToInt()
                        runCatching { windowManager?.updateViewLayout(this, params) }
                    },
                    onOpenCameraSnap = {
                        val snapIntent = Intent(this@OverlayService, BubbleSnapActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        startActivity(snapIntent)
                    },
                    onCloseOverlay = {
                        sessionBus.setOverlayVisible(false)
                        stopSelf()
                    }
                )
            }
        }
        overlayView = view
        windowManager?.addView(view, params)
    }

    @Composable
    private fun OverlayRootContent(
        initialWidthDp: Float,
        initialHeightDp: Float,
        onMoveBy: (Float, Float) -> Unit,
        onOpenCameraSnap: () -> Unit,
        onCloseOverlay: () -> Unit
    ) {
        val aiState by sessionBus.aiAnswerState.collectAsState()
        val captureState by sessionBus.captureState.collectAsState()
        val partialTurn by sessionBus.livePartialTurn.collectAsState()
        val panicHidden by sessionBus.overlayPanicHidden.collectAsState()
        val prefs by prefsRepository.preferences.collectAsState(initial = UserPreferences())

        var expanded by remember { mutableStateOf(true) }
        var cardWidthDp by remember { mutableFloatStateOf(initialWidthDp) }
        var cardHeightDp by remember { mutableFloatStateOf(initialHeightDp) }
        var overlayFontSp by remember { mutableFloatStateOf(14f) }

        if (panicHidden) {
            // Minimal edge stealth restore dot
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .alpha(0.35f)
                    .clip(CircleShape)
                    .background(Color(0xFF0F172A))
                    .border(1.dp, Color(0xFF34D399), CircleShape)
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            onMoveBy(dragAmount.x, dragAmount.y)
                        }
                    }
            ) {
                IconButton(
                    onClick = { sessionBus.setOverlayPanicHidden(false) },
                    modifier = Modifier.fillMaxSize()
                ) {}
            }
            return
        }

        if (!expanded) {
            // Compact Draggable Floating Bubble
            Surface(
                shape = CircleShape,
                color = Color(0xFF050505),
                modifier = Modifier
                    .alpha(prefs.overlayOpacity)
                    .border(1.5.dp, Color(0xFF34D399), CircleShape)
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            onMoveBy(dragAmount.x, dragAmount.y)
                        }
                    }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(if (captureState.isCapturing) Color(0xFF34D399) else Color(0xFF64748B))
                    )
                    IconButton(onClick = { sessionBus.sendCommand(CopilotCommand.ForceAnswer) }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Bolt, contentDescription = "Force", tint = Color(0xFF34D399), modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onOpenCameraSnap, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.CameraAlt, contentDescription = "Snap", tint = Color(0xFFF59E0B), modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = { expanded = true }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.OpenInFull, contentDescription = "Expand", tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                    IconButton(onClick = { sessionBus.setOverlayPanicHidden(true) }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.VisibilityOff, contentDescription = "Panic Hide", tint = Color(0xFF94A3B8), modifier = Modifier.size(16.dp))
                    }
                }
            }
            return
        }

        // Expanded Resizable Translucent Teleprompter Card
        Surface(
            modifier = Modifier
                .width(cardWidthDp.dp)
                .height(cardHeightDp.dp)
                .alpha(prefs.overlayOpacity)
                .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(16.dp)),
            shape = RoundedCornerShape(16.dp),
            color = Color(0xF0000000)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Drag Handle + Action Controls
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(Unit) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                onMoveBy(dragAmount.x, dragAmount.y)
                            }
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (captureState.isCapturing) Color(0xFF34D399) else Color(0xFF64748B))
                        )
                        Text(
                            text = "Copilot Overlay",
                            color = Color(0xFF94A3B8),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        IconButton(onClick = { sessionBus.sendCommand(CopilotCommand.ForceAnswer) }, modifier = Modifier.size(26.dp)) {
                            Icon(Icons.Default.Bolt, contentDescription = "Force", tint = Color(0xFF34D399), modifier = Modifier.size(16.dp))
                        }
                        IconButton(onClick = { sessionBus.sendCommand(CopilotCommand.FollowUpElaborate) }, modifier = Modifier.size(26.dp)) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = "Follow-Up", tint = Color(0xFF38BDF8), modifier = Modifier.size(15.dp))
                        }
                        IconButton(onClick = onOpenCameraSnap, modifier = Modifier.size(26.dp)) {
                            Icon(Icons.Default.CameraAlt, contentDescription = "Snap", tint = Color(0xFFF59E0B), modifier = Modifier.size(16.dp))
                        }
                        IconButton(onClick = { sessionBus.setOverlayPanicHidden(true) }, modifier = Modifier.size(26.dp)) {
                            Icon(Icons.Default.VisibilityOff, contentDescription = "Panic Hide", tint = Color(0xFFF87171), modifier = Modifier.size(16.dp))
                        }
                        IconButton(onClick = { expanded = false }, modifier = Modifier.size(26.dp)) {
                            Icon(Icons.Default.ZoomOutMap, contentDescription = "Collapse", tint = Color.White, modifier = Modifier.size(15.dp))
                        }
                        IconButton(onClick = onCloseOverlay, modifier = Modifier.size(26.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = Color(0xFF94A3B8), modifier = Modifier.size(15.dp))
                        }
                    }
                }

                if (partialTurn != null) {
                    Text(
                        text = partialTurn?.text.orEmpty(),
                        color = Color(0xFF38BDF8),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Live Anchor Bullets + Answer Stream
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    when (val state = aiState) {
                        is AiAnswerState.Streaming -> {
                            state.anchors.forEach { a ->
                                Text("• $a", color = Color(0xFF6EE7B7), fontSize = (overlayFontSp - 1f).coerceAtLeast(11f).sp, fontWeight = FontWeight.Bold)
                            }
                            RichAnswerBody(
                                text = state.body,
                                fontSizeSp = overlayFontSp,
                                showCodeCopyButton = false
                            )
                        }
                        is AiAnswerState.Complete -> {
                            state.anchors.forEach { a ->
                                Text("• $a", color = Color(0xFF6EE7B7), fontSize = (overlayFontSp - 1f).coerceAtLeast(11f).sp, fontWeight = FontWeight.Bold)
                            }
                            RichAnswerBody(
                                text = state.body,
                                fontSizeSp = overlayFontSp,
                                showCodeCopyButton = false
                            )
                        }
                        is AiAnswerState.Error -> {
                            Text(state.message, color = Color(0xFFF87171), fontSize = 12.sp)
                        }
                        is AiAnswerState.Suppressed -> {
                            Text("Quiet Mode (${state.reason})", color = Color(0xFF71717A), fontSize = 12.sp)
                        }
                        else -> {
                            Text(
                                text = "Listening over meeting… Tap ⚡ to force answer or 📷 to snap screen/whiteboard.",
                                color = Color(0xFF94A3B8),
                                fontSize = 12.sp
                            )
                        }
                    }
                }

                // Opacity Slider + Corner Resize Handle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Opacity", color = Color(0xFF94A3B8), fontSize = 10.sp)
                    Slider(
                        value = prefs.overlayOpacity,
                        onValueChange = { value ->
                            serviceScope.launch { prefsRepository.setOverlayOpacity(value) }
                        },
                        valueRange = 0.25f..1.0f,
                        modifier = Modifier
                            .weight(1f)
                            .height(24.dp)
                            .padding(horizontal = 8.dp),
                        colors = SliderDefaults.colors(
                            thumbColor = Color(0xFF38BDF8),
                            activeTrackColor = Color(0xFF38BDF8)
                        )
                    )
                    IconButton(onClick = { overlayFontSp = (overlayFontSp - 1f).coerceAtLeast(11f) }, modifier = Modifier.size(22.dp)) {
                        Text("A-", color = Color(0xFF94A3B8), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                    IconButton(onClick = { overlayFontSp = (overlayFontSp + 1f).coerceAtMost(22f) }, modifier = Modifier.size(22.dp)) {
                        Text("A+", color = Color(0xFF34D399), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(4.dp))
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF1E293B))
                            .pointerInput(Unit) {
                                val density = resources.displayMetrics.density
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    cardWidthDp = (cardWidthDp + dragAmount.x / density).coerceIn(220f, 440f)
                                    cardHeightDp = (cardHeightDp + dragAmount.y / density).coerceIn(180f, 560f)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("↘", color = Color(0xFF38BDF8), fontSize = 12.sp)
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        sessionBus.setOverlayVisible(false)
        overlayView?.let { runCatching { windowManager?.removeView(it) } }
        overlayView = null
        lifecycleOwner?.onDestroy()
        lifecycleOwner = null
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_SHOW = "com.interviewcopilot.overlay.SHOW"
        const val ACTION_HIDE = "com.interviewcopilot.overlay.HIDE"

        fun showIntent(context: Context): Intent =
            Intent(context, OverlayService::class.java).apply { action = ACTION_SHOW }

        fun hideIntent(context: Context): Intent =
            Intent(context, OverlayService::class.java).apply { action = ACTION_HIDE }
    }
}
