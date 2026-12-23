package com.despertar.gameturbo.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.despertar.gameturbo.DespertarApp
import com.despertar.gameturbo.R
import com.despertar.gameturbo.core.TelemetryEngine
import com.despertar.gameturbo.data.MonitorStyle
import com.despertar.gameturbo.data.SidebarCategory
import com.despertar.gameturbo.data.SidebarSide
import com.despertar.gameturbo.data.TelemetrySnapshot
import com.despertar.gameturbo.ui.MainActivity
import com.despertar.gameturbo.ui.OverlaySubpanelBuilder
import com.despertar.gameturbo.ui.views.CyberFrameLayout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

class DespertarOverlayService : Service() {

    private lateinit var wm: WindowManager
    private lateinit var telemetryEngine: TelemetryEngine
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var telemetryJob: Job? = null
    private var latestSnapshot: TelemetrySnapshot? = null
    private val prefs get() = DespertarApp.instance.prefs

    private var orbView: View? = null
    private var orbParams: WindowManager.LayoutParams? = null

    private var sidebarView: View? = null
    private var sidebarParams: WindowManager.LayoutParams? = null
    private var sidebarExpanded = false
    private var currentSubCategory: SidebarCategory? = null

    private var monitorView: View? = null
    private var monitorParams: WindowManager.LayoutParams? = null

    private var touchLockView: View? = null

    private var webWinView: View? = null
    private var webWinParams: WindowManager.LayoutParams? = null
    private var webWinMinimized = false
    private var webWinMaximized = false
    private var savedWebW = 0
    private var savedWebH = 0

    private lateinit var subpanelBuilder: OverlaySubpanelBuilder
    private val handler = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        telemetryEngine = TelemetryEngine(this)
        subpanelBuilder = OverlaySubpanelBuilder(
            context = this,
            scope = serviceScope,
            onRefreshConfig = { applyAllConfigs() },
            onToggleTouchLock = { showTouchLock() },
            onOpenFloatingWeb = { title, url -> openFloatingWebWindow(title, url) },
            onCollapseSidebar = { collapseSidebar() },
            latestTelemetry = { latestSnapshot }
        )

        startForegroundNotification()
        if (Settings.canDrawOverlays(this)) {
            setupOrbOverlay()
            applyMonitorOverlay()
            startTelemetryLoop()
        } else {
            Toast.makeText(this, "Se requiere permiso de superposición para DESPERTAR.", Toast.LENGTH_LONG).show()
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_OPEN_SIDEBAR -> expandSidebar()
            ACTION_COLLAPSE_SIDEBAR -> collapseSidebar()
            ACTION_REFRESH_CONFIG -> applyAllConfigs()
            ACTION_TOGGLE_TOUCH_LOCK -> showTouchLock()
            ACTION_OPEN_WEB_WINDOW -> {
                val title = intent.getStringExtra(EXTRA_TITLE) ?: "Mini-Ventana"
                val url = intent.getStringExtra(EXTRA_URL) ?: "https://www.google.com"
                openFloatingWebWindow(title, url)
            }
            ACTION_SHOW_MONITOR -> {
                prefs.saveMonitorConfig(prefs.getMonitorConfig().copy(enabled = true))
                applyMonitorOverlay()
            }
        }
        return START_STICKY
    }

    private fun startForegroundNotification() {
        val openAppPi = PendingIntent.getActivity(
            this, 1,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val togglePi = PendingIntent.getService(
            this, 2,
            Intent(this, DespertarOverlayService::class.java).apply { action = ACTION_OPEN_SIDEBAR },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopPi = PendingIntent.getService(
            this, 3,
            Intent(this, DespertarOverlayService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif: Notification = NotificationCompat.Builder(this, DespertarApp.CHANNEL_OVERLAY)
            .setSmallIcon(R.drawable.ic_stat_despertar)
            .setContentTitle("DESPERTAR • Game Turbo activo")
            .setContentText("AWAKEN YOUR POWER — Barra flotante y monitor listos")
            .setContentIntent(openAppPi)
            .setOngoing(true)
            .setSilent(true)
            .addAction(0, "Abrir barra", togglePi)
            .addAction(0, "Detener", stopPi)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun overlayType(): Int = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY

    @SuppressLint("ClickableViewAccessibility")
    private fun setupOrbOverlay() {
        if (orbView != null) return
        val view = LayoutInflater.from(this).inflate(R.layout.overlay_floating_orb, null)
        val side = prefs.sidebarSide
        val sizePx = dp(48)
        val params = WindowManager.LayoutParams(
            sizePx, sizePx,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = (if (side == SidebarSide.LEFT) Gravity.START else Gravity.END) or Gravity.TOP
            x = dp(6)
            y = prefs.indicatorY.coerceIn(dp(40), resources.displayMetrics.heightPixels - dp(120))
        }

        var downY = 0f
        var startY = 0
        var dragged = false

        view.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downY = ev.rawY
                    startY = params.y
                    dragged = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = (ev.rawY - downY).toInt()
                    if (abs(dy) > dp(6)) {
                        dragged = true
                        params.y = (startY + dy).coerceIn(dp(24), resources.displayMetrics.heightPixels - dp(80))
                        runCatching { wm.updateViewLayout(view, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (dragged) {
                        prefs.indicatorY = params.y
                    } else {
                        expandSidebar()
                    }
                    true
                }
                else -> false
            }
        }

        orbView = view
        orbParams = params
        view.visibility = if (prefs.showCollapsedIndicator) View.VISIBLE else View.GONE
        runCatching { wm.addView(view, params) }
    }

    private fun expandSidebar() {
        if (sidebarExpanded) return
        if (!Settings.canDrawOverlays(this)) return

        orbView?.visibility = View.GONE
        if (sidebarView == null) buildSidebarView()

        val side = prefs.sidebarSide
        val view = sidebarView ?: return
        val params = sidebarParams ?: return

        params.gravity = (if (side == SidebarSide.LEFT) Gravity.START else Gravity.END) or Gravity.CENTER_VERTICAL
        applySidebarSideOrder(view, side)
        applySidebarOpacity(view)
        showMenuList(view)

        if (view.parent == null) {
            runCatching { wm.addView(view, params) }
        } else {
            runCatching { wm.updateViewLayout(view, params) }
        }

        val slideFrom = if (side == SidebarSide.LEFT) -dp(320).toFloat() else dp(320).toFloat()
        view.translationX = slideFrom
        view.alpha = 0f
        view.visibility = View.VISIBLE
        view.animate()
            .translationX(0f)
            .alpha(1f)
            .setDuration(260)
            .setInterpolator(OvershootInterpolator(0.75f))
            .start()

        sidebarExpanded = true
        updateTelemetryViews(latestSnapshot)
    }

    private fun collapseSidebar() {
        if (!sidebarExpanded) return
        val view = sidebarView ?: return
        val side = prefs.sidebarSide
        val slideTo = if (side == SidebarSide.LEFT) -dp(320).toFloat() else dp(320).toFloat()
        view.animate()
            .translationX(slideTo)
            .alpha(0f)
            .setDuration(190)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                view.visibility = View.GONE
                if (prefs.showCollapsedIndicator) {
                    orbView?.visibility = View.VISIBLE
                }
            }
            .start()
        sidebarExpanded = false
    }

    private fun buildSidebarView() {
        val view = LayoutInflater.from(this).inflate(R.layout.overlay_sidebar, null)
        val flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
            if (prefs.keepScreenOnOverlay) WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON else 0

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = (if (prefs.sidebarSide == SidebarSide.LEFT) Gravity.START else Gravity.END) or Gravity.CENTER_VERTICAL
            x = dp(4)
        }

        // Collapse handle & header buttons
        view.findViewById<View>(R.id.sidebarCollapseTab).setOnClickListener { collapseSidebar() }
        view.findViewById<ImageButton>(R.id.btnHeaderClose).setOnClickListener { collapseSidebar() }
        view.findViewById<ImageButton>(R.id.btnHeaderSettings).setOnClickListener {
            openSubpanel(view, SidebarCategory.SETTINGS)
        }
        view.findViewById<ImageButton>(R.id.btnBackMenu).setOnClickListener { showMenuList(view) }

        // Outer icon rail actions (matches reference image)
        view.findViewById<ImageButton>(R.id.railBtnProfiles).setOnClickListener {
            openSubpanel(view, SidebarCategory.PROFILES)
            highlightRail(view, R.id.railBtnProfiles)
        }
        view.findViewById<ImageButton>(R.id.railBtnPerf).setOnClickListener {
            openSubpanel(view, SidebarCategory.PERFORMANCE)
            highlightRail(view, R.id.railBtnPerf)
        }
        view.findViewById<ImageButton>(R.id.railBtnPopup).setOnClickListener {
            openSubpanel(view, SidebarCategory.POPUP_WINDOWS)
            highlightRail(view, R.id.railBtnPopup)
        }
        view.findViewById<ImageButton>(R.id.railBtnFocus).setOnClickListener {
            openSubpanel(view, SidebarCategory.FOCUS_MODE)
            highlightRail(view, R.id.railBtnFocus)
        }
        view.findViewById<ImageButton>(R.id.railBtnPower).setOnClickListener {
            collapseSidebar()
        }
        view.findViewById<ImageButton>(R.id.railBtnPower).setOnLongClickListener {
            Toast.makeText(this, "DESPERTAR detenido", Toast.LENGTH_SHORT).show()
            stopSelf()
            true
        }

        populateCategoryMenu(view)
        sidebarView = view
        sidebarParams = params
    }

    private fun populateCategoryMenu(root: View) {
        val list = root.findViewById<LinearLayout>(R.id.sidebarCategoryList)
        list.removeAllViews()
        val categories = listOf(
            SidebarCategory.PERFORMANCE to R.drawable.ic_rocket,
            SidebarCategory.SENSITIVITY to R.drawable.ic_crosshair,
            SidebarCategory.POPUP_WINDOWS to R.drawable.ic_popup_window,
            SidebarCategory.MONITOR to R.drawable.ic_monitor,
            SidebarCategory.FOCUS_MODE to R.drawable.ic_moon,
            SidebarCategory.QUICK_TOOLS to R.drawable.ic_camera,
            SidebarCategory.PROFILES to R.drawable.ic_star
        )
        categories.forEachIndexed { index, (cat, iconRes) ->
            val item = LayoutInflater.from(this).inflate(R.layout.item_sidebar_category, list, false)
            item.findViewById<ImageView>(R.id.itemIcon).setImageResource(iconRes)
            item.findViewById<TextView>(R.id.itemTitle).text = cat.title
            item.findViewById<TextView>(R.id.itemSubtitle).text = cat.subtitle
            item.setBackgroundResource(if (index == 0) R.drawable.bg_card_active else R.drawable.bg_card_neon)
            item.setOnClickListener {
                // Highlight tapped item briefly and open its real sub-panel
                for (i in 0 until list.childCount) {
                    list.getChildAt(i).setBackgroundResource(R.drawable.bg_card_neon)
                }
                item.setBackgroundResource(R.drawable.bg_card_active)
                openSubpanel(root, cat)
            }
            list.addView(item)
        }
    }

    private fun showMenuList(root: View) {
        currentSubCategory = null
        root.findViewById<View>(R.id.sidebarCategoryList).visibility = View.VISIBLE
        root.findViewById<View>(R.id.sidebarSubpanelContainer).visibility = View.GONE
        root.findViewById<View>(R.id.btnBackMenu).visibility = View.GONE
    }

    private fun openSubpanel(root: View, category: SidebarCategory) {
        currentSubCategory = category
        val menu = root.findViewById<View>(R.id.sidebarCategoryList)
        val sub = root.findViewById<LinearLayout>(R.id.sidebarSubpanelContainer)
        menu.visibility = View.GONE
        sub.visibility = View.VISIBLE
        root.findViewById<View>(R.id.btnBackMenu).visibility = View.VISIBLE
        subpanelBuilder.populate(sub, category)
    }

    private fun highlightRail(root: View, activeId: Int) {
        val ids = listOf(R.id.railBtnProfiles, R.id.railBtnPerf, R.id.railBtnPopup, R.id.railBtnFocus)
        ids.forEach { id ->
            val btn = root.findViewById<ImageButton>(id)
            if (id == activeId) {
                btn.setBackgroundResource(R.drawable.bg_rail_icon_active)
            } else {
                btn.setBackgroundColor(Color.TRANSPARENT)
            }
        }
    }

    private fun applySidebarSideOrder(root: View, side: SidebarSide) {
        val outer = root.findViewById<LinearLayout>(R.id.sidebarOuterContainer)
        val rail = root.findViewById<View>(R.id.railFrame)
        val main = root.findViewById<View>(R.id.mainPanelFrame)
        val tab = root.findViewById<View>(R.id.sidebarCollapseTab)
        val icon = root.findViewById<ImageView>(R.id.sidebarCollapseIcon)

        outer.removeAllViews()
        if (side == SidebarSide.LEFT) {
            outer.addView(rail)
            outer.addView(main)
            outer.addView(tab)
            icon.setImageResource(R.drawable.ic_double_chevron_left)
        } else {
            outer.addView(tab)
            outer.addView(main)
            outer.addView(rail)
            icon.setImageResource(R.drawable.ic_double_chevron_right)
        }
    }

    private fun applySidebarOpacity(root: View) {
        val alphaVal = ((prefs.sidebarAlphaPercent / 100f) * 255f).toInt().coerceIn(135, 250)
        root.findViewById<CyberFrameLayout>(R.id.mainPanelFrame).panelAlpha = alphaVal
        root.findViewById<CyberFrameLayout>(R.id.railFrame).panelAlpha = alphaVal
    }

    private fun applyAllConfigs() {
        orbParams?.let { params ->
            params.gravity = (if (prefs.sidebarSide == SidebarSide.LEFT) Gravity.START else Gravity.END) or Gravity.TOP
            orbView?.let { v ->
                v.visibility = if (!sidebarExpanded && prefs.showCollapsedIndicator) View.VISIBLE else View.GONE
                if (v.parent != null) runCatching { wm.updateViewLayout(v, params) }
            }
        }
        sidebarView?.let { v ->
            applySidebarOpacity(v)
            applySidebarSideOrder(v, prefs.sidebarSide)
            sidebarParams?.let { p ->
                p.gravity = (if (prefs.sidebarSide == SidebarSide.LEFT) Gravity.START else Gravity.END) or Gravity.CENTER_VERTICAL
                if (v.parent != null) runCatching { wm.updateViewLayout(v, p) }
            }
        }
        applyMonitorOverlay()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun applyMonitorOverlay() {
        val cfg = prefs.getMonitorConfig()
        if (!cfg.enabled) {
            monitorView?.let { v ->
                if (v.parent != null) runCatching { wm.removeView(v) }
            }
            monitorView = null
            monitorParams = null
            return
        }

        if (monitorView == null) {
            val view = LayoutInflater.from(this).inflate(R.layout.overlay_monitor, null)
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = cfg.posX.coerceAtLeast(8)
                y = cfg.posY.coerceAtLeast(24)
            }

            var dX = 0f
            var dY = 0f
            var sX = 0
            var sY = 0
            view.setOnTouchListener { _, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        dX = ev.rawX; dY = ev.rawY; sX = params.x; sY = params.y; true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        params.x = (sX + (ev.rawX - dX).toInt()).coerceIn(0, resources.displayMetrics.widthPixels - dp(60))
                        params.y = (sY + (ev.rawY - dY).toInt()).coerceIn(0, resources.displayMetrics.heightPixels - dp(30))
                        runCatching { wm.updateViewLayout(view, params) }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        prefs.saveMonitorConfig(prefs.getMonitorConfig().copy(posX = params.x, posY = params.y))
                        true
                    }
                    else -> false
                }
            }
            monitorView = view
            monitorParams = params
            runCatching { wm.addView(view, params) }
        }

        monitorView?.let { v ->
            val bgRes = when (cfg.style) {
                MonitorStyle.COMPACT -> R.drawable.bg_monitor_compact
                MonitorStyle.MINIMALIST -> R.drawable.bg_monitor_minimal
                MonitorStyle.GAMER -> R.drawable.bg_monitor_gamer
                MonitorStyle.TRANSPARENT -> R.drawable.bg_monitor_transparent
            }
            v.setBackgroundResource(bgRes)
            v.alpha = (cfg.alphaPercent / 100f).coerceIn(0.25f, 1f)
            val scale = (cfg.scalePercent / 100f).coerceIn(0.7f, 1.5f)
            v.scaleX = scale
            v.scaleY = scale

            val solo = cfg.soloFps
            v.findViewById<View>(R.id.monitorStatusDot).visibility = if (solo) View.GONE else View.VISIBLE
            v.findViewById<View>(R.id.monFpsText).visibility = if (solo || cfg.showFps) View.VISIBLE else View.GONE
            v.findViewById<View>(R.id.monTempText).visibility = if (!solo && cfg.showTemp) View.VISIBLE else View.GONE
            v.findViewById<View>(R.id.monPingText).visibility = if (!solo && cfg.showPing) View.VISIBLE else View.GONE
            v.findViewById<View>(R.id.monHzText).visibility = if (!solo && cfg.showHz) View.VISIBLE else View.GONE
            v.findViewById<View>(R.id.monRamText).visibility = if (!solo && cfg.showRam) View.VISIBLE else View.GONE
            v.findViewById<View>(R.id.monBatText).visibility = if (!solo && cfg.showBattery) View.VISIBLE else View.GONE
        }
        updateTelemetryViews(latestSnapshot)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showTouchLock() {
        if (touchLockView != null) return
        val view = LayoutInflater.from(this).inflate(R.layout.overlay_touch_lock, null)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        val unlockBtn = view.findViewById<Button>(R.id.btnUnlockTouch)
        val hint = view.findViewById<TextView>(R.id.unlockHintText)
        var holdRunnable: Runnable? = null

        unlockBtn.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    hint.text = "Sigue manteniendo 1 segundo…"
                    val r = Runnable { removeTouchLock() }
                    holdRunnable = r
                    handler.postDelayed(r, 950L)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    holdRunnable?.let { handler.removeCallbacks(it) }
                    hint.text = "Mantén pulsado el botón para desbloquear"
                    true
                }
                else -> false
            }
        }
        touchLockView = view
        runCatching { wm.addView(view, params) }
    }

    private fun removeTouchLock() {
        touchLockView?.let { v ->
            if (v.parent != null) runCatching { wm.removeView(v) }
        }
        touchLockView = null
        Toast.makeText(this, "Pantalla táctil desbloqueada", Toast.LENGTH_SHORT).show()
    }

    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    private fun openFloatingWebWindow(title: String, url: String) {
        closeFloatingWebWindow()
        val view = LayoutInflater.from(this).inflate(R.layout.overlay_floating_web, null)
        val dm = resources.displayMetrics
        val initW = (dm.widthPixels * 0.72f).toInt().coerceIn(dp(240), dp(360))
        val initH = (dm.heightPixels * 0.48f).toInt().coerceIn(dp(240), dp(460))
        savedWebW = initW
        savedWebH = initH
        webWinMinimized = false
        webWinMaximized = false

        val params = WindowManager.LayoutParams(
            initW, initH,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (dm.widthPixels - initW) / 2
            y = dp(90)
        }

        view.findViewById<TextView>(R.id.webWinTitle).text = title
        val webView = view.findViewById<WebView>(R.id.webWinView)
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.webChromeClient = WebChromeClient()
        webView.webViewClient = WebViewClient()
        webView.loadUrl(url)

        val resizeBar = view.findViewById<View>(R.id.webWinResizeBar)
        val header = view.findViewById<View>(R.id.webWinHeader)

        // Move window by dragging title bar
        var dX = 0f; var dY = 0f; var sX = 0; var sY = 0
        header.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dX = ev.rawX; dY = ev.rawY; sX = params.x; sY = params.y; true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = (sX + (ev.rawX - dX).toInt()).coerceIn(0, dm.widthPixels - dp(80))
                    params.y = (sY + (ev.rawY - dY).toInt()).coerceIn(0, dm.heightPixels - dp(40))
                    runCatching { wm.updateViewLayout(view, params) }
                    true
                }
                else -> false
            }
        }

        // Resize window by dragging bottom bar
        var rX = 0f; var rY = 0f; var sW = 0; var sH = 0
        resizeBar.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    rX = ev.rawX; rY = ev.rawY; sW = params.width; sH = params.height; true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.width = (sW + (ev.rawX - rX).toInt()).coerceIn(dp(200), dm.widthPixels - dp(16))
                    params.height = (sH + (ev.rawY - rY).toInt()).coerceIn(dp(180), dm.heightPixels - dp(40))
                    savedWebW = params.width; savedWebH = params.height
                    runCatching { wm.updateViewLayout(view, params) }
                    true
                }
                else -> false
            }
        }

        view.findViewById<ImageButton>(R.id.webWinMinimize).setOnClickListener {
            webWinMinimized = !webWinMinimized
            webView.visibility = if (webWinMinimized) View.GONE else View.VISIBLE
            resizeBar.visibility = if (webWinMinimized) View.GONE else View.VISIBLE
            params.height = if (webWinMinimized) dp(40) else savedWebH
            runCatching { wm.updateViewLayout(view, params) }
        }
        view.findViewById<ImageButton>(R.id.webWinMaximize).setOnClickListener {
            webWinMaximized = !webWinMaximized
            webWinMinimized = false
            webView.visibility = View.VISIBLE
            resizeBar.visibility = View.VISIBLE
            if (webWinMaximized) {
                params.width = dm.widthPixels - dp(16)
                params.height = (dm.heightPixels * 0.78f).toInt()
                params.x = dp(8)
                params.y = dp(40)
            } else {
                params.width = savedWebW
                params.height = savedWebH
            }
            runCatching { wm.updateViewLayout(view, params) }
        }
        view.findViewById<ImageButton>(R.id.webWinClose).setOnClickListener { closeFloatingWebWindow() }

        webWinView = view
        webWinParams = params
        runCatching { wm.addView(view, params) }
    }

    private fun closeFloatingWebWindow() {
        webWinView?.let { v ->
            runCatching { v.findViewById<WebView>(R.id.webWinView)?.destroy() }
            if (v.parent != null) runCatching { wm.removeView(v) }
        }
        webWinView = null
        webWinParams = null
    }

    private fun startTelemetryLoop() {
        telemetryJob?.cancel()
        telemetryJob = serviceScope.launch {
            while (isActive) {
                val snap = telemetryEngine.sample(prefs.pingHost)
                latestSnapshot = snap
                updateTelemetryViews(snap)
                delay(prefs.performanceMode.pollIntervalMs)
            }
        }
    }

    @SuppressLint("SetTextI18n")
    private fun updateTelemetryViews(snap: TelemetrySnapshot?) {
        if (snap == null) return
        val fpsText = snap.fps?.toString() ?: "N/D"
        val tempText = snap.temperatureCelsius?.let { "${it.toInt()}°C" } ?: "N/D"
        val pingText = snap.pingMs?.let { "${it}ms" } ?: if (snap.networkAvailable) "--" else "Sin red"

        sidebarView?.let { v ->
            v.findViewById<TextView>(R.id.footerFpsValue).text = fpsText
            v.findViewById<TextView>(R.id.footerTempValue).text = tempText
            v.findViewById<TextView>(R.id.footerPingValue).text = pingText
        }

        monitorView?.let { v ->
            v.findViewById<TextView>(R.id.monFpsText).text = if (snap.fps != null) "FPS ${snap.fps}" else "FPS N/D"
            v.findViewById<TextView>(R.id.monTempText).text = tempText
            v.findViewById<TextView>(R.id.monPingText).text = pingText
            v.findViewById<TextView>(R.id.monHzText).text = "${snap.displayRefreshHz}Hz"
            v.findViewById<TextView>(R.id.monRamText).text = "RAM ${snap.ramUsedPercent}%"
            v.findViewById<TextView>(R.id.monBatText).text = "BAT ${snap.batteryPercent}%"
        }
    }

    override fun onDestroy() {
        isRunning = false
        telemetryJob?.cancel()
        serviceScope.cancel()
        handler.removeCallbacksAndMessages(null)
        closeFloatingWebWindow()
        removeTouchLock()
        orbView?.let { if (it.parent != null) runCatching { wm.removeView(it) } }
        sidebarView?.let { if (it.parent != null) runCatching { wm.removeView(it) } }
        monitorView?.let { if (it.parent != null) runCatching { wm.removeView(it) } }
        super.onDestroy()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    companion object {
        const val ACTION_OPEN_SIDEBAR = "com.despertar.gameturbo.OVERLAY_OPEN"
        const val ACTION_COLLAPSE_SIDEBAR = "com.despertar.gameturbo.OVERLAY_COLLAPSE"
        const val ACTION_REFRESH_CONFIG = "com.despertar.gameturbo.OVERLAY_REFRESH"
        const val ACTION_TOGGLE_TOUCH_LOCK = "com.despertar.gameturbo.OVERLAY_TOUCH_LOCK"
        const val ACTION_OPEN_WEB_WINDOW = "com.despertar.gameturbo.OVERLAY_OPEN_WEB"
        const val ACTION_SHOW_MONITOR = "com.despertar.gameturbo.OVERLAY_SHOW_MONITOR"
        const val ACTION_STOP = "com.despertar.gameturbo.OVERLAY_STOP"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_URL = "extra_url"
        private const val NOTIF_ID = 2001

        @Volatile
        var isRunning: Boolean = false
            private set

        fun start(context: Context, action: String? = null) {
            val intent = Intent(context, DespertarOverlayService::class.java).apply {
                this.action = action
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun sendAction(context: Context, action: String) {
            if (!isRunning) return
            context.startService(Intent(context, DespertarOverlayService::class.java).apply {
                this.action = action
            })
        }

        fun openFloatingWeb(context: Context, title: String, url: String) {
            val intent = Intent(context, DespertarOverlayService::class.java).apply {
                action = ACTION_OPEN_WEB_WINDOW
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_URL, url)
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
