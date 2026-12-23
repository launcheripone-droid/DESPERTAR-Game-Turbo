package com.despertar.gameturbo.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.media.AudioManager
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import com.despertar.gameturbo.DespertarApp
import com.despertar.gameturbo.R
import com.despertar.gameturbo.core.CompatibilityDetector
import com.despertar.gameturbo.core.FocusModeController
import com.despertar.gameturbo.core.PerformanceController
import com.despertar.gameturbo.core.PopupWindowManager
import com.despertar.gameturbo.core.ProfileApplier
import com.despertar.gameturbo.core.QuickToolsController
import com.despertar.gameturbo.core.SensitivityController
import com.despertar.gameturbo.data.MonitorStyle
import com.despertar.gameturbo.data.PerformanceMode
import com.despertar.gameturbo.data.SidebarCategory
import com.despertar.gameturbo.data.SidebarSide
import com.despertar.gameturbo.data.TelemetrySnapshot
import com.despertar.gameturbo.service.DespertarAccessibilityService
import com.despertar.gameturbo.service.ScreenRecordService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Builds compact, genuinely functional interactive sub-panels right inside the floating
 * gamer sidebar so users can adjust every category WITHOUT leaving their game.
 */
class OverlaySubpanelBuilder(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onRefreshConfig: () -> Unit,
    private val onToggleTouchLock: () -> Unit,
    private val onOpenFloatingWeb: (title: String, url: String) -> Unit,
    private val onCollapseSidebar: () -> Unit,
    private val latestTelemetry: () -> TelemetrySnapshot?
) {

    private val prefs get() = DespertarApp.instance.prefs

    fun populate(container: LinearLayout, category: SidebarCategory) {
        container.removeAllViews()
        container.addView(sectionHeader(category.title, category.subtitle))

        when (category) {
            SidebarCategory.PERFORMANCE -> buildPerformance(container)
            SidebarCategory.SENSITIVITY -> buildSensitivity(container)
            SidebarCategory.POPUP_WINDOWS -> buildPopups(container)
            SidebarCategory.MONITOR -> buildMonitor(container)
            SidebarCategory.FOCUS_MODE -> buildFocus(container)
            SidebarCategory.QUICK_TOOLS -> buildQuickTools(container)
            SidebarCategory.PROFILES -> buildProfiles(container)
            SidebarCategory.SETTINGS -> buildSettings(container)
        }
    }

    private fun buildPerformance(root: LinearLayout) {
        val snap = latestTelemetry()
        val infoText = buildString {
            if (snap != null) {
                append("RAM libre: ${snap.ramAvailableMb} / ${snap.ramTotalMb} MB (${snap.ramUsedPercent}% uso)\n")
                append("Batería: ${snap.batteryPercent}%${if (snap.isCharging) " (Cargando)" else ""} • ${snap.batteryTempCelsius?.let { "%.1f°C".format(it) } ?: "N/D"}\n")
                append("Estado térmico: ${snap.thermalStatusLabel}\n")
                append("Pantalla: ${snap.displayRefreshHz} Hz (no equivale a FPS)\n")
                append("FPS juego: ${snap.fps?.toString() ?: "N/D"} (${snap.fpsSourceLabel})")
            } else {
                append("Leyendo telemetría real del dispositivo…")
            }
        }
        root.addView(infoCard(infoText))

        root.addView(smallLabel("MODO DE FUNCIONAMIENTO"))
        PerformanceMode.values().forEach { mode ->
            val selected = prefs.performanceMode == mode
            val btn = actionButton(
                text = (if (selected) "● " else "") + mode.label,
                primary = selected
            ) {
                prefs.performanceMode = mode
                onRefreshConfig()
                populate(root, SidebarCategory.PERFORMANCE)
                toast("Modo ${mode.label} activo")
            }
            root.addView(btn)
        }

        val optStatus = infoCard("Listo para ejecutar acciones reales permitidas por Android.").apply {
            visibility = View.GONE
        }
        val optBtn = actionButton("⚡ OPTIMIZAR AHORA", primary = true) {
            optStatus.visibility = View.VISIBLE
            optStatus.text = "Ejecutando limpieza real…"
            scope.launch {
                val report = PerformanceController.runOptimization(context)
                optStatus.text = buildString {
                    append("RAM antes: ${report.ramBeforeMb} MB → después: ${report.ramAfterMb} MB\n")
                    append("Apps solicitadas: ${report.backgroundAppsRequested} • Caché: ${report.cacheClearedKb} KB\n")
                    append(report.limitationsNote)
                }
            }
        }
        root.addView(optBtn)
        root.addView(optStatus)

        CompatibilityDetector.getManufacturerPerformanceIntent(context)?.let { (intent, label) ->
            root.addView(actionButton("Ajustes fabricante: $label", primary = false) {
                onCollapseSidebar()
                runCatching { context.startActivity(intent) }
            })
        }
    }

    private fun buildSensitivity(root: LinearLayout) {
        val status = SensitivityController.readStatus(context)
        root.addView(
            infoCard(
                "Exclusivo para respuesta táctil del dispositivo (NO juegos específicos).\n" +
                    status.honestySummary
            )
        )

        var sx = prefs.sensitivityX
        var sy = prefs.sensitivityY

        root.addView(axisControl("SENSIBILIDAD X", sx) {
            sx = it
            prefs.sensitivityX = it
        })
        root.addView(axisControl("SENSIBILIDAD Y", sy) {
            sy = it
            prefs.sensitivityY = it
        })

        root.addView(actionButton("Aplicar ajustes compatibles", primary = true) {
            val res = SensitivityController.applyCompatibleSettings(context, sx, sy)
            val summary = (res.appliedChanges + res.limitations).joinToString("\n• ", prefix = "• ")
            toast(res.appliedChanges.firstOrNull() ?: "Guardado")
            root.addView(infoCard(summary))
        })

        val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(actionButton("Restablecer", primary = false) {
            prefs.sensitivityX = 50
            prefs.sensitivityY = 50
            populate(root, SidebarCategory.SENSITIVITY)
            toast("X e Y restablecidos a 50")
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(4) })
        row.addView(actionButton("Ajustes táctiles", primary = false) {
            onCollapseSidebar()
            SensitivityController.openTouchOrInputSettings(context)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(4) })
        root.addView(row)
    }

    private fun buildPopups(root: LinearLayout) {
        root.addView(infoCard("Abre apps en ventana libre nativa si tu dispositivo lo admite, o usa las Mini-Ventanas flotantes DESPERTAR encima del juego."))
        root.addView(smallLabel("MINI-VENTANAS RÁPIDAS (MOVIBLES)"))
        val webShortcuts = listOf(
            "WhatsApp Web" to "https://web.whatsapp.com",
            "YouTube" to "https://m.youtube.com",
            "Navegador (Google)" to "https://www.google.com",
            "Discord Web" to "https://discord.com/app"
        )
        webShortcuts.forEach { (title, url) ->
            root.addView(actionButton("↗ Mini-Ventana: $title", primary = false) {
                onOpenFloatingWeb(title, url)
                onCollapseSidebar()
            })
        }

        root.addView(smallLabel("APPS INSTALADAS (VENTANA LIBRE)"))
        val appsList = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        root.addView(appsList)
        scope.launch {
            val apps = withContext(Dispatchers.IO) { PopupWindowManager.loadApps(context).take(12) }
            apps.forEach { app ->
                appsList.addView(actionButton(app.label, primary = false) {
                    val res = PopupWindowManager.launchInFloatingWindow(context, app)
                    toast(res.message)
                    onCollapseSidebar()
                })
            }
        }
    }

    private fun buildMonitor(root: LinearLayout) {
        var cfg = prefs.getMonitorConfig()

        root.addView(checkRow("Mostrar monitor en juego", cfg.enabled) {
            cfg = cfg.copy(enabled = it)
            prefs.saveMonitorConfig(cfg)
            onRefreshConfig()
        })
        root.addView(checkRow("SOLO FPS (contador compacto)", cfg.soloFps) {
            cfg = cfg.copy(soloFps = it, enabled = if (it) true else cfg.enabled)
            prefs.saveMonitorConfig(cfg)
            onRefreshConfig()
        })

        root.addView(smallLabel("ESTILO VISUAL"))
        val styleRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        MonitorStyle.values().take(2).forEach { style ->
            styleRow.addView(actionButton(style.label, cfg.style == style) {
                cfg = cfg.copy(style = style)
                prefs.saveMonitorConfig(cfg)
                onRefreshConfig()
                populate(root, SidebarCategory.MONITOR)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(3) })
        }
        root.addView(styleRow)
        val styleRow2 = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        MonitorStyle.values().drop(2).forEach { style ->
            styleRow2.addView(actionButton(style.label, cfg.style == style) {
                cfg = cfg.copy(style = style)
                prefs.saveMonitorConfig(cfg)
                onRefreshConfig()
                populate(root, SidebarCategory.MONITOR)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(3) })
        }
        root.addView(styleRow2)

        root.addView(smallLabel("MÉTRICAS VISIBLES"))
        root.addView(checkRow("FPS reales", cfg.showFps) {
            cfg = cfg.copy(showFps = it); prefs.saveMonitorConfig(cfg); onRefreshConfig()
        })
        root.addView(checkRow("Temperatura", cfg.showTemp) {
            cfg = cfg.copy(showTemp = it); prefs.saveMonitorConfig(cfg); onRefreshConfig()
        })
        root.addView(checkRow("Latencia de red (ping)", cfg.showPing) {
            cfg = cfg.copy(showPing = it); prefs.saveMonitorConfig(cfg); onRefreshConfig()
        })
        root.addView(checkRow("Frecuencia pantalla (Hz)", cfg.showHz) {
            cfg = cfg.copy(showHz = it); prefs.saveMonitorConfig(cfg); onRefreshConfig()
        })
        root.addView(checkRow("RAM % / Batería %", cfg.showRam || cfg.showBattery) {
            cfg = cfg.copy(showRam = it, showBattery = it); prefs.saveMonitorConfig(cfg); onRefreshConfig()
        })

        root.addView(smallLabel("TAMAÑO (${cfg.scalePercent}%)"))
        root.addView(seekBar(cfg.scalePercent - 70, 80) {
            cfg = cfg.copy(scalePercent = 70 + it)
            prefs.saveMonitorConfig(cfg)
            onRefreshConfig()
        })
        root.addView(smallLabel("TRANSPARENCIA (${cfg.alphaPercent}%)"))
        root.addView(seekBar(cfg.alphaPercent - 25, 75) {
            cfg = cfg.copy(alphaPercent = 25 + it)
            prefs.saveMonitorConfig(cfg)
            onRefreshConfig()
        })
    }

    private fun buildFocus(root: LinearLayout) {
        val state = FocusModeController.getState(context)
        root.addView(
            infoCard(
                "Estado: ${if (state.active) "ACTIVO" else "INACTIVO"}\n" +
                    "No Molestar del sistema: ${if (state.dndCurrentlyOn) "Encendido" else "Apagado"}\n" +
                    "Alertas registradas: ${state.suppressedCount} • Timbre: ${state.ringerModeLabel}"
            )
        )
        root.addView(actionButton(
            if (state.active) "DESACTIVAR CONCENTRACIÓN" else "ACTIVAR CONCENTRACIÓN",
            primary = !state.active
        ) {
            val (_, msg) = FocusModeController.setFocusMode(context, !state.active)
            toast(msg)
            populate(root, SidebarCategory.FOCUS_MODE)
        })
        root.addView(checkRow("Activar No Molestar automáticamente", prefs.focusAutoDnd) {
            prefs.focusAutoDnd = it
        })
        root.addView(checkRow("Silenciar volumen notificaciones", prefs.focusMuteNotifications) {
            prefs.focusMuteNotifications = it
        })
        if (!state.dndPermissionGranted) {
            root.addView(actionButton("Otorgar permiso No Molestar", primary = false) {
                onCollapseSidebar()
                CompatibilityDetector.openPermissionSettings(context, "dnd")
            })
        }
        root.addView(actionButton("Ajustes de sonido", primary = false) {
            onCollapseSidebar()
            FocusModeController.openSoundSettings(context)
        })
        root.addView(actionButton("Ajustes de notificaciones", primary = false) {
            onCollapseSidebar()
            FocusModeController.openNotificationSettings(context)
        })
    }

    private fun buildQuickTools(root: LinearLayout) {
        root.addView(actionButton("📸 Captura de pantalla", primary = true) {
            onCollapseSidebar()
            val acc = DespertarAccessibilityService.instance
            if (acc != null) {
                acc.captureScreenshot { _, msg ->
                    scope.launch(Dispatchers.Main) { toast(msg) }
                }
            } else {
                MediaProjectionRequestActivity.launch(context, screenshotOnly = true)
            }
        })

        val recActive = ScreenRecordService.isRecording
        root.addView(actionButton(
            if (recActive) "■ Detener grabación MP4" else "● Grabar pantalla (MP4)",
            primary = recActive
        ) {
            onCollapseSidebar()
            if (ScreenRecordService.isRecording) {
                ScreenRecordService.stopRecording(context)
            } else {
                MediaProjectionRequestActivity.launch(context, screenshotOnly = false, includeAudio = false)
            }
        })

        root.addView(actionButton("🔒 Activar Bloqueo Táctil", primary = false) {
            onCollapseSidebar()
            onToggleTouchLock()
        })

        val canWrite = Settings.System.canWrite(context)
        val br = QuickToolsController.getScreenBrightness(context)
        root.addView(smallLabel("BRILLO (${(br * 100) / 255}%)${if (!canWrite) " • falta WRITE_SETTINGS" else ""}"))
        root.addView(seekBar(br, 255) { value ->
            if (!QuickToolsController.setScreenBrightness(context, value)) {
                toast("Otorga 'Modificar ajustes del sistema' para cambiar brillo.")
            }
        })

        val (vol, maxVol) = QuickToolsController.getVolume(context, AudioManager.STREAM_MUSIC)
        root.addView(smallLabel("VOLUMEN MULTIMEDIA ($vol/$maxVol)"))
        root.addView(seekBar(vol, maxVol) { value ->
            QuickToolsController.setVolume(context, AudioManager.STREAM_MUSIC, value)
        })

        root.addView(checkRow("Rotación automática", QuickToolsController.isAutoRotateEnabled(context)) {
            if (!QuickToolsController.setAutoRotate(context, it)) {
                toast("Falta permiso WRITE_SETTINGS.")
            }
        })

        root.addView(actionButton("Ajustes de pantalla / Wi-Fi", primary = false) {
            onCollapseSidebar()
            QuickToolsController.openQuickSystemSetting(context, Settings.ACTION_DISPLAY_SETTINGS)
        })
    }

    private fun buildProfiles(root: LinearLayout) {
        val activeId = prefs.activeProfileId
        prefs.getProfiles().forEach { profile ->
            val isSelected = profile.id == activeId
            root.addView(
                actionButton(
                    text = (if (isSelected) "★ " else "☆ ") + profile.name,
                    primary = isSelected
                ) {
                    val report = ProfileApplier.applyProfile(context, profile)
                    toast("${report.profileName} aplicado")
                    populate(root, SidebarCategory.PROFILES)
                }
            )
        }
        root.addView(actionButton("Gestionar / crear en app principal", primary = false) {
            onCollapseSidebar()
            val intent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra("open_category", SidebarCategory.PROFILES.name)
            }
            context.startActivity(intent)
        })
    }

    private fun buildSettings(root: LinearLayout) {
        val compat = CompatibilityDetector.detect(context)
        root.addView(infoCard("${compat.manufacturer} ${compat.model}\n${compat.oemSkin} • Android ${compat.androidVersion}"))

        root.addView(smallLabel("LADO DE BARRA LATERAL"))
        val sideRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        SidebarSide.values().forEach { side ->
            sideRow.addView(actionButton(side.label, prefs.sidebarSide == side) {
                prefs.sidebarSide = side
                onRefreshConfig()
                populate(root, SidebarCategory.SETTINGS)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(3) })
        }
        root.addView(sideRow)

        root.addView(checkRow("Mostrar indicador flotante al ocultar", prefs.showCollapsedIndicator) {
            prefs.showCollapsedIndicator = it
            onRefreshConfig()
        })
        root.addView(smallLabel("OPACIDAD DE BARRA (${prefs.sidebarAlphaPercent}%)"))
        root.addView(seekBar(prefs.sidebarAlphaPercent - 50, 50) {
            prefs.sidebarAlphaPercent = 50 + it
            onRefreshConfig()
        })
        root.addView(actionButton("Abrir panel completo DESPERTAR", primary = true) {
            onCollapseSidebar()
            context.startActivity(
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
        })
    }

    // --- UI helper builders ---
    private fun sectionHeader(title: String, subtitle: String): View = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, 0, 0, dp(6))
        addView(TextView(context).apply {
            text = title.uppercase()
            setTextColor(Color.WHITE)
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.08f
        })
        addView(TextView(context).apply {
            text = subtitle
            setTextColor(Color.parseColor("#C084FC"))
            textSize = 10f
        })
    }

    private fun smallLabel(label: String): TextView = TextView(context).apply {
        text = label
        setTextColor(Color.parseColor("#A78BFA"))
        textSize = 9.5f
        typeface = Typeface.DEFAULT_BOLD
        letterSpacing = 0.06f
        setPadding(dp(2), dp(8), dp(2), dp(3))
    }

    private fun infoCard(content: String): TextView = TextView(context).apply {
        text = content
        setTextColor(Color.parseColor("#E9D5FF"))
        textSize = 10.5f
        setBackgroundResource(R.drawable.bg_card_neon)
        setPadding(dp(10), dp(8), dp(10), dp(8))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(6) }
    }

    private fun actionButton(text: String, primary: Boolean, onClick: () -> Unit): Button = Button(context).apply {
        this.text = text
        isAllCaps = false
        setTextColor(Color.WHITE)
        textSize = 11f
        typeface = if (primary) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        setBackgroundResource(if (primary) R.drawable.bg_button_neon else R.drawable.bg_button_outline)
        gravity = Gravity.CENTER
        minHeight = dp(34)
        minimumHeight = dp(34)
        setPadding(dp(10), dp(5), dp(10), dp(5))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(5) }
        setOnClickListener { onClick() }
    }

    private fun checkRow(label: String, checked: Boolean, onChanged: (Boolean) -> Unit): CheckBox = CheckBox(context).apply {
        text = label
        isChecked = checked
        setTextColor(Color.parseColor("#F3E8FF"))
        textSize = 11f
        buttonTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#C084FC"))
        setOnCheckedChangeListener { _, isChecked -> onChanged(isChecked) }
    }

    private fun seekBar(progress: Int, max: Int, onChange: (Int) -> Unit): SeekBar = SeekBar(context).apply {
        this.max = max
        this.progress = progress.coerceIn(0, max)
        progressTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#A855F7"))
        thumbTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#F0ABFC"))
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                if (fromUser) onChange(value)
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
    }

    @SuppressLint("SetTextI18n")
    private fun axisControl(label: String, initial: Int, onChange: (Int) -> Unit): View {
        var value = initial.coerceIn(0, 100)
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_card_neon)
            setPadding(dp(8), dp(6), dp(8), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) }

            val top = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val title = TextView(context).apply {
                text = label
                setTextColor(Color.WHITE)
                textSize = 10.5f
                typeface = Typeface.DEFAULT_BOLD
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val valueTv = TextView(context).apply {
                text = "$value"
                setTextColor(Color.parseColor("#E879F9"))
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(6), 0, dp(6), 0)
            }
            var sliderRef: SeekBar? = null
            val minus = miniStepBtn("-") {
                value = (value - 1).coerceIn(0, 100)
                valueTv.text = "$value"
                sliderRef?.progress = value
                onChange(value)
            }
            val plus = miniStepBtn("+") {
                value = (value + 1).coerceIn(0, 100)
                valueTv.text = "$value"
                sliderRef?.progress = value
                onChange(value)
            }
            top.addView(title)
            top.addView(minus)
            top.addView(valueTv)
            top.addView(plus)
            addView(top)

            val sb = seekBar(value, 100) { v ->
                value = v
                valueTv.text = "$v"
                onChange(v)
            }
            sliderRef = sb
            addView(sb)
        }
    }

    private fun miniStepBtn(text: String, onClick: () -> Unit): TextView = TextView(context).apply {
        this.text = text
        setTextColor(Color.WHITE)
        textSize = 13f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        setBackgroundResource(R.drawable.bg_button_outline)
        layoutParams = LinearLayout.LayoutParams(dp(26), dp(24))
        setOnClickListener { onClick() }
    }

    private fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()

    private fun dp(v: Int): Int = (v * context.resources.displayMetrics.density).toInt()
}
