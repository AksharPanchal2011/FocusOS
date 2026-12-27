@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.focusos.app.launcher

import android.app.ActivityOptions
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings as AS
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.focusos.app.MainActivity
import com.focusos.app.block.Blocker
import com.focusos.app.block.Session
import com.focusos.app.data.*
import com.focusos.app.ui.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/** FocusOS as the home screen. Optional: Settings › Home screen switches back to Realme's launcher. */
class LauncherActivity : ComponentActivity() {
    private val home = mutableIntStateOf(0)
    private val unlockArmed = mutableStateOf(false)
    private val unlockTick = mutableIntStateOf(0)

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> unlockArmed.value = true
                Intent.ACTION_USER_PRESENT -> {
                    unlockArmed.value = false
                    unlockTick.intValue++
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = false
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        runCatching { ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED) }
        setContent { LauncherRoot(home.intValue, unlockArmed.value, unlockTick.intValue) }
    }

    override fun onResume() {
        super.onResume()
        if (unlockArmed.value) {
            unlockArmed.value = false
            unlockTick.intValue++
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(screenReceiver) }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); home.intValue++ }   // home pressed: close drawer
}

private val GlassFill = Color(0x59101A3A)
private val GlassLine = Color(0x40FFFFFF)
private val TextHi = Color(0xFFF4F6FF)
private val TextLo = Color(0xB3E3E8F7)
private val IosBlue = Color(0xFF0A84FF)

fun Modifier.glass(r: Dp = 24.dp) = this.clip(RoundedCornerShape(r)).background(GlassFill).border(1.dp, GlassLine, RoundedCornerShape(r))

private enum class DragSource { DRAWER, DOCK, HOME, EXTRA_PAGE }

private data class DragItem(
    val app: AppEntry,
    val source: DragSource,
    val sourceExtraIndex: Int = -1,
)

private data class DragPayload(
    val items: List<DragItem>,
    val pos: Offset,
    val startPos: Offset,
    val moved: Boolean = false,
) {
    val primary: DragItem get() = items.first()
}

private data class LaunchAnim(
    val app: AppEntry,
    val origin: Rect,
)

private data class AppLibraryCategory(
    val title: String,
    val apps: List<AppEntry>,
)

/** Damped harmonic spring response (0 -> 1 with gentle iOS-style overshoot). */
private fun springResponse(t: Float, zeta: Float = 0.75f, omega: Float = 17.0f): Float {
    if (t <= 0f) return 0f
    val wd = omega * sqrt((1f - zeta * zeta).coerceAtLeast(0.01f))
    val decay = exp(-zeta * omega * t)
    return 1f - decay * (cos(wd * t) + (zeta * omega / wd) * sin(wd * t))
}

/** True continuous superellipse |x|^n + |y|^n = 1 (zero flat-to-arc seam). */
private fun superellipseShape(n: Float): Shape {
    val exp = (2.0 / n.coerceIn(1.8f, 32f)).toDouble()
    return GenericShape { size, _ ->
        val rx = size.width * 0.5f
        val ry = size.height * 0.5f
        val steps = 72
        for (i in 0..steps) {
            val theta = (2.0 * PI * i) / steps
            val ct = cos(theta)
            val st = sin(theta)
            val x = rx + rx * sign(ct).toFloat() * abs(ct).coerceAtLeast(1e-6).pow(exp).toFloat()
            val y = ry + ry * sign(st).toFloat() * abs(st).coerceAtLeast(1e-6).pow(exp).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
}

/**
 * Hardware-accelerated 3D radial fly-in modifier for each home screen widget & icon on device unlock.
 * Never blocks touch events so icons stay tappable even during the final settle frames.
 */
private fun Modifier.unlockFly(
    unlockTimeSec: Float,
    armed: Boolean,
    dxNorm: Float,
    dyNorm: Float,
    radialBoost: Float,
    extraDyPx: Float = 0f,
    delaySec: Float = 0f,
    omega: Float = 17.2f,
    zeta: Float = 0.74f,
): Modifier {
    if (!armed && unlockTimeSec >= 0.56f) return this
    val et = if (armed) 0f else (unlockTimeSec - delaySec).coerceAtLeast(0f)
    val p = if (armed || et <= 0f) 0f else springResponse(et, zeta = zeta, omega = omega)
    val rem = 1f - p
    val alpha = if (armed) 0f else (et / 0.085f).coerceIn(0f, 1f)
    val sc = (1f + (0.34f * radialBoost + 0.10f) * rem).coerceIn(0.65f, 1.75f)
    val tx = dxNorm * 240f * radialBoost * rem
    val ty = (dyNorm * 160f * radialBoost + extraDyPx) * rem
    val rotY = (-dxNorm * 16f * rem).coerceIn(-22f, 22f)
    val rotX = (dyNorm * 14f * rem).coerceIn(-20f, 20f)
    return this.graphicsLayer {
        translationX = tx
        translationY = ty
        scaleX = sc
        scaleY = sc
        rotationX = rotX
        rotationY = rotY
        cameraDistance = 12f * density
        this.alpha = alpha
    }
}

@Composable
fun LauncherRoot(homeTick: Int, unlockArmed: Boolean = false, unlockTick: Int = 0) {
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val d by Store.state.collectAsState()
    var apps by remember { mutableStateOf<List<AppEntry>>(emptyList()) }
    var drawer by remember { mutableStateOf(false) }
    var jiggleMode by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<AppEntry?>(null) }
    var wpMenu by remember { mutableStateOf(false) }
    var pickForPage by remember { mutableStateOf<Int?>(null) }
    var drag by remember { mutableStateOf<DragPayload?>(null) }
    var launching by remember { mutableStateOf<LaunchAnim?>(null) }
    val launchTime = remember { Animatable(0f) }
    val unlockTime = remember { Animatable(0.60f) }
    var now by remember { mutableStateOf(LocalTime.now()) }
    val scope = rememberCoroutineScope()
    val extraPages = d.settings.extraPages
    val totalPages = 1 + extraPages.size
    val pagerState = rememberPagerState(initialPage = 0) { totalPages }

    // Trigger 3D radial spring fly-in on device unlock (and cleanly on first open)
    LaunchedEffect(unlockTick) {
        unlockTime.snapTo(0f)
        unlockTime.animateTo(0.60f, tween(durationMillis = 560, easing = LinearEasing))
    }

    // Reset launch overlay cleanly whenever returning to FocusOS
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, ev ->
            if (ev == Lifecycle.Event.ON_RESUME && launching != null) {
                scope.launch {
                    launchTime.animateTo(0f, tween(170, easing = FastOutSlowInEasing))
                    launching = null
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    LaunchedEffect(Unit) { while (true) { now = LocalTime.now(); delay(1000) } }
    LaunchedEffect(homeTick) {
        drawer = false; jiggleMode = false; menuFor = null; pickForPage = null; wpMenu = false; drag = null; launching = null
        launchTime.snapTo(0f)
        apps = AppIcons.apps(ctx)
        if (pagerState.currentPage != 0) pagerState.scrollToPage(0)
    }
    LaunchedEffect(apps) { if (apps.isNotEmpty()) seedIfNeeded(apps) }
    LaunchedEffect(totalPages) {
        if (pagerState.currentPage >= totalPages) pagerState.scrollToPage((totalPages - 1).coerceAtLeast(0))
    }
    BackHandler {
        when {
            drag != null -> drag = null
            pickForPage != null -> pickForPage = null
            menuFor != null -> menuFor = null
            wpMenu -> wpMenu = false
            jiggleMode -> jiggleMode = false
            drawer -> drawer = false
            pagerState.currentPage != 0 -> scope.launch { pagerState.animateScrollToPage(0) }
        }
    }
    val home = d.settings.homeApps.mapNotNull { k -> apps.firstOrNull { it.pkg == k } }
    val dock = d.settings.dockApps.mapNotNull { k -> apps.firstOrNull { it.pkg == k } }

    fun launchWithIos26Anim(app: AppEntry, origin: Rect) {
        if (launching != null) return
        launching = LaunchAnim(app, origin)
        scope.launch {
            launchTime.snapTo(0f)
            val animJob = launch {
                launchTime.animateTo(0.38f, tween(durationMillis = 270, easing = LinearEasing))
            }
            // Launch target Android app right as the liquid superellipse blooms to full screen
            delay(170)
            val opts = ActivityOptions.makeCustomAnimation(ctx, android.R.anim.fade_in, 0).toBundle()
            AppIcons.launch(ctx, app, opts)
            animJob.join()
            // Safety reset in case the app didn't pause LauncherActivity (e.g., blocked or same-task)
            delay(520)
            if (launching?.app?.pkg == app.pkg) {
                launchTime.animateTo(0f, tween(150))
                launching = null
            }
        }
    }

    CompositionLocalProvider(LocalPal provides NightPal) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF0B1430))) {
            val wide = maxWidth >= 720.dp
            val widthPx = with(density) { maxWidth.toPx() }
            val heightPx = with(density) { maxHeight.toPx() }
            val dockZoneY = heightPx - with(density) { 120.dp.toPx() }
            val pickWp = rememberWallpaperPicker()

            val activeDrag = drag
            val isDragging = activeDrag != null && activeDrag.moved
            val isDraggingFromDrawer = isDragging && activeDrag?.primary?.source == DragSource.DRAWER
            val draggedPkgs = remember(activeDrag) {
                if (activeDrag != null && activeDrag.moved) activeDrag.items.map { it.app.pkg }.toSet() else emptySet()
            }
            val showHome = !drawer || isDraggingFromDrawer
            val showDrawerVisually = drawer && !isDraggingFromDrawer

            val uSec = unlockTime.value
            val pUnlockWp = if (unlockArmed) 0f else springResponse(uSec, zeta = 0.90f, omega = 13.5f).coerceIn(0f, 1f)
            val unlockWpScale = 1.07f - 0.07f * pUnlockWp
            val unlockWpBlur = (14f * (1f - pUnlockWp)).coerceAtLeast(0f)

            val drawerBlurProgress by animateFloatAsState(
                targetValue = if (showDrawerVisually || pickForPage != null) 1f else 0f,
                animationSpec = tween(240, easing = FastOutSlowInEasing),
                label = "drawerBlur",
            )

            val lt = launchTime.value
            val pLaunchBg = if (lt <= 0.04f) 0f else springResponse(lt - 0.04f, zeta = 0.90f, omega = 16.5f).coerceIn(0f, 1f)
            val totalBlurDp = (22f * pLaunchBg + unlockWpBlur + 16f * drawerBlurProgress).coerceAtMost(24f)
            val homeBlurMod = if (Build.VERSION.SDK_INT >= 31 && totalBlurDp > 0.25f) Modifier.blur(totalBlurDp.dp) else Modifier
            val homeScale = (1f - 0.07f * pLaunchBg) * (1f - 0.045f * drawerBlurProgress) * unlockWpScale

            // Subtle micro-repel shift away from the tapped icon during app launch
            val repelX = launching?.let { (widthPx * 0.5f - it.origin.center.x) * 0.03f * pLaunchBg } ?: 0f
            val repelY = launching?.let { (heightPx * 0.5f - it.origin.center.y) * 0.03f * pLaunchBg } ?: 0f

            // Edge-flipping between pages while dragging an app icon (or multi-app stack) near the left or right edge
            val edgeDir = when {
                !isDragging -> 0
                activeDrag!!.pos.x < widthPx * 0.10f && pagerState.currentPage > 0 -> -1
                activeDrag.pos.x > widthPx * 0.90f && pagerState.currentPage < totalPages - 1 -> 1
                else -> 0
            }
            LaunchedEffect(edgeDir, pagerState.currentPage, totalPages) {
                if (edgeDir != 0) {
                    delay(450)
                    val target = (pagerState.currentPage + edgeDir).coerceIn(0, totalPages - 1)
                    if (target != pagerState.currentPage) pagerState.animateScrollToPage(target)
                }
            }

            fun finishDrag(payload: DragPayload) {
                if (!payload.moved && payload.items.size == 1) {
                    menuFor = payload.primary.app
                    drag = null
                    return
                }
                val droppedOnDock = payload.pos.y >= dockZoneY
                val targetPage = pagerState.currentPage
                Store.updateSettings { s ->
                    var nextHome = s.homeApps
                    var nextDock = s.dockApps
                    var nextExtra = s.extraPages

                    // First remove moved items from their previous slots when changing destination
                    payload.items.forEach { item ->
                        val pkg = item.app.pkg
                        if (item.source == DragSource.DOCK && !droppedOnDock) {
                            nextDock = nextDock - pkg
                        }
                        if (item.source == DragSource.HOME && (droppedOnDock || targetPage != 0)) {
                            nextHome = nextHome - pkg
                        }
                        if (item.source == DragSource.EXTRA_PAGE && item.sourceExtraIndex in nextExtra.indices) {
                            val movedAway = droppedOnDock || (targetPage - 1 != item.sourceExtraIndex)
                            if (movedAway) {
                                nextExtra = nextExtra.mapIndexed { idx, list ->
                                    if (idx == item.sourceExtraIndex) list - pkg else list
                                }
                            }
                        }
                    }

                    // Drop all stacked apps cleanly onto target destination
                    val pkgs = payload.items.map { it.app.pkg }.distinct()
                    if (droppedOnDock) {
                        nextDock = (nextDock.filter { it !in pkgs } + pkgs).takeLast(if (wide) 8 else 4)
                    } else if (targetPage == 0) {
                        nextHome = (nextHome.filter { it !in pkgs } + pkgs).take(if (wide) 15 else 12)
                    } else {
                        val extraIdx = targetPage - 1
                        if (extraIdx in nextExtra.indices) {
                            nextExtra = nextExtra.mapIndexed { idx, list ->
                                if (idx == extraIdx) (list.filter { it !in pkgs } + pkgs) else list
                            }
                        }
                    }
                    s.copy(homeApps = nextHome, dockApps = nextDock, extraPages = nextExtra)
                }
                if (payload.primary.source == DragSource.DRAWER) drawer = false
                drag = null
            }

            val startDrag: (AppEntry, DragSource, Int, Offset) -> Unit = { app, source, extraIdx, rootPos ->
                drag = DragPayload(
                    items = listOf(DragItem(app, source, extraIdx)),
                    pos = rootPos,
                    startPos = rootPos,
                    moved = false,
                )
            }
            val moveDrag: (Offset) -> Unit = { delta ->
                drag?.let { cur ->
                    val nextPos = cur.pos + delta
                    val moved = cur.moved || (nextPos - cur.startPos).getDistance() > 18f
                    if (moved && !cur.moved && cur.primary.source != DragSource.DRAWER) {
                        jiggleMode = true
                    }
                    drag = cur.copy(pos = nextPos, moved = moved)
                }
            }
            val addToDragStack: (AppEntry, DragSource, Int) -> Unit = { app, source, extraIdx ->
                drag?.let { cur ->
                    if (cur.moved && cur.items.none { it.app.pkg == app.pkg }) {
                        drag = cur.copy(items = cur.items + DragItem(app, source, extraIdx))
                    }
                }
            }
            val endDrag: () -> Unit = { drag?.let { finishDrag(it) } }
            val cancelDrag: () -> Unit = { drag = null }

            val removeFromHome: (AppEntry) -> Unit = { a ->
                Store.updateSettings { it.copy(homeApps = it.homeApps - a.pkg) }
            }
            val removeFromDock: (AppEntry) -> Unit = { a ->
                Store.updateSettings { it.copy(dockApps = it.dockApps - a.pkg) }
            }
            val removeFromExtraPage: (Int, AppEntry) -> Unit = { extraIdx, a ->
                Store.updateSettings { s ->
                    s.copy(extraPages = s.extraPages.mapIndexed { i, list -> if (i == extraIdx) list - a.pkg else list })
                }
            }

            // Main launcher surface (blurs & softly zooms/repels on app launch + settles smoothly on unlock)
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = homeScale
                        scaleY = homeScale
                        translationX = repelX
                        translationY = repelY
                    }
                    .then(homeBlurMod)
            ) {
                HomeBackdrop(Modifier.fillMaxSize().pointerInput(jiggleMode) {
                    detectTapGestures(
                        onTap = { if (jiggleMode) jiggleMode = false },
                        onLongPress = { menuFor = null; wpMenu = true },
                    )
                })
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.42f * drawerBlurProgress + 0.24f * pLaunchBg)))

                // Home screen + HorizontalPager + Swipe down to open iOS App Library
                AnimatedVisibility(showHome, enter = fadeIn(tween(200)), exit = fadeOut(tween(180))) {
                    val topSafePx = with(density) { 44.dp.toPx() }
                    val swipeThresholdPx = with(density) { 58.dp.toPx() }
                    Column(
                        Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .pointerInput(drawer, drag, wide, jiggleMode) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                    if (drawer || drag != null || jiggleMode || down.position.y < topSafePx) return@awaitEachGesture
                                    val start = down.position
                                    var triggered = false
                                    while (true) {
                                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!ch.pressed) break
                                        val dx = ch.position.x - start.x
                                        val dy = ch.position.y - start.y
                                        // Swipe down (and swipe up on wide tablet) opens App Library cleanly
                                        val verticalHit = if (wide) abs(dy) > swipeThresholdPx && abs(dy) > abs(dx) * 1.35f
                                            else dy > swipeThresholdPx && dy > abs(dx) * 1.35f
                                        if (!triggered && verticalHit) {
                                            triggered = true
                                            drawer = true
                                            ch.consume()
                                            break
                                        }
                                        if (abs(dx) > swipeThresholdPx && abs(dx) > abs(dy)) break
                                    }
                                }
                            }
                            .padding(horizontal = if (wide) 40.dp else 18.dp)
                    ) {
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            userScrollEnabled = !isDragging,
                        ) { page ->
                            if (page == 0) {
                                Column(Modifier.fillMaxSize()) {
                                    if (wide) WideHome(
                                        d, now, home,
                                        unlockSec = uSec,
                                        unlockArmed = unlockArmed,
                                        jiggleMode = jiggleMode,
                                        isDraggingActive = isDragging,
                                        draggedPkgs = draggedPkgs,
                                        open = { a, rect -> launchWithIos26Anim(a, rect) },
                                        menu = { menuFor = it },
                                        onRemove = removeFromHome,
                                        onStackTap = { a -> addToDragStack(a, DragSource.HOME, -1) },
                                        onDragStart = { a, p -> startDrag(a, DragSource.HOME, -1, p) },
                                        onDrag = moveDrag,
                                        onDragEnd = endDrag,
                                        onDragCancel = cancelDrag,
                                    ) else PhoneHome(
                                        d, now, home,
                                        unlockSec = uSec,
                                        unlockArmed = unlockArmed,
                                        jiggleMode = jiggleMode,
                                        isDraggingActive = isDragging,
                                        draggedPkgs = draggedPkgs,
                                        open = { a, rect -> launchWithIos26Anim(a, rect) },
                                        menu = { menuFor = it },
                                        onRemove = removeFromHome,
                                        onStackTap = { a -> addToDragStack(a, DragSource.HOME, -1) },
                                        onDragStart = { a, p -> startDrag(a, DragSource.HOME, -1, p) },
                                        onDrag = moveDrag,
                                        onDragEnd = endDrag,
                                        onDragCancel = cancelDrag,
                                    )
                                }
                            } else {
                                val extraIdx = page - 1
                                val pagePkgs = extraPages.getOrNull(extraIdx).orEmpty()
                                val pageApps = pagePkgs.mapNotNull { k -> apps.firstOrNull { it.pkg == k } }
                                ExtraAppsPage(
                                    pageNumber = page + 1,
                                    pageApps = pageApps,
                                    wide = wide,
                                    jiggleMode = jiggleMode,
                                    isDraggingActive = isDragging,
                                    draggedPkgs = draggedPkgs,
                                    open = { a, rect -> launchWithIos26Anim(a, rect) },
                                    menu = { menuFor = it },
                                    onRemove = { a -> removeFromExtraPage(extraIdx, a) },
                                    onStackTap = { a -> addToDragStack(a, DragSource.EXTRA_PAGE, extraIdx) },
                                    onDragStart = { a, p -> startDrag(a, DragSource.EXTRA_PAGE, extraIdx, p) },
                                    onDrag = moveDrag,
                                    onDragEnd = endDrag,
                                    onDragCancel = cancelDrag,
                                    onAddApps = { pickForPage = extraIdx },
                                    onDeletePage = {
                                        Store.updateSettings { s ->
                                            s.copy(extraPages = s.extraPages.filterIndexed { i, _ -> i != extraIdx })
                                        }
                                        scope.launch { pagerState.animateScrollToPage((page - 1).coerceAtLeast(0)) }
                                    },
                                )
                            }
                        }
                        PageBar(
                            totalPages = totalPages,
                            currentPage = pagerState.currentPage,
                            modifier = Modifier.unlockFly(uSec, unlockArmed, 0f, 0.7f, 0.16f, extraDyPx = 56f, delaySec = 0.05f),
                            onSelectPage = { p -> scope.launch { pagerState.animateScrollToPage(p) } },
                            onAddPage = {
                                val newPageIndex = totalPages
                                Store.updateSettings { s -> s.copy(extraPages = s.extraPages + listOf(emptyList())) }
                                scope.launch {
                                    delay(40)
                                    pagerState.animateScrollToPage(newPageIndex)
                                }
                            },
                        )
                        Spacer(Modifier.height(6.dp))
                        Dock(
                            dock, wide,
                            modifier = Modifier.unlockFly(uSec, unlockArmed, 0f, 0.9f, 0.14f, extraDyPx = 95f, delaySec = 0.04f, omega = 17.5f, zeta = 0.75f),
                            jiggleMode = jiggleMode,
                            isDraggingActive = isDragging,
                            draggedPkgs = draggedPkgs,
                            open = { a, rect -> launchWithIos26Anim(a, rect) },
                            menu = { menuFor = it },
                            onRemove = removeFromDock,
                            onStackTap = { a -> addToDragStack(a, DragSource.DOCK, -1) },
                            onDragStart = { a, p -> startDrag(a, DragSource.DOCK, -1, p) },
                            onDrag = moveDrag,
                            onDragEnd = endDrag,
                            onDragCancel = cancelDrag,
                        ) { drawer = true }
                        Spacer(Modifier.height(10.dp))
                    }
                }
            }

            // Swipe-down iOS App Library (kept mounted with alpha=0 while dragging out so pointer stream stays alive)
            AnimatedVisibility(
                visible = drawer,
                enter = slideInVertically(
                    initialOffsetY = { -it / 4 },
                    animationSpec = spring(dampingRatio = 0.86f, stiffness = 360f),
                ) + fadeIn(tween(200)),
                exit = slideOutVertically(
                    targetOffsetY = { -it / 5 },
                    animationSpec = tween(190, easing = FastOutSlowInEasing),
                ) + fadeOut(tween(180)),
            ) {
                Box(Modifier.fillMaxSize().alpha(if (showDrawerVisually) 1f else 0f)) {
                    AppLibraryDrawer(
                        apps = apps,
                        homeApps = home,
                        dockApps = dock,
                        wide = wide,
                        open = { a, rect -> launchWithIos26Anim(a, rect) },
                        menu = { menuFor = it },
                        onDragStart = { a, p -> startDrag(a, DragSource.DRAWER, -1, p) },
                        onDrag = moveDrag,
                        onDragEnd = endDrag,
                        onDragCancel = cancelDrag,
                        onClose = { drawer = false },
                    )
                }
            }

            // Top-right frosted glass "Done" pill while in iOS Jiggle Mode
            AnimatedVisibility(
                visible = jiggleMode && !drawer,
                enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.88f),
                exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.88f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 12.dp, end = 22.dp),
            ) {
                Box(
                    Modifier
                        .clip(CircleShape)
                        .background(Color(0x99162447))
                        .border(1.dp, Color(0x70FFFFFF), CircleShape)
                        .clickable { jiggleMode = false }
                        .padding(horizontal = 20.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Done", style = body(13, 800), color = TextHi)
                }
            }

            // Synchronized Liquid Glass landing shimmer sweep as unlock fly-in settles (non-blocking visual pass)
            if (!unlockArmed && uSec in 0.22f..0.58f && !drawer && launching == null) {
                val u = ((uSec - 0.22f) / 0.36f).coerceIn(0f, 1f)
                val env = sin(u * PI).toFloat()
                val sweep = -0.25f + 1.50f * u
                Canvas(Modifier.fillMaxSize()) {
                    val startX = size.width * (sweep - 0.14f)
                    val endX = size.width * (sweep + 0.14f)
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0xFFEAF4FF).copy(alpha = 0.15f * env),
                                Color.Transparent,
                            ),
                            start = Offset(startX, 0f),
                            end = Offset(endX, size.height * 0.45f),
                        )
                    )
                }
            }

            // v2 iOS 26 Superellipse Liquid Glass expanding app-opening overlay
            launching?.let { la ->
                Ios26LiquidLaunchOverlay(
                    app = la.app,
                    origin = la.origin,
                    screenW = widthPx,
                    screenH = heightPx,
                    timeSec = lt,
                )
            }

            // Visual drop guidance & fanned multi-app stack ghost during OS-style drag & drop
            if (isDragging && activeDrag != null) {
                val droppedOnDock = activeDrag.pos.y >= dockZoneY
                val stackCount = activeDrag.items.size
                val targetLabel = when {
                    droppedOnDock && stackCount > 1 -> "Drop to add $stackCount apps to Dock"
                    droppedOnDock -> "Drop to add to Dock"
                    stackCount > 1 -> "Drop $stackCount apps on Page ${pagerState.currentPage + 1}"
                    else -> "Drop on Page ${pagerState.currentPage + 1}"
                }
                val hintSuffix = when {
                    activeDrag.primary.source == DragSource.DRAWER -> if (totalPages > 1) "  ·  Slide to edge to switch page" else ""
                    stackCount == 1 && totalPages > 1 -> "  ·  Tap other apps to stack  ·  Slide to edge"
                    stackCount == 1 -> "  ·  Tap other apps to stack"
                    totalPages > 1 -> "  ·  Slide to edge to switch page"
                    else -> ""
                }
                Box(Modifier.fillMaxSize()) {
                    Box(
                        Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .padding(top = 12.dp)
                            .glass(20.dp)
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text(
                            targetLabel + hintSuffix,
                            style = body(12, 700),
                            color = TextHi,
                        )
                    }
                    if (pagerState.currentPage > 0) {
                        Box(
                            Modifier
                                .align(Alignment.CenterStart)
                                .padding(start = 8.dp)
                                .height(160.dp)
                                .width(28.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (edgeDir == -1) Color(0x88FFC83D) else Color(0x33FFFFFF)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.ChevronLeft, null, tint = TextHi)
                        }
                    }
                    if (pagerState.currentPage < totalPages - 1) {
                        Box(
                            Modifier
                                .align(Alignment.CenterEnd)
                                .padding(end = 8.dp)
                                .height(160.dp)
                                .width(28.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (edgeDir == 1) Color(0x88FFC83D) else Color(0x33FFFFFF)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.ChevronRight, null, tint = TextHi)
                        }
                    }
                    val iconHalfPx = with(density) { 38.dp.toPx() }
                    Box(
                        Modifier
                            .offset { IntOffset((activeDrag.pos.x - iconHalfPx).roundToInt(), (activeDrag.pos.y - iconHalfPx).roundToInt()) }
                            .scale(1.14f)
                    ) {
                        FloatingDragStackGhost(activeDrag.items.map { it.app })
                    }
                }
            }

            pickForPage?.let { extraIdx ->
                if (extraIdx in extraPages.indices) {
                    PageAppPicker(
                        pageNumber = extraIdx + 2,
                        apps = apps,
                        pagePkgs = extraPages[extraIdx],
                        dockPkgs = d.settings.dockApps,
                        wide = wide,
                        onToggleApp = { pkg ->
                            Store.updateSettings { s ->
                                val cur = s.extraPages.getOrNull(extraIdx) ?: return@updateSettings s
                                val updated = if (pkg in cur) cur - pkg else cur + pkg
                                s.copy(extraPages = s.extraPages.mapIndexed { i, list -> if (i == extraIdx) updated else list })
                            }
                        },
                        onMoveFromDock = { pkg ->
                            Store.updateSettings { s ->
                                val cur = s.extraPages.getOrNull(extraIdx) ?: return@updateSettings s
                                val updated = if (pkg in cur) cur else cur + pkg
                                s.copy(
                                    dockApps = s.dockApps - pkg,
                                    extraPages = s.extraPages.mapIndexed { i, list -> if (i == extraIdx) updated else list },
                                )
                            }
                        },
                        onClose = { pickForPage = null },
                    )
                } else {
                    pickForPage = null
                }
            }
            if (wpMenu) WallpaperMenu(
                pick = pickWp,
                onEditHome = { jiggleMode = true },
                onClose = { wpMenu = false },
            )
            menuFor?.let { a ->
                AppMenu(
                    a = a,
                    s = d.settings,
                    wide = wide,
                    currentPage = pagerState.currentPage,
                    onEditHome = { jiggleMode = true },
                    onClose = { menuFor = null },
                )
            }
        }
    }
}

@Composable
private fun Ios26LiquidLaunchOverlay(
    app: AppEntry,
    origin: Rect,
    screenW: Float,
    screenH: Float,
    timeSec: Float,
) {
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val bmp by produceState<android.graphics.Bitmap?>(null, app.pkg) { value = AppIcons.icon(ctx, app) }
    val appTint by produceState(Color(0xFF1A2548), app.pkg) { value = AppIcons.accent(ctx, app) }

    val ow = origin.width.coerceAtLeast(48f)
    val oh = origin.height.coerceAtLeast(48f)
    val cx0 = origin.center.x
    val cy0 = origin.center.y

    // Out-of-phase liquid springs: vertical lift & height lead slightly ahead of width -> organic droplet arc
    val animT = (timeSec - 0.035f).coerceAtLeast(0f)
    val pyPos = springResponse(animT, zeta = 0.78f, omega = 20.5f).coerceIn(0f, 1f)
    val pxPos = springResponse(animT, zeta = 0.84f, omega = 15.0f).coerceIn(0f, 1f)
    val phSz = springResponse(animT, zeta = 0.80f, omega = 19.6f).coerceIn(0f, 1f)
    val pwSz = springResponse(animT, zeta = 0.85f, omega = 14.4f).coerceIn(0f, 1f)
    val pAvg = (0.5f * (phSz + pwSz)).coerceIn(0f, 1f)

    val dipScale = if (timeSec < 0.035f) 1f - 0.11f * sin((timeSec / 0.035f) * PI).toFloat() else 1f
    val arcY = with(density) { -28.dp.toPx() } * sin(pAvg * PI).toFloat()

    val cx = cx0 + (screenW * 0.5f - cx0) * pxPos
    val cy = cy0 + (screenH * 0.5f - cy0) * pyPos + arcY
    val cw = ((ow + (screenW - ow) * pwSz) * dipScale).coerceIn(ow * 0.85f, screenW)
    val ch = ((oh + (screenH - oh) * phSz) * dipScale).coerceIn(oh * 0.85f, screenH)
    val left = (cx - cw * 0.5f).coerceIn(0f, (screenW - cw).coerceAtLeast(0f))
    val top = (cy - ch * 0.5f).coerceIn(0f, (screenH - ch).coerceAtLeast(0f))

    // Continuous superellipse exponent: icon squircle (3.4) -> liquid pebble (2.15) -> full screen (24)
    val nExp = if (pAvg < 0.38f) {
        val u = pAvg / 0.38f
        3.4f - 1.25f * sin(u * PI * 0.5).toFloat()
    } else {
        val u = ((pAvg - 0.38f) / 0.62f).coerceIn(0f, 1f)
        2.15f + 22.0f * u.pow(2.5f)
    }

    val shape = remember(nExp) { superellipseShape(nExp) }
    val wDp = with(density) { cw.toDp() }
    val hDp = with(density) { ch.toDp() }

    val rimAlpha = (1f - ((pAvg - 0.52f) / 0.48f).coerceIn(0f, 1f)).coerceIn(0f, 1f)
    val iconAlpha = (1f - ((pAvg - 0.22f) / 0.50f).coerceIn(0f, 1f)).coerceIn(0f, 1f)
    val surfaceAlpha = (0.58f + 0.40f * pAvg).coerceIn(0.55f, 0.98f)
    val sweepPos = -0.35f + 1.55f * pAvg

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .offset { IntOffset(left.roundToInt(), top.roundToInt()) }
                .size(wDp, hDp)
                .clip(shape)
                .background(appTint.copy(alpha = surfaceAlpha))
                .border(
                    width = 1.6.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.85f * rimAlpha),
                            Color(0xFFC8E2FF).copy(alpha = 0.35f * rimAlpha),
                            Color.White.copy(alpha = 0.70f * rimAlpha),
                        )
                    ),
                    shape = shape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            // Sweeping Liquid Glass specular highlight across the frosted pebble
            Canvas(Modifier.fillMaxSize()) {
                val sx = size.width * (sweepPos - 0.22f)
                val ex = size.width * (sweepPos + 0.22f)
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = 0.26f * rimAlpha),
                            Color.Transparent,
                        ),
                        start = Offset(sx, 0f),
                        end = Offset(ex, size.height * 0.6f),
                    )
                )
            }
            bmp?.let {
                val iconSizeDp = with(density) { (ow * (0.82f + 0.70f * pAvg)).toDp() }
                Image(
                    it.asImageBitmap(),
                    app.label,
                    Modifier.size(iconSizeDp).alpha(iconAlpha),
                )
            }
        }
    }
}

/** Fanned iOS multi-app stack drag ghost with spring-popping blue count badge (2, 3, 4...). */
@Composable
private fun FloatingDragStackGhost(apps: List<AppEntry>) {
    if (apps.isEmpty()) return
    val ctx = LocalContext.current
    val topApp = apps.first()
    val backApps = apps.drop(1).take(3)
    val badgeScale by animateFloatAsState(
        targetValue = if (apps.size > 1) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 520f),
        label = "stackBadge",
    )
    val fanSpecs = listOf(
        Triple(-8f, (-7).dp, 5.dp),
        Triple(7f, 7.dp, 4.dp),
        Triple(-4f, (-4).dp, 8.dp),
    )

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(76.dp), contentAlignment = Alignment.Center) {
            // Fanned background cards
            backApps.reversed().forEachIndexed { revIdx, backApp ->
                val spec = fanSpecs[(backApps.size - 1 - revIdx).coerceIn(0, fanSpecs.lastIndex)]
                val backBmp by produceState<android.graphics.Bitmap?>(null, backApp.pkg) { value = AppIcons.icon(ctx, backApp) }
                Box(
                    Modifier
                        .size(62.dp)
                        .offset(x = spec.second, y = spec.third)
                        .graphicsLayer { rotationZ = spec.first }
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xA6121E3D))
                        .border(1.2.dp, Color(0x80FFFFFF), RoundedCornerShape(18.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    backBmp?.let { Image(it.asImageBitmap(), backApp.label, Modifier.fillMaxSize(0.80f)) }
                }
            }
            // Primary front icon
            val topBmp by produceState<android.graphics.Bitmap?>(null, topApp.pkg) { value = AppIcons.icon(ctx, topApp) }
            Box(
                Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xC8162447))
                    .border(1.5.dp, Color(0xB3FFFFFF), RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center,
            ) {
                topBmp?.let { Image(it.asImageBitmap(), topApp.label, Modifier.fillMaxSize(0.82f)) }
            }
            // iOS blue count badge in top-right corner when 2+ apps are stacked
            if (apps.size > 1) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 2.dp, y = (-2).dp)
                        .scale(badgeScale)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(IosBlue)
                        .border(1.5.dp, Color.White, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("${apps.size}", style = body(12, 800), color = Color.White)
                }
            }
        }
        Text(
            if (apps.size > 1) "${apps.size} apps" else topApp.label,
            style = body(11, 800).copy(shadow = Shadow(Color.Black, blurRadius = 8f)),
            color = TextHi,
            maxLines = 1,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

private fun seedIfNeeded(apps: List<AppEntry>) {
    val s = Store.data.settings
    if (s.homeSeeded) return
    fun has(vararg p: String) = p.firstOrNull { k -> apps.any { it.pkg == k } }
    val dock = listOfNotNull(
        has("com.google.android.dialer", "com.android.dialer", "com.android.contacts"),
        has("com.whatsapp"), has("com.google.android.apps.messaging", "com.android.mms"),
        has("com.oplus.camera", "com.oppo.camera", "com.android.camera", "com.google.android.GoogleCamera"),
        "com.focusos.app",
    ).distinct()
    val fav = listOfNotNull(
        has("com.anthropic.claude"), has("com.google.android.youtube"), has("com.pinterest"), has("com.google.android.keep", "com.coloros.note", "com.oplus.note"),
        has("com.coloros.calculator", "com.oplus.calculator", "com.google.android.calculator"), has("com.coloros.filemanager", "com.oplus.filemanager", "com.google.android.apps.nbu.files"),
        has("com.google.android.gm"), has("com.android.settings"),
    ).filter { it !in dock }.distinct()
    Store.updateSettings { it.copy(homeApps = fav, dockApps = dock, homeSeeded = true) }
}

// ---------------- layouts ----------------
@Composable
private fun ClockHead(now: LocalTime, big: Int, center: Boolean, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), horizontalAlignment = if (center) Alignment.CenterHorizontally else Alignment.Start) {
        Text(LocalDate.now().format(DateTimeFormatter.ofPattern("EEE d MMM")), style = body(17, 700), color = TextHi)
        Text(now.format(DateTimeFormatter.ofPattern("h:mm")), style = hd(big, 200).copy(letterSpacing = 0.sp), color = Color(0xD9EEF2FF))
    }
}

@Composable
private fun PhoneHome(
    d: AppData,
    now: LocalTime,
    home: List<AppEntry>,
    unlockSec: Float,
    unlockArmed: Boolean,
    jiggleMode: Boolean,
    isDraggingActive: Boolean,
    draggedPkgs: Set<String>,
    open: (AppEntry, Rect) -> Unit,
    menu: (AppEntry) -> Unit,
    onRemove: (AppEntry) -> Unit,
    onStackTap: (AppEntry) -> Unit,
    onDragStart: (AppEntry, Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ClockHead(now, 84, true, Modifier.unlockFly(unlockSec, unlockArmed, 0f, -0.7f, 0.35f, extraDyPx = -70f, delaySec = 0.00f))
        WeekCard(d, 2, Modifier.fillMaxWidth().height(210.dp).unlockFly(unlockSec, unlockArmed, 0f, -0.35f, 0.45f, delaySec = 0.02f))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            AnalogClock(now, Modifier.weight(1f).aspectRatio(1f).unlockFly(unlockSec, unlockArmed, -0.6f, 0.1f, 0.55f, delaySec = 0.04f))
            CountdownCard(d, Modifier.weight(1f).aspectRatio(1f).unlockFly(unlockSec, unlockArmed, 0.6f, 0.1f, 0.55f, delaySec = 0.05f))
        }
        RingsCard(d, Modifier.fillMaxWidth().unlockFly(unlockSec, unlockArmed, 0f, 0.45f, 0.45f, delaySec = 0.06f))
        QuoteCard(Modifier.fillMaxWidth().unlockFly(unlockSec, unlockArmed, 0f, 0.55f, 0.40f, delaySec = 0.07f))
        AppGrid(home, 4, unlockSec, unlockArmed, jiggleMode, isDraggingActive, draggedPkgs, open, menu, onRemove, onStackTap, onDragStart, onDrag, onDragEnd, onDragCancel)
    }
}

@Composable
private fun ColumnScope.WideHome(
    d: AppData,
    now: LocalTime,
    home: List<AppEntry>,
    unlockSec: Float,
    unlockArmed: Boolean,
    jiggleMode: Boolean,
    isDraggingActive: Boolean,
    draggedPkgs: Set<String>,
    open: (AppEntry, Rect) -> Unit,
    menu: (AppEntry) -> Unit,
    onRemove: (AppEntry) -> Unit,
    onStackTap: (AppEntry) -> Unit,
    onDragStart: (AppEntry, Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
) {
    ClockHead(now, 104, true, Modifier.unlockFly(unlockSec, unlockArmed, 0f, -0.8f, 0.35f, extraDyPx = -75f, delaySec = 0.00f, omega = 18.0f, zeta = 0.75f))
    Spacer(Modifier.height(8.dp))
    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Column(Modifier.weight(2.2f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            WeekCard(d, 4, Modifier.fillMaxWidth().weight(1.55f).unlockFly(unlockSec, unlockArmed, -0.55f, -0.35f, 0.55f, extraDyPx = -20f, delaySec = 0.02f, omega = 17.0f, zeta = 0.76f))
            Row(Modifier.weight(0.95f), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                CountdownCard(d, Modifier.weight(1f).fillMaxHeight().unlockFly(unlockSec, unlockArmed, -0.85f, 0.20f, 0.65f, delaySec = 0.04f, omega = 16.5f, zeta = 0.75f))
                QuoteCard(d = null, modifier = Modifier.weight(1.3f).fillMaxHeight().unlockFly(unlockSec, unlockArmed, -0.20f, 0.20f, 0.28f, delaySec = 0.03f, omega = 18.2f, zeta = 0.77f))
            }
            RingsCard(d, Modifier.fillMaxWidth().unlockFly(unlockSec, unlockArmed, -0.50f, 0.65f, 0.55f, extraDyPx = 40f, delaySec = 0.06f, omega = 16.5f, zeta = 0.76f))
        }
        Column(Modifier.weight(1.3f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                AnalogClock(now, Modifier.weight(1f).aspectRatio(1f).unlockFly(unlockSec, unlockArmed, 0.55f, -0.35f, 0.52f, extraDyPx = -24f, delaySec = 0.03f, omega = 17.5f, zeta = 0.74f))
                Box(Modifier.weight(1f))
            }
            AppGrid(home, 3, unlockSec, unlockArmed, jiggleMode, isDraggingActive, draggedPkgs, open, menu, onRemove, onStackTap, onDragStart, onDrag, onDragEnd, onDragCancel)
        }
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun PageBar(totalPages: Int, currentPage: Int, modifier: Modifier = Modifier, onSelectPage: (Int) -> Unit, onAddPage: () -> Unit) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Row(
            Modifier.glass(16.dp).padding(horizontal = 10.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(totalPages) { i ->
                val active = i == currentPage
                Box(
                    Modifier
                        .height(7.dp)
                        .width(if (active) 20.dp else 7.dp)
                        .clip(CircleShape)
                        .background(if (active) TextHi else Color(0x66FFFFFF))
                        .clickable { onSelectPage(i) }
                )
            }
            Box(Modifier.width(1.dp).height(14.dp).background(Color(0x33FFFFFF)))
            Row(
                Modifier
                    .clip(CircleShape)
                    .background(Color(0x26FFFFFF))
                    .clickable(onClick = onAddPage)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Icon(Icons.Rounded.Add, "Add page", tint = TextHi, modifier = Modifier.size(14.dp))
                Text("Page", style = body(10, 700), color = TextHi)
            }
        }
    }
}

@Composable
private fun ExtraAppsPage(
    pageNumber: Int,
    pageApps: List<AppEntry>,
    wide: Boolean,
    jiggleMode: Boolean,
    isDraggingActive: Boolean,
    draggedPkgs: Set<String>,
    open: (AppEntry, Rect) -> Unit,
    menu: (AppEntry) -> Unit,
    onRemove: (AppEntry) -> Unit,
    onStackTap: (AppEntry) -> Unit,
    onDragStart: (AppEntry, Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    onAddApps: () -> Unit,
    onDeletePage: () -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(top = 18.dp, bottom = 10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Page $pageNumber", style = body(15, 700), color = TextLo)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.glass(16.dp).clickable(onClick = onAddApps).padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Rounded.Add, null, tint = TextHi, modifier = Modifier.size(18.dp))
                    Text("Add apps", style = body(13, 700), color = TextHi)
                }
                Box(
                    Modifier.size(36.dp).glass(12.dp).clickable(onClick = onDeletePage),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.DeleteOutline, "Remove page", tint = TextLo, modifier = Modifier.size(18.dp))
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        if (pageApps.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(
                    Modifier.widthIn(max = 380.dp).glass(24.dp).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Rounded.DashboardCustomize, null, tint = TextHi, modifier = Modifier.size(34.dp))
                    Text("Page $pageNumber is empty", style = body(16, 800), color = TextHi)
                    Text(
                        "Drag apps from App Library, Home, or Dock—tap extra apps to stack them—or tap Add apps below.",
                        style = body(12, 600),
                        color = TextLo,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(
                        Modifier.clip(RoundedCornerShape(14.dp)).background(Color(0x33FFFFFF)).border(1.dp, GlassLine, RoundedCornerShape(14.dp))
                            .clickable(onClick = onAddApps).padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(Icons.Rounded.Add, null, tint = TextHi, modifier = Modifier.size(18.dp))
                        Text("Add apps", style = body(13, 800), color = TextHi)
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(if (wide) 6 else 4),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(pageApps, key = { it.pkg + it.activity }) { a ->
                    Box(contentAlignment = Alignment.Center) {
                        AppIcon(
                            a, if (wide) 62.dp else 56.dp, true,
                            onOpen = { rect -> open(a, rect) },
                            onMenu = { menu(a) },
                            jiggle = jiggleMode,
                            isDraggingActive = isDraggingActive,
                            hiddenInDrag = a.pkg in draggedPkgs,
                            onRemove = { onRemove(a) },
                            onStackTap = { onStackTap(a) },
                            onDragStart = { p -> onDragStart(a, p) },
                            onDrag = onDrag,
                            onDragEnd = onDragEnd,
                            onDragCancel = onDragCancel,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PageAppPicker(
    pageNumber: Int,
    apps: List<AppEntry>,
    pagePkgs: List<String>,
    dockPkgs: List<String>,
    wide: Boolean,
    onToggleApp: (String) -> Unit,
    onMoveFromDock: (String) -> Unit,
    onClose: () -> Unit,
) {
    var q by remember { mutableStateOf("") }
    val dockApps = apps.filter { it.pkg in dockPkgs && (q.isBlank() || it.label.contains(q, true)) }
    val shown = apps.filter { q.isBlank() || it.label.contains(q, true) }
    Box(Modifier.fillMaxSize().background(Color(0xB3070D20)).statusBarsPadding().navigationBarsPadding().imePadding().padding(18.dp)) {
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Bring apps to Page $pageNumber", style = body(17, 800), color = TextHi, modifier = Modifier.weight(1f))
                Box(Modifier.size(44.dp).glass(14.dp).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Check, "Done", tint = TextHi)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth().glass(18.dp).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Search, null, tint = TextLo); Spacer(Modifier.width(8.dp))
                BasicTextField(
                    q, { q = it }, singleLine = true,
                    textStyle = body(15, 600).copy(color = TextHi),
                    cursorBrush = SolidColor(TextHi),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner -> if (q.isEmpty()) Text("Search apps", style = body(15, 600), color = TextLo); inner() },
                )
            }
            if (dockApps.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text("FROM DOCK (TAP TO MOVE UP)", style = body(10, 800), color = Color(0xFFFFC83D))
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier.fillMaxWidth().glass(18.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    dockApps.forEach { a ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable { onMoveFromDock(a.pkg) }.padding(4.dp),
                        ) {
                            AppIcon(a, 48.dp, true, { _ -> onMoveFromDock(a.pkg) }, {})
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("ALL APPS (TAP TO ADD OR REMOVE)", style = body(10, 800), color = TextLo)
            Spacer(Modifier.height(6.dp))
            LazyVerticalGrid(
                columns = GridCells.Adaptive(if (wide) 96.dp else 82.dp),
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items(shown, key = { it.pkg + it.activity }) { a ->
                    val added = a.pkg in pagePkgs
                    Box(contentAlignment = Alignment.TopEnd) {
                        Box(contentAlignment = Alignment.Center) {
                            AppIcon(a, 54.dp, true, { _ -> onToggleApp(a.pkg) }, { onToggleApp(a.pkg) })
                        }
                        if (added) {
                            Box(
                                Modifier.padding(end = 6.dp).size(22.dp).clip(CircleShape).background(Color(0xFF2FBF71)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------- widgets ----------------
@Composable
private fun WeekCard(d: AppData, days: Int, modifier: Modifier) {
    val today = LocalDate.now()
    LaunchedEffect(Unit) { (0 until days).forEach { Planner.ensure(today.plusDays(it.toLong())) } }
    Row(modifier.glass().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        (0 until days).forEach { i ->
            val day = today.plusDays(i.toLong())
            val blocks = d.blocks[day].orEmpty().filter { it.kind == BlockKind.STUDY || it.kind == BlockKind.HINDI_WRITING || it.kind == BlockKind.SCHOOL }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Text(
                        day.format(DateTimeFormatter.ofPattern("EEEE")).uppercase(),
                        style = body(10, 800),
                        color = if (i == 0) Color(0xFFFFC83D) else TextLo,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "${day.dayOfMonth}",
                        style = body(14, if (i == 0) 800 else 600),
                        color = if (i == 0) TextHi else TextLo,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    if (blocks.isEmpty()) Text("Free day", style = body(11, 600), color = TextLo)
                    blocks.forEach { b ->
                        val done = b.status == BlockStatus.DONE
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0x1AFFFFFF)).height(IntrinsicSize.Min)) {
                            Box(Modifier.width(3.dp).fillMaxHeight().background(b.subject?.color ?: TextLo))
                            Column(Modifier.padding(horizontal = 7.dp, vertical = 4.dp)) {
                                Text(
                                    (b.subject?.short ?: b.task) + if (done) " ✓" else "",
                                    style = body(11, 800),
                                    color = if (done) TextLo else TextHi,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    Planner.fmtAmPm(b.startMin),
                                    style = body(10, 600),
                                    color = TextLo,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
            if (i < days - 1) Box(Modifier.width(1.dp).fillMaxHeight().background(Color(0x26FFFFFF)))
        }
    }
}

@Composable
private fun AnalogClock(now: LocalTime, modifier: Modifier) {
    Box(modifier.glass(28.dp).padding(10.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val c = center; val r = size.minDimension / 2
            for (i in 0 until 60) {
                val a = i * 6f; val long = i % 5 == 0
                rotate(a, c) { drawLine(if (long) Color.White else Color(0x66FFFFFF), Offset(c.x, c.y - r * 0.95f), Offset(c.x, c.y - r * (if (long) 0.8f else 0.88f)), if (long) 3.5f else 1.5f, StrokeCap.Round) }
            }
            val h = (now.hour % 12 + now.minute / 60f) * 30f; val m = (now.minute + now.second / 60f) * 6f; val s = now.second * 6f
            rotate(h, c) { drawLine(Color.White, c, Offset(c.x, c.y - r * 0.5f), 7f, StrokeCap.Round) }
            rotate(m, c) { drawLine(Color.White, c, Offset(c.x, c.y - r * 0.75f), 5f, StrokeCap.Round) }
            rotate(s, c) { drawLine(Color(0xFFFF8A3D), Offset(c.x, c.y + r * 0.12f), Offset(c.x, c.y - r * 0.82f), 2.5f, StrokeCap.Round) }
            drawCircle(Color(0xFFFF8A3D), 5f, c)
        }
    }
}

@Composable
private fun CountdownCard(d: AppData, modifier: Modifier) {
    val today = LocalDate.now()
    val e = Exams.next(d.settings, today)
    val days = e?.let { ChronoUnit.DAYS.between(today, it.date).toInt() } ?: 0
    Column(modifier.glass().padding(14.dp)) {
        Text(e?.kind?.label?.uppercase() ?: "EXAMS", style = body(11, 800), color = e?.subject?.color ?: TextLo)
        Spacer(Modifier.weight(1f))
        Text(if (e == null) "Done" else "$days", style = hd(48, 300), color = TextHi)
        Text(if (e == null) "All papers finished" else "${if (days == 1) "day" else "days"} to ${e.subject.short}", style = body(12, 700), color = TextLo, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun RingsCard(d: AppData, modifier: Modifier) {
    val ctx = LocalContext.current
    val today = LocalDate.now()
    val batt = remember(Store.data.sessions.size, LocalTime.now().minute) {
        ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let { it.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / it.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1) } ?: 0
    }
    val planned = d.blocks[today].orEmpty().filter { it.kind == BlockKind.STUDY }.sumOf { it.durationMin }.coerceAtLeast(60)
    val studied = Stats.minutesOn(d, today)
    val streak = Stats.streak(d)
    val due = Revision.due(d, today).size
    Row(modifier.glass().padding(horizontal = 14.dp, vertical = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        Ring(batt / 100f, "$batt%", "Battery", Icons.Rounded.BatteryFull, Color.White)
        Ring(studied.toFloat() / planned, Stats.hm(studied), "Today", Icons.Rounded.Timer, Color(0xFF2FBF71))
        Ring(streak / 7f, "$streak", "Streak", Icons.Rounded.LocalFireDepartment, Color(0xFFFF8A3D))
        Ring(if (due == 0) 1f else 0f, "$due", "Cards due", Icons.Rounded.Style, Color(0xFF7FA8FF))
    }
}

@Composable
private fun Ring(frac: Float, value: String, label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, c: Color) {
    val f by animateFloatAsState(frac.coerceIn(0f, 1f), tween(1200, easing = FastOutSlowInEasing), label = "ring")
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(Color(0x33FFFFFF), size.minDimension / 2 - 4f, style = Stroke(7f))
                drawArc(c, -90f, 360f * f, false, Offset(4f, 4f), Size(size.width - 8f, size.height - 8f), style = Stroke(7f, cap = StrokeCap.Round))
            }
            Icon(icon, null, tint = TextHi, modifier = Modifier.size(22.dp))
        }
        Text(value, style = body(14, 800), color = TextHi)
        Text(label, style = body(10, 600), color = TextLo)
    }
}

private val quotes = listOf(
    "Your only limit is you.", "Small steps every day.", "Discipline is choosing what you want most over what you want now.",
    "Done is better than perfect. Then make it perfect.", "One more block. Future you says thanks.", "Focus is a superpower. Train it.",
    "The board paper rewards the boring practice.", "Hard now, easy later.", "Don't wish for it. Work for it.", "Every mistake card is a mark saved.",
    "Neat handwriting is free marks.", "Consistency beats intensity.", "You don't have to be extreme, just consistent.", "Start before you feel ready.",
    "The phone can wait. The boards can't.", "Make today count.", "Progress, not perfection.", "Dream big. Study bigger.",
)

@Composable
private fun QuoteCard(modifier: Modifier, d: AppData? = null) {
    val q = quotes[(LocalDate.now().toEpochDay() % quotes.size).toInt()]
    Box(modifier.glass().padding(18.dp), contentAlignment = Alignment.Center) {
        Text(q, style = serif(22), color = TextHi, textAlign = TextAlign.Center)
    }
}

// ---------------- apps ----------------
@Composable
fun AppIcon(
    a: AppEntry,
    size: Dp,
    label: Boolean,
    onOpen: (Rect) -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
    jiggle: Boolean = false,
    isDraggingActive: Boolean = false,
    hiddenInDrag: Boolean = false,
    onRemove: (() -> Unit)? = null,
    onStackTap: (() -> Unit)? = null,
    onDragStart: ((Offset) -> Unit)? = null,
    onDrag: ((Offset) -> Unit)? = null,
    onDragEnd: (() -> Unit)? = null,
    onDragCancel: (() -> Unit)? = null,
) {
    val ctx = LocalContext.current
    val bmp by produceState<android.graphics.Bitmap?>(null, a.pkg) { value = AppIcons.icon(ctx, a) }
    val locked = remember(a.pkg, Store.data.active) { runCatching { Blocker.shouldBlock(ctx, a.pkg) }.getOrDefault(false) }
    val src = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by src.collectIsPressedAsStateCompat()
    val sc by animateFloatAsState(if (pressed) 0.88f else 1f, spring(0.4f, 600f), label = "ic")
    var boxPos by remember { mutableStateOf(Offset.Zero) }
    var boxSize by remember { mutableStateOf(Size(120f, 120f)) }

    // Smooth iOS Jiggle oscillation with deterministic per-app phase
    val jiggleAngle = if (jiggle && !hiddenInDrag) {
        val phaseMs = remember(a.pkg) { (abs(a.pkg.hashCode()) % 120) }
        val dir = remember(a.pkg) { if (a.pkg.hashCode() % 2 == 0) 1f else -1f }
        val inf = rememberInfiniteTransition(label = "jiggle")
        val rot by inf.animateFloat(
            initialValue = -2.4f * dir,
            targetValue = 2.4f * dir,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 135, delayMillis = 0, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
                initialStartOffset = StartOffset(phaseMs),
            ),
            label = "jiggleRot",
        )
        rot
    } else 0f

    val latestOpen by rememberUpdatedState(onOpen)
    val latestMenu by rememberUpdatedState(onMenu)
    val latestStackTap by rememberUpdatedState(onStackTap)
    val latestIsDragging by rememberUpdatedState(isDraggingActive)
    val latestJiggle by rememberUpdatedState(jiggle)
    val latestStart by rememberUpdatedState(onDragStart)
    val latestDrag by rememberUpdatedState(onDrag)
    val latestEnd by rememberUpdatedState(onDragEnd)
    val latestCancel by rememberUpdatedState(onDragCancel)

    val posMod = Modifier.onGloballyPositioned {
        boxPos = it.positionInRoot()
        boxSize = it.size.toSize()
    }

    val handleTap: () -> Unit = {
        when {
            latestIsDragging && latestStackTap != null -> latestStackTap?.invoke()
            latestJiggle -> latestMenu()
            else -> latestOpen(Rect(boxPos, boxSize))
        }
    }

    val gestureMod = if (onDragStart != null && onDrag != null && onDragEnd != null) {
        posMod
            .clickable(src, null, onClick = handleTap)
            .pointerInput(a.pkg) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { local -> latestStart?.invoke(boxPos + local) },
                    onDragEnd = { latestEnd?.invoke() },
                    onDragCancel = { latestCancel?.invoke() },
                    onDrag = { change, amount ->
                        change.consume()
                        latestDrag?.invoke(amount)
                    },
                )
            }
    } else {
        posMod.combinedClickable(src, null, onLongClick = { latestMenu() }, onClick = handleTap)
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .width(size + 22.dp)
            .alpha(if (hiddenInDrag) 0f else 1f)
            .graphicsLayer { rotationZ = jiggleAngle },
    ) {
        Box(Modifier.size(size + 8.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(size).scale(sc).glass(size * 0.28f).then(gestureMod), contentAlignment = Alignment.Center) {
                bmp?.let { Image(it.asImageBitmap(), a.label, Modifier.fillMaxSize(0.82f)) }
                if (locked) Box(Modifier.fillMaxSize().background(Color(0x99000000)), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Lock, "Locked during focus", tint = Color.White, modifier = Modifier.size(size * 0.35f)) }
            }
            if (jiggle && !hiddenInDrag && onRemove != null) {
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color(0xD9D8DFEC))
                        .border(1.dp, Color.White, CircleShape)
                        .clickable { onRemove() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Remove, "Remove ${a.label}", tint = Color(0xFF141C32), modifier = Modifier.size(14.dp))
                }
            }
        }
        if (label) Text(a.label, style = body(11, 700).copy(shadow = Shadow(Color(0x99000000), blurRadius = 6f)), color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
private fun androidx.compose.foundation.interaction.MutableInteractionSource.collectIsPressedAsStateCompat(): State<Boolean> {
    val s = remember { mutableStateOf(false) }
    LaunchedEffect(this) {
        interactions.collect { i ->
            when (i) { is androidx.compose.foundation.interaction.PressInteraction.Press -> s.value = true; is androidx.compose.foundation.interaction.PressInteraction.Release, is androidx.compose.foundation.interaction.PressInteraction.Cancel -> s.value = false }
        }
    }
    return s
}

@Composable
private fun AppGrid(
    apps: List<AppEntry>,
    cols: Int,
    unlockSec: Float,
    unlockArmed: Boolean,
    jiggleMode: Boolean,
    isDraggingActive: Boolean,
    draggedPkgs: Set<String>,
    open: (AppEntry, Rect) -> Unit,
    menu: (AppEntry) -> Unit,
    onRemove: (AppEntry) -> Unit,
    onStackTap: (AppEntry) -> Unit,
    onDragStart: (AppEntry, Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        apps.chunked(cols).forEachIndexed { rowIdx, row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                row.forEachIndexed { colIdx, a ->
                    val dxNorm = 0.45f + colIdx * 0.28f
                    val dyNorm = 0.20f + rowIdx * 0.35f
                    val boost = 0.65f + colIdx * 0.22f + rowIdx * 0.12f
                    val delay = 0.03f + colIdx * 0.02f + rowIdx * 0.025f
                    AppIcon(
                        a, 58.dp, true,
                        onOpen = { rect -> open(a, rect) },
                        onMenu = { menu(a) },
                        modifier = Modifier.unlockFly(unlockSec, unlockArmed, dxNorm, dyNorm, boost, delaySec = delay, omega = 17.5f - colIdx * 0.6f, zeta = 0.72f),
                        jiggle = jiggleMode,
                        isDraggingActive = isDraggingActive,
                        hiddenInDrag = a.pkg in draggedPkgs,
                        onRemove = { onRemove(a) },
                        onStackTap = { onStackTap(a) },
                        onDragStart = { p -> onDragStart(a, p) },
                        onDrag = onDrag,
                        onDragEnd = onDragEnd,
                        onDragCancel = onDragCancel,
                    )
                }
                repeat(cols - row.size) { Spacer(Modifier.width(80.dp)) }
            }
        }
        if (apps.isEmpty()) Text("Swipe down for App Library and drag apps here.", style = body(12, 600), color = TextLo, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
    }
}

@Composable
private fun Dock(
    apps: List<AppEntry>,
    wide: Boolean,
    modifier: Modifier = Modifier,
    jiggleMode: Boolean,
    isDraggingActive: Boolean,
    draggedPkgs: Set<String>,
    open: (AppEntry, Rect) -> Unit,
    menu: (AppEntry) -> Unit,
    onRemove: (AppEntry) -> Unit,
    onStackTap: (AppEntry) -> Unit,
    onDragStart: (AppEntry, Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    onDrawer: () -> Unit,
) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Row(Modifier.glass(30.dp).padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(if (wide) 12.dp else 6.dp), verticalAlignment = Alignment.CenterVertically) {
            apps.take(if (wide) 8 else 4).forEach { a ->
                AppIcon(
                    a, if (wide) 58.dp else 50.dp, false,
                    onOpen = { rect -> open(a, rect) },
                    onMenu = { menu(a) },
                    jiggle = jiggleMode,
                    isDraggingActive = isDraggingActive,
                    hiddenInDrag = a.pkg in draggedPkgs,
                    onRemove = { onRemove(a) },
                    onStackTap = { onStackTap(a) },
                    onDragStart = { p -> onDragStart(a, p) },
                    onDrag = onDrag,
                    onDragEnd = onDragEnd,
                    onDragCancel = onDragCancel,
                )
            }
            Box(Modifier.size(if (wide) 58.dp else 50.dp).glass(16.dp).clickable(onClick = onDrawer), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Apps, "App Library", tint = TextHi, modifier = Modifier.size(28.dp))
            }
        }
    }
}

// ---------------- iOS App Library (Swipe-Down) ----------------
@Composable
private fun AppLibraryDrawer(
    apps: List<AppEntry>,
    homeApps: List<AppEntry>,
    dockApps: List<AppEntry>,
    wide: Boolean,
    open: (AppEntry, Rect) -> Unit,
    menu: (AppEntry) -> Unit,
    onDragStart: (AppEntry, Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    onClose: () -> Unit,
) {
    var searchMode by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var expandedCategory by remember { mutableStateOf<AppLibraryCategory?>(null) }

    BackHandler(enabled = expandedCategory != null || searchMode) {
        when {
            expandedCategory != null -> expandedCategory = null
            searchMode -> { query = ""; searchMode = false }
        }
    }

    // Build smart iOS-style categories automatically from installed apps
    val categories = remember(apps, homeApps, dockApps) {
        val list = mutableListOf<AppLibraryCategory>()
        val suggestions = (homeApps + dockApps + apps).distinctBy { it.pkg }.take(7)
        if (suggestions.isNotEmpty()) list += AppLibraryCategory("Suggestions", suggestions)

        val recent = apps.sortedByDescending { it.firstInstallTime }.take(7)
        if (recent.isNotEmpty()) list += AppLibraryCategory("Recently Added", recent)

        val order = listOf("Study & Reading", "Productivity", "Utilities", "Entertainment", "Social", "Creativity", "Other")
        val grouped = apps.groupBy { it.category }
        order.forEach { catName ->
            val items = grouped[catName].orEmpty()
            if (items.isNotEmpty()) list += AppLibraryCategory(catName, items)
        }
        list
    }

    Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
        Column(Modifier.fillMaxSize().padding(horizontal = if (wide) 44.dp else 18.dp, vertical = 12.dp)) {
            // Top pill search bar ("Q App Library" + Cancel in search mode)
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val barModifier = if (wide) Modifier.widthIn(max = 480.dp).weight(1f, fill = false) else Modifier.weight(1f)
                Row(
                    barModifier
                        .height(46.dp)
                        .clip(CircleShape)
                        .background(Color(0x5218264A))
                        .border(1.dp, Color(0x66FFFFFF), CircleShape)
                        .clickable(enabled = !searchMode) { searchMode = true }
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (searchMode) Arrangement.Start else Arrangement.Center,
                ) {
                    Icon(Icons.Rounded.Search, null, tint = TextLo, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    if (searchMode) {
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = body(15, 600).copy(color = TextHi),
                            cursorBrush = SolidColor(IosBlue),
                            modifier = Modifier.weight(1f),
                            decorationBox = { inner ->
                                if (query.isEmpty()) Text("App Library", style = body(15, 600), color = TextLo)
                                inner()
                            },
                        )
                        if (query.isNotEmpty()) {
                            Icon(
                                Icons.Rounded.Cancel,
                                "Clear",
                                tint = TextLo,
                                modifier = Modifier.size(18.dp).clickable { query = "" },
                            )
                        }
                    } else {
                        Text("App Library", style = body(15, 600), color = TextHi.copy(alpha = 0.88f))
                    }
                }
                AnimatedVisibility(visible = searchMode) {
                    Text(
                        "Cancel",
                        style = body(15, 700),
                        color = TextHi,
                        modifier = Modifier
                            .padding(start = 14.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { query = ""; searchMode = false }
                            .padding(horizontal = 6.dp, vertical = 8.dp),
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            // Crossfade between Smart Category Folders Grid and A-Z Alphabetical List
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (!searchMode) {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(if (wide) 4 else 2),
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(22.dp),
                        horizontalArrangement = Arrangement.spacedBy(if (wide) 28.dp else 18.dp),
                        contentPadding = PaddingValues(bottom = 14.dp),
                    ) {
                        items(categories, key = { it.title }) { cat ->
                            CategoryFolderCard(
                                category = cat,
                                onOpenApp = open,
                                onMenuApp = menu,
                                onExpand = { expandedCategory = cat },
                                onDragStart = onDragStart,
                                onDrag = onDrag,
                                onDragEnd = onDragEnd,
                                onDragCancel = onDragCancel,
                            )
                        }
                    }
                } else {
                    AppLibraryAlphaList(
                        apps = apps,
                        query = query,
                        wide = wide,
                        open = open,
                        menu = menu,
                        onDragStart = onDragStart,
                        onDrag = onDrag,
                        onDragEnd = onDragEnd,
                        onDragCancel = onDragCancel,
                    )
                }
            }

            // Bottom swipe-up / tap handle bar to return smoothly to Home
            Box(
                Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        var totalDy = 0f
                        detectVerticalDragGestures(
                            onDragStart = { totalDy = 0f },
                            onVerticalDrag = { _, dragAmount ->
                                totalDy += dragAmount
                                if (totalDy < -48f) onClose()
                            },
                        )
                    }
                    .clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, onClick = onClose)
                    .padding(top = 6.dp, bottom = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.width(44.dp).height(4.dp).clip(CircleShape).background(Color(0x88FFFFFF)))
                    Spacer(Modifier.height(4.dp))
                    Text("Swipe up or tap to return Home", style = body(10, 600), color = TextLo)
                }
            }
        }

        // Expanded Category Folder zoomed frosted-glass popover
        AnimatedVisibility(
            visible = expandedCategory != null,
            enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.86f, animationSpec = spring(0.75f, 420f)),
            exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.88f),
        ) {
            expandedCategory?.let { cat ->
                ExpandedCategoryOverlay(
                    category = cat,
                    wide = wide,
                    open = { a, rect -> expandedCategory = null; open(a, rect) },
                    menu = menu,
                    onDragStart = { a, p -> expandedCategory = null; onDragStart(a, p) },
                    onDrag = onDrag,
                    onDragEnd = onDragEnd,
                    onDragCancel = onDragCancel,
                    onDismiss = { expandedCategory = null },
                )
            }
        }
    }
}

@Composable
private fun CategoryFolderCard(
    category: AppLibraryCategory,
    onOpenApp: (AppEntry, Rect) -> Unit,
    onMenuApp: (AppEntry) -> Unit,
    onExpand: () -> Unit,
    onDragStart: (AppEntry, Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
) {
    val bigApps = category.apps.take(3)
    val overflow = category.apps.drop(3)

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(30.dp))
                .background(Color(0x47162447))
                .border(1.dp, Color(0x55FFFFFF), RoundedCornerShape(30.dp))
                .padding(12.dp)
        ) {
            val cellSize = ((maxWidth - 10.dp) / 2f).coerceAtLeast(36.dp)
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        bigApps.getOrNull(0)?.let { a ->
                            FolderBigIcon(a, cellSize, onOpenApp, onMenuApp, onDragStart, onDrag, onDragEnd, onDragCancel)
                        }
                    }
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        bigApps.getOrNull(1)?.let { a ->
                            FolderBigIcon(a, cellSize, onOpenApp, onMenuApp, onDragStart, onDrag, onDragEnd, onDragCancel)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        bigApps.getOrNull(2)?.let { a ->
                            FolderBigIcon(a, cellSize, onOpenApp, onMenuApp, onDragStart, onDrag, onDragEnd, onDragCancel)
                        }
                    }
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        when {
                            overflow.size == 1 -> {
                                FolderBigIcon(overflow[0], cellSize, onOpenApp, onMenuApp, onDragStart, onDrag, onDragEnd, onDragCancel)
                            }
                            overflow.size > 1 -> {
                                MiniAppCluster(overflow.take(4), onClick = onExpand)
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            category.title,
            style = body(12, 700),
            color = TextHi,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun FolderBigIcon(
    a: AppEntry,
    size: Dp,
    onOpen: (AppEntry, Rect) -> Unit,
    onMenu: (AppEntry) -> Unit,
    onDragStart: (AppEntry, Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
) {
    val ctx = LocalContext.current
    val bmp by produceState<android.graphics.Bitmap?>(null, a.pkg) { value = AppIcons.icon(ctx, a) }
    var boxPos by remember { mutableStateOf(Offset.Zero) }
    var boxSize by remember { mutableStateOf(Size(96f, 96f)) }
    val latestOpen by rememberUpdatedState(onOpen)
    val latestStart by rememberUpdatedState(onDragStart)
    val latestDrag by rememberUpdatedState(onDrag)
    val latestEnd by rememberUpdatedState(onDragEnd)
    val latestCancel by rememberUpdatedState(onDragCancel)

    Box(
        Modifier
            .size(size)
            .glass(size * 0.26f)
            .onGloballyPositioned {
                boxPos = it.positionInRoot()
                boxSize = it.size.toSize()
            }
            .clickable { latestOpen(a, Rect(boxPos, boxSize)) }
            .pointerInput(a.pkg) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { local -> latestStart(a, boxPos + local) },
                    onDragEnd = { latestEnd() },
                    onDragCancel = { latestCancel() },
                    onDrag = { change, amount ->
                        change.consume()
                        latestDrag(amount)
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        bmp?.let { Image(it.asImageBitmap(), a.label, Modifier.fillMaxSize(0.80f)) }
    }
}

@Composable
private fun MiniAppCluster(apps: List<AppEntry>, onClick: () -> Unit) {
    val ctx = LocalContext.current
    Column(
        Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(2.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (row in 0 until 2) {
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (col in 0 until 2) {
                    val app = apps.getOrNull(row * 2 + col)
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (app != null) Color(0x4D1B2A52) else Color.Transparent)
                            .border(if (app != null) 0.5.dp else 0.dp, if (app != null) Color(0x44FFFFFF) else Color.Transparent, RoundedCornerShape(7.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (app != null) {
                            val bmp by produceState<android.graphics.Bitmap?>(null, app.pkg) { value = AppIcons.icon(ctx, app, 72) }
                            bmp?.let { Image(it.asImageBitmap(), app.label, Modifier.fillMaxSize(0.82f)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpandedCategoryOverlay(
    category: AppLibraryCategory,
    wide: Boolean,
    open: (AppEntry, Rect) -> Unit,
    menu: (AppEntry) -> Unit,
    onDragStart: (AppEntry, Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0x99060A16))
            .clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .widthIn(max = if (wide) 520.dp else 340.dp)
                .padding(20.dp)
                .clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) {},
        ) {
            Text(category.title, style = body(22, 800), color = TextHi)
            Spacer(Modifier.height(14.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = if (wide) 360.dp else 440.dp)
                    .clip(RoundedCornerShape(34.dp))
                    .background(Color(0xD9142040))
                    .border(1.2.dp, Color(0x66FFFFFF), RoundedCornerShape(34.dp))
                    .padding(20.dp)
            ) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(if (wide) 4 else 3),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(category.apps, key = { it.pkg + it.activity }) { a ->
                        Box(contentAlignment = Alignment.Center) {
                            AppIcon(
                                a, 58.dp, true,
                                onOpen = { rect -> open(a, rect) },
                                onMenu = { menu(a) },
                                onDragStart = { p -> onDragStart(a, p) },
                                onDrag = onDrag,
                                onDragEnd = onDragEnd,
                                onDragCancel = onDragCancel,
                            )
                        }
                    }
                }
            }
        }
    }
}

private sealed class AlphaRow {
    data class Header(val letter: String) : AlphaRow()
    data class Item(val app: AppEntry) : AlphaRow()
}

@Composable
private fun AppLibraryAlphaList(
    apps: List<AppEntry>,
    query: String,
    wide: Boolean,
    open: (AppEntry, Rect) -> Unit,
    menu: (AppEntry) -> Unit,
    onDragStart: (AppEntry, Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
) {
    val ctx = LocalContext.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val alphabet = remember { ('A'..'Z').map { it.toString() } }

    val filtered = remember(apps, query) {
        if (query.isBlank()) apps else apps.filter { it.label.contains(query, ignoreCase = true) }
    }
    val rows = remember(filtered) {
        val out = mutableListOf<AlphaRow>()
        var lastLetter: String? = null
        filtered.forEach { a ->
            val first = a.label.firstOrNull()?.uppercaseChar()
            val letter = if (first != null && first in 'A'..'Z') first.toString() else "#"
            if (letter != lastLetter) {
                out += AlphaRow.Header(letter)
                lastLetter = letter
            }
            out += AlphaRow.Item(a)
        }
        out
    }
    val letterIndexMap = remember(rows) {
        val map = mutableMapOf<String, Int>()
        rows.forEachIndexed { idx, r -> if (r is AlphaRow.Header && r.letter !in map) map[r.letter] = idx }
        map
    }

    var activeLetter by remember { mutableStateOf<String?>(null) }
    var scrubberHeightPx by remember { mutableFloatStateOf(1f) }

    fun jumpToLetter(letter: String) {
        activeLetter = letter
        val exact = letterIndexMap[letter]
        val target = exact ?: letterIndexMap.entries.firstOrNull { it.key >= letter }?.value
        if (target != null) {
            scope.launch { listState.scrollToItem(target) }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxSize()
                .widthIn(max = if (wide) 560.dp else 999.dp)
                .align(Alignment.Center),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                contentPadding = PaddingValues(bottom = 16.dp, end = 8.dp),
            ) {
                items(
                    rows,
                    key = {
                        when (it) {
                            is AlphaRow.Header -> "hdr_${it.letter}"
                            is AlphaRow.Item -> "app_${it.app.pkg}_${it.app.activity}"
                        }
                    },
                ) { row ->
                    when (row) {
                        is AlphaRow.Header -> {
                            Column(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp)) {
                                Text(row.letter, style = body(12, 800), color = Color(0xFFB3C7EC))
                                Spacer(Modifier.height(4.dp))
                                Box(Modifier.fillMaxWidth().height(0.8.dp).background(Color(0x24FFFFFF)))
                            }
                        }
                        is AlphaRow.Item -> {
                            val a = row.app
                            val bmp by produceState<android.graphics.Bitmap?>(null, a.pkg) { value = AppIcons.icon(ctx, a, 108) }
                            var rowPos by remember { mutableStateOf(Offset.Zero) }
                            var rowSize by remember { mutableStateOf(Size(96f, 96f)) }
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .onGloballyPositioned {
                                        rowPos = it.positionInRoot()
                                        rowSize = it.size.toSize()
                                    }
                                    .clickable { open(a, Rect(rowPos, Size(rowSize.height, rowSize.height))) }
                                    .pointerInput(a.pkg) {
                                        detectDragGesturesAfterLongPress(
                                            onDragStart = { local -> onDragStart(a, rowPos + local) },
                                            onDragEnd = { onDragEnd() },
                                            onDragCancel = { onDragCancel() },
                                            onDrag = { change, amount ->
                                                change.consume()
                                                onDrag(amount)
                                            },
                                        )
                                    }
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(Modifier.size(42.dp).glass(12.dp), contentAlignment = Alignment.Center) {
                                    bmp?.let { Image(it.asImageBitmap(), a.label, Modifier.fillMaxSize(0.80f)) }
                                }
                                Spacer(Modifier.width(14.dp))
                                Text(a.label, style = body(15, 600), color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Box(Modifier.fillMaxWidth().padding(start = 58.dp).height(0.6.dp).background(Color(0x1CFFFFFF)))
                        }
                    }
                }
            }

            // Right-edge draggable A-Z Index Scrubber
            if (query.isBlank()) {
                Column(
                    Modifier
                        .fillMaxHeight()
                        .padding(vertical = 4.dp)
                        .width(24.dp)
                        .clip(CircleShape)
                        .background(Color(0x28FFFFFF))
                        .border(0.8.dp, Color(0x38FFFFFF), CircleShape)
                        .onSizeChanged { scrubberHeightPx = it.height.toFloat().coerceAtLeast(1f) }
                        .pointerInput(alphabet, letterIndexMap) {
                            detectTapGestures { offset ->
                                val idx = ((offset.y / scrubberHeightPx) * alphabet.size).toInt().coerceIn(0, alphabet.lastIndex)
                                jumpToLetter(alphabet[idx])
                                scope.launch { delay(550); activeLetter = null }
                            }
                        }
                        .pointerInput(alphabet, letterIndexMap) {
                            detectVerticalDragGestures(
                                onDragEnd = { activeLetter = null },
                                onDragCancel = { activeLetter = null },
                                onVerticalDrag = { change, _ ->
                                    change.consume()
                                    val idx = ((change.position.y / scrubberHeightPx) * alphabet.size).toInt().coerceIn(0, alphabet.lastIndex)
                                    jumpToLetter(alphabet[idx])
                                },
                            )
                        }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceEvenly,
                ) {
                    alphabet.forEach { ch ->
                        val isSel = activeLetter == ch
                        Box(
                            Modifier
                                .size(15.dp)
                                .clip(CircleShape)
                                .background(if (isSel) IosBlue else Color.Transparent),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                ch,
                                style = body(9, if (isSel) 800 else 700),
                                color = if (isSel) Color.White else TextLo,
                            )
                        }
                    }
                }
            }
        }

        // Floating blue glass letter pill while scrubbing A-Z
        activeLetter?.let { ch ->
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = if (wide) 120.dp else 44.dp)
                    .size(48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(IosBlue.copy(alpha = 0.92f))
                    .border(1.5.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(ch, style = body(22, 800), color = Color.White)
            }
        }
    }
}

@Composable
private fun AppMenu(
    a: AppEntry,
    s: com.focusos.app.data.Settings,
    wide: Boolean,
    currentPage: Int,
    onEditHome: () -> Unit,
    onClose: () -> Unit,
) {
    val ctx = LocalContext.current
    val onHome = a.pkg in s.homeApps; val onDock = a.pkg in s.dockApps
    Box(Modifier.fillMaxSize().background(Color(0x80000000)).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, onClick = onClose), contentAlignment = Alignment.Center) {
        Column(
            Modifier.width(290.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xE6162447)).border(1.dp, GlassLine, RoundedCornerShape(24.dp))
                .verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) { AppIcon(a, 44.dp, false, { _ -> }, {}); Text(a.label, style = body(16, 800), color = TextHi, maxLines = 1) }
            Spacer(Modifier.height(4.dp))
            fun item(icon: androidx.compose.ui.graphics.vector.ImageVector, t: String, f: () -> Unit): @Composable () -> Unit = {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { f(); onClose() }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, null, tint = TextHi); Spacer(Modifier.width(12.dp)); Text(t, style = body(15, 700), color = TextHi)
                }
            }
            item(Icons.Rounded.GridView, "Edit Home Screen") { onEditHome() }()
            if (currentPage > 0 && currentPage - 1 in s.extraPages.indices) {
                val idx = currentPage - 1
                val onThisPage = a.pkg in s.extraPages[idx]
                if (onDock && !onThisPage) {
                    item(Icons.Rounded.PostAdd, "Move from dock to Page ${currentPage + 1}") {
                        Store.updateSettings { st ->
                            st.copy(
                                dockApps = st.dockApps - a.pkg,
                                extraPages = st.extraPages.mapIndexed { i, list -> if (i == idx) (list + a.pkg).distinct() else list },
                            )
                        }
                    }()
                }
                item(
                    if (onThisPage) Icons.Rounded.RemoveCircleOutline else Icons.Rounded.AddCircleOutline,
                    if (onThisPage) "Remove from Page ${currentPage + 1}" else "Add to Page ${currentPage + 1}",
                ) {
                    Store.updateSettings { st ->
                        st.copy(extraPages = st.extraPages.mapIndexed { i, list ->
                            if (i == idx) (if (onThisPage) list - a.pkg else (list + a.pkg).distinct()) else list
                        })
                    }
                }()
            } else if (s.extraPages.isNotEmpty()) {
                s.extraPages.forEachIndexed { idx, pageList ->
                    val onPage = a.pkg in pageList
                    if (onDock && !onPage) {
                        item(Icons.Rounded.PostAdd, "Move from dock to Page ${idx + 2}") {
                            Store.updateSettings { st ->
                                st.copy(
                                    dockApps = st.dockApps - a.pkg,
                                    extraPages = st.extraPages.mapIndexed { i, list -> if (i == idx) (list + a.pkg).distinct() else list },
                                )
                            }
                        }()
                    }
                    item(
                        if (onPage) Icons.Rounded.RemoveCircleOutline else Icons.Rounded.PostAdd,
                        if (onPage) "Remove from Page ${idx + 2}" else "Add to Page ${idx + 2}",
                    ) {
                        Store.updateSettings { st ->
                            st.copy(extraPages = st.extraPages.mapIndexed { i, list ->
                                if (i == idx) (if (onPage) list - a.pkg else (list + a.pkg).distinct()) else list
                            })
                        }
                    }()
                }
            }
            item(if (onHome) Icons.Rounded.RemoveCircleOutline else Icons.Rounded.AddCircleOutline, if (onHome) "Remove from home" else "Add to home") {
                Store.updateSettings { it.copy(homeApps = if (onHome) it.homeApps - a.pkg else (it.homeApps + a.pkg).take(if (wide) 15 else 12)) }
            }()
            item(if (onDock) Icons.Rounded.RemoveCircleOutline else Icons.Rounded.Dock, if (onDock) "Remove from dock" else "Add to dock") {
                Store.updateSettings { it.copy(dockApps = if (onDock) it.dockApps - a.pkg else (it.dockApps + a.pkg).takeLast(if (wide) 8 else 4)) }
            }()
            item(Icons.Rounded.Info, "App info") { runCatching { ctx.startActivity(Intent(AS.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${a.pkg}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }()
            item(Icons.Rounded.SwapHoriz, "Switch home screen") { runCatching { ctx.startActivity(Intent(AS.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }()
        }
    }
}

@Composable
private fun WallpaperMenu(pick: () -> Unit, onEditHome: () -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    Box(Modifier.fillMaxSize().background(Color(0x80000000)).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, onClick = onClose), contentAlignment = Alignment.Center) {
        Column(Modifier.width(280.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xE6162447)).border(1.dp, GlassLine, RoundedCornerShape(24.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Home screen", style = body(16, 800), color = TextHi)
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onClose(); onEditHome() }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.GridView, null, tint = TextHi); Spacer(Modifier.width(12.dp)); Text("Edit Home Screen", style = body(15, 700), color = TextHi)
            }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onClose(); pick() }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Wallpaper, null, tint = TextHi); Spacer(Modifier.width(12.dp)); Text("Choose wallpaper", style = body(15, 700), color = TextHi)
            }
            if (Wallpaper.has(ctx)) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { Wallpaper.reset(ctx); onClose() }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.RestartAlt, null, tint = TextHi); Spacer(Modifier.width(12.dp)); Text("Use the snowy valley", style = body(15, 700), color = TextHi)
            }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { runCatching { ctx.startActivity(Intent(AS.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }; onClose() }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.SwapHoriz, null, tint = TextHi); Spacer(Modifier.width(12.dp)); Text("Switch home screen", style = body(15, 700), color = TextHi)
            }
        }
    }
}

// ---------------- wallpaper ----------------
/** Moonlit snowy valley with a warm cabin, drifting snow and a soft aurora. */
@Composable
fun SnowNight(modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "snow")
    val fall by t.animateFloat(0f, 1f, infiniteRepeatable(tween(14000, easing = LinearEasing)), label = "f")
    val aur by t.animateFloat(0f, 1f, infiniteRepeatable(tween(9000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "a")
    val flakes = remember { List(70) { floatArrayOf(Math.random().toFloat(), Math.random().toFloat(), 1.5f + Math.random().toFloat() * 3f, Math.random().toFloat()) } }
    val stars = remember { List(60) { floatArrayOf(Math.random().toFloat(), Math.random().toFloat() * 0.45f, Math.random().toFloat()) } }
    Canvas(modifier) {
        val w = size.width; val h = size.height
        drawRect(Brush.verticalGradient(listOf(Color(0xFF0A1230), Color(0xFF26315A), Color(0xFF4A4F78), Color(0xFF6D6A8E))))
        // aurora
        drawOval(Brush.radialGradient(listOf(Color(0x557FA8FF), Color.Transparent), Offset(w * (0.55f + 0.1f * aur), h * 0.28f), w * 0.6f), Offset(-w * 0.1f, h * 0.05f), Size(w * 1.3f, h * 0.45f))
        stars.forEach { s -> drawCircle(Color.White.copy(alpha = 0.3f + 0.6f * ((s[2] + fall * 3) % 1f).let { kotlin.math.abs(it - 0.5f) * 2 }), 1.6f, Offset(s[0] * w, s[1] * h)) }
        drawCircle(Color(0x33FFF6D8), h * 0.04f, Offset(w * 0.88f, h * 0.06f)); drawCircle(Color(0xFFFFF6D8), h * 0.018f, Offset(w * 0.88f, h * 0.06f))
        fun mtn(pts: List<Pair<Float, Float>>, c: Brush) { val p = Path(); p.moveTo(0f, h); pts.forEach { (x, y) -> p.lineTo(x * w, y * h) }; p.lineTo(w, h); p.close(); drawPath(p, c) }
        mtn(listOf(0f to .5f, .12f to .36f, .22f to .44f, .36f to .3f, .5f to .42f, .62f to .29f, .78f to .4f, .9f to .33f, 1f to .4f), Brush.verticalGradient(listOf(Color(0xFFCDD2E6), Color(0xFF5E6588)), h * .28f, h * .6f))
        mtn(listOf(0f to .6f, .18f to .5f, .3f to .56f, .45f to .47f, .6f to .58f, .75f to .5f, .9f to .57f, 1f to .52f), Brush.verticalGradient(listOf(Color(0xFFAEB4CF), Color(0xFF3E4566)), h * .46f, h * .7f))
        drawRect(Brush.verticalGradient(listOf(Color(0xFF6E7899), Color(0xFF9AA3C0)), h * .66f, h), Offset(0f, h * .66f), Size(w, h * .34f))
        // pines
        fun pine(x: Float, base: Float, ph: Float) {
            val pw = ph * 0.42f
            for (k in 0 until 4) { val y0 = base - ph * k / 4.5f; val p = Path(); p.moveTo(x - pw * (1 - k * .2f) / 2, y0); p.lineTo(x, y0 - ph * .42f); p.lineTo(x + pw * (1 - k * .2f) / 2, y0); p.close(); drawPath(p, Color(0xFF14203A)) }
        }
        listOf(.04f to .2f, .09f to .15f, .14f to .22f, .3f to .12f, .7f to .14f, .8f to .2f, .86f to .16f, .93f to .23f, .98f to .17f).forEach { (x, s) -> pine(x * w, h * .72f, h * s * .55f) }
        // cabin with warm window
        val cx = w * .24f; val cy = h * .71f; val cw = w * .09f
        drawRect(Color(0xFF3A2A28), Offset(cx, cy - cw * .45f), Size(cw, cw * .45f))
        val roof = Path(); roof.moveTo(cx - cw * .12f, cy - cw * .45f); roof.lineTo(cx + cw / 2, cy - cw * .85f); roof.lineTo(cx + cw * 1.12f, cy - cw * .45f); roof.close(); drawPath(roof, Color(0xFFF2F4FB))
        drawRect(Color(0xFFFFC070), Offset(cx + cw * .2f, cy - cw * .32f), Size(cw * .18f, cw * .14f)); drawRect(Color(0xFFFFC070), Offset(cx + cw * .6f, cy - cw * .32f), Size(cw * .18f, cw * .14f))
        drawCircle(Brush.radialGradient(listOf(Color(0x55FFC070), Color.Transparent), Offset(cx + cw / 2, cy - cw * .25f), cw * 1.3f), cw * 1.3f, Offset(cx + cw / 2, cy - cw * .25f))
        // snow
        flakes.forEach { f -> val y = ((f[1] + fall * (0.6f + f[3])) % 1f) * h; val x = f[0] * w + sin((fall * 6 + f[3] * 10).toDouble()).toFloat() * 12f; drawCircle(Color.White.copy(alpha = 0.75f), f[2], Offset(x, y)) }
    }
}
