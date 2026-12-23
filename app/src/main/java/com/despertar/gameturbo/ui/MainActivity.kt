package com.despertar.gameturbo.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.despertar.gameturbo.DespertarApp
import com.despertar.gameturbo.R
import com.despertar.gameturbo.core.CompatibilityDetector
import com.despertar.gameturbo.core.FocusModeController
import com.despertar.gameturbo.core.PerformanceController
import com.despertar.gameturbo.core.PopupWindowManager
import com.despertar.gameturbo.core.ProfileApplier
import com.despertar.gameturbo.core.QuickToolsController
import com.despertar.gameturbo.core.SensitivityController
import com.despertar.gameturbo.core.TelemetryEngine
import com.despertar.gameturbo.data.GamerProfile
import com.despertar.gameturbo.data.InstalledAppInfo
import com.despertar.gameturbo.data.MonitorStyle
import com.despertar.gameturbo.data.PerformanceMode
import com.despertar.gameturbo.data.SidebarCategory
import com.despertar.gameturbo.data.SidebarSide
import com.despertar.gameturbo.data.TelemetrySnapshot
import com.despertar.gameturbo.databinding.ActivityMainBinding
import com.despertar.gameturbo.service.DespertarAccessibilityService
import com.despertar.gameturbo.service.DespertarOverlayService
import com.despertar.gameturbo.service.ScreenRecordService
import com.despertar.gameturbo.ui.views.TouchTestPadView
import com.despertar.gameturbo.ui.views.VerticalSensitivitySlider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var telemetryEngine: TelemetryEngine
    private val prefs get() = DespertarApp.instance.prefs

    private var activeCategory = SidebarCategory.PERFORMANCE
    private var telemetryJob: Job? = null
    private var latestSnapshot: TelemetrySnapshot? = null
    private var livePerfCardUpdater: ((TelemetrySnapshot) -> Unit)? = null
    private var liveMonitorPreviewUpdater: ((TelemetrySnapshot) -> Unit)? = null

    private val notifPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { renderCategory(activeCategory) }

    private val audioPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        toast(if (granted) "Micrófono autorizado para grabación." else "Micrófono denegado.")
        renderCategory(activeCategory)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        telemetryEngine = TelemetryEngine(this)

        handleIntentCategory(intent)

        binding.btnToggleOverlayService.setOnClickListener {
            toggleOverlayService()
        }

        buildCategoryTabs()
        renderCategory(activeCategory)
        updateServiceButton()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntentCategory(intent)
        buildCategoryTabs()
        renderCategory(activeCategory)
    }

    private fun handleIntentCategory(intent: Intent?) {
        val catName = intent?.getStringExtra("open_category") ?: return
        runCatching { SidebarCategory.valueOf(catName) }.getOrNull()?.let {
            activeCategory = it
        }
    }

    override fun onResume() {
        super.onResume()
        updateServiceButton()
        startTelemetryLoop()
        if (activeCategory == SidebarCategory.SETTINGS ||
            activeCategory == SidebarCategory.SENSITIVITY ||
            activeCategory == SidebarCategory.FOCUS_MODE
        ) {
            renderCategory(activeCategory)
        }
    }

    override fun onPause() {
        telemetryJob?.cancel()
        super.onPause()
    }

    private fun toggleOverlayService() {
        if (DespertarOverlayService.isRunning) {
            DespertarOverlayService.sendAction(this, DespertarOverlayService.ACTION_STOP)
            binding.root.postDelayed({ updateServiceButton() }, 250)
            toast("Barra flotante detenida.")
        } else {
            if (!Settings.canDrawOverlays(this)) {
                AlertDialog.Builder(this)
                    .setTitle("Permiso de superposición")
                    .setMessage("Para mostrar la barra lateral gamer y el monitor encima de cualquier videojuego, autoriza 'Mostrar sobre otras apps' para DESPERTAR.")
                    .setPositiveButton("Otorgar permiso") { _, _ ->
                        CompatibilityDetector.openPermissionSettings(this, "overlay")
                    }
                    .setNegativeButton("Cancelar", null)
                    .show()
                return
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            DespertarOverlayService.start(this, DespertarOverlayService.ACTION_OPEN_SIDEBAR)
            binding.root.postDelayed({ updateServiceButton() }, 300)
            toast("DESPERTAR barra flotante activada.")
        }
    }

    private fun updateServiceButton() {
        val active = DespertarOverlayService.isRunning
        binding.btnToggleOverlayService.text = if (active) "DETENER BARRA" else "ACTIVAR BARRA"
        binding.btnToggleOverlayService.setBackgroundResource(
            if (active) R.drawable.bg_button_outline else R.drawable.bg_button_neon
        )
    }

    private fun startTelemetryLoop() {
        telemetryJob?.cancel()
        telemetryJob = lifecycleScope.launch {
            while (isActive) {
                val snap = telemetryEngine.sample(prefs.pingHost)
                latestSnapshot = snap
                updateFooter(snap)
                livePerfCardUpdater?.invoke(snap)
                liveMonitorPreviewUpdater?.invoke(snap)
                delay(prefs.performanceMode.pollIntervalMs)
            }
        }
    }

    @SuppressLint("SetTextI18n")
    private fun updateFooter(snap: TelemetrySnapshot) {
        binding.mainFooterFps.text = snap.fps?.toString() ?: "N/D"
        binding.mainFooterTemp.text = snap.temperatureCelsius?.let { "${it.toInt()}°C" } ?: "N/D"
        binding.mainFooterPing.text = snap.pingMs?.let { "${it}ms" }
            ?: if (snap.networkAvailable) "--" else "Sin red"
        binding.mainFooterRam.text = "${snap.ramUsedPercent}%"
    }

    private fun buildCategoryTabs() {
        val bar = binding.topCategoryBar
        bar.removeAllViews()
        val entries = listOf(
            SidebarCategory.PERFORMANCE to R.drawable.ic_rocket,
            SidebarCategory.SENSITIVITY to R.drawable.ic_crosshair,
            SidebarCategory.POPUP_WINDOWS to R.drawable.ic_popup_window,
            SidebarCategory.MONITOR to R.drawable.ic_monitor,
            SidebarCategory.FOCUS_MODE to R.drawable.ic_moon,
            SidebarCategory.QUICK_TOOLS to R.drawable.ic_camera,
            SidebarCategory.PROFILES to R.drawable.ic_star,
            SidebarCategory.SETTINGS to R.drawable.ic_settings
        )
        entries.forEach { (cat, iconRes) ->
            val selected = cat == activeCategory
            val chip = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundResource(if (selected) R.drawable.bg_card_active else R.drawable.bg_card_neon)
                setPadding(dp(11), dp(7), dp(12), dp(7))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(8) }
                setOnClickListener {
                    activeCategory = cat
                    buildCategoryTabs()
                    renderCategory(cat)
                }
            }
            chip.addView(ImageView(this).apply {
                setImageResource(iconRes)
                imageTintList = ColorStateList.valueOf(
                    if (selected) Color.WHITE else Color.parseColor("#D8B4FE")
                )
                layoutParams = LinearLayout.LayoutParams(dp(17), dp(17)).apply { marginEnd = dp(6) }
            })
            chip.addView(TextView(this).apply {
                text = cat.title
                setTextColor(if (selected) Color.WHITE else Color.parseColor("#C4B5FD"))
                textSize = 11.5f
                typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            })
            bar.addView(chip)
        }
    }

    private fun renderCategory(category: SidebarCategory) {
        livePerfCardUpdater = null
        liveMonitorPreviewUpdater = null
        val root = binding.mainContentContainer
        root.removeAllViews()
        binding.mainContentScroll.scrollTo(0, 0)

        root.addView(heroHeader(category))

        when (category) {
            SidebarCategory.PERFORMANCE -> renderPerformance(root)
            SidebarCategory.SENSITIVITY -> renderSensitivity(root)
            SidebarCategory.POPUP_WINDOWS -> renderPopupWindows(root)
            SidebarCategory.MONITOR -> renderMonitor(root)
            SidebarCategory.FOCUS_MODE -> renderFocusMode(root)
            SidebarCategory.QUICK_TOOLS -> renderQuickTools(root)
            SidebarCategory.PROFILES -> renderProfiles(root)
            SidebarCategory.SETTINGS -> renderSettings(root)
        }
    }

    // ==================== 1. RENDIMIENTO ====================
    @SuppressLint("SetTextI18n")
    private fun renderPerformance(root: LinearLayout) {
        val ramCard = card()
        val ramTitle = cardTitle("Memoria RAM en tiempo real")
        val ramText = bodyText("Leyendo memoria…")
        val ramBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = ColorStateList.valueOf(Color.parseColor("#A855F7"))
            progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#2A1B47"))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(10)
            ).apply { topMargin = dp(8) }
        }
        ramCard.addView(ramTitle); ramCard.addView(ramText); ramCard.addView(ramBar)
        root.addView(ramCard)

        val telemetryCard = card()
        val telTitle = cardTitle("FPS, Temperatura, Batería y Red")
        val telBody = bodyText("Obteniendo sensores compatibles…")
        telemetryCard.addView(telTitle); telemetryCard.addView(telBody)
        root.addView(telemetryCard)

        val updateLive: (TelemetrySnapshot) -> Unit = { s ->
            ramText.text = "Disponible: ${s.ramAvailableMb} MB / Total: ${s.ramTotalMb} MB  •  Uso: ${s.ramUsedPercent}%\nHeap interno DESPERTAR: ${s.appHeapMb} MB${if (s.lowMemory) "  •  Memoria baja" else ""}"
            ramBar.progress = s.ramUsedPercent

            telBody.text = buildString {
                append("FPS del juego: ${s.fps?.toString() ?: "N/D"}  (${s.fpsSourceLabel})\n")
                append("Frecuencia pantalla: ${s.displayRefreshHz} Hz  [separado de FPS]\n")
                append("Temperatura: ${s.temperatureCelsius?.let { "%.1f°C".format(it) } ?: "No disponible"}  (fuente: ${s.tempSourceLabel})\n")
                append("Estado térmico Android: ${s.thermalStatusLabel}\n")
                append("Batería: ${s.batteryPercent}%${if (s.isCharging) " (Cargando)" else ""}  •  Salud: ${s.batteryHealthLabel}  •  ${s.batteryVoltageMv} mV\n")
                append("Latencia de red: ${s.pingMs?.let { "${it} ms (${s.pingHost})" } ?: if (s.networkAvailable) "Midiendo…" else "Sin conexión"}")
            }
        }
        livePerfCardUpdater = updateLive
        latestSnapshot?.let(updateLive)

        // OPTIMIZAR AHORA button (real permitted actions only)
        val reportBox = bodyText("").apply {
            setBackgroundResource(R.drawable.bg_card_neon)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            visibility = View.GONE
        }
        root.addView(neonButton("⚡ OPTIMIZAR AHORA", primary = true) {
            reportBox.visibility = View.VISIBLE
            reportBox.text = "Ejecutando optimizaciones reales permitidas por Android…"
            lifecycleScope.launch {
                val report = PerformanceController.runOptimization(this@MainActivity)
                val delta = if (report.ramDeltaMb >= 0) "+${report.ramDeltaMb} MB" else "${report.ramDeltaMb} MB"
                reportBox.text = buildString {
                    append("RESULTADO REAL DE OPTIMIZACIÓN\n")
                    append("RAM antes: ${report.ramBeforeMb} MB  →  después: ${report.ramAfterMb} MB ($delta)\n\n")
                    report.actionsPerformed.forEach { append("• $it\n") }
                    append("\n${report.limitationsNote}")
                }
            }
        })
        root.addView(reportBox)

        root.addView(sectionLabel("MODOS DE RENDIMIENTO"))
        PerformanceMode.values().forEach { mode ->
            val selected = prefs.performanceMode == mode
            val modeCard = card(active = selected).apply {
                setOnClickListener {
                    prefs.performanceMode = mode
                    DespertarOverlayService.sendAction(this@MainActivity, DespertarOverlayService.ACTION_REFRESH_CONFIG)
                    renderCategory(SidebarCategory.PERFORMANCE)
                    toast("Modo ${mode.label} seleccionado")
                }
            }
            modeCard.addView(cardTitle((if (selected) "● " else "") + mode.label))
            modeCard.addView(bodyText("${mode.subtitle} (muestreo cada ${mode.pollIntervalMs} ms)"))
            root.addView(modeCard)
        }

        // Manufacturer shortcut
        val mfg = CompatibilityDetector.getManufacturerPerformanceIntent(this)
        if (mfg != null) {
            root.addView(sectionLabel("CONFIGURACIÓN DEL FABRICANTE"))
            root.addView(neonButton("Abrir ${mfg.second}", primary = false) {
                runCatching { startActivity(mfg.first) }
                    .onFailure { toast("No se pudo abrir la pantalla del fabricante.") }
            })
        }
    }

    // ==================== 2. SENSIBILIDAD DEL DISPOSITIVO ====================
    @SuppressLint("SetTextI18n")
    private fun renderSensitivity(root: LinearLayout) {
        val status = SensitivityController.readStatus(this)

        val honestyCard = card()
        honestyCard.addView(cardTitle("Respuesta táctil del dispositivo (NO juegos específicos)"))
        honestyCard.addView(bodyText(status.honestySummary))
        honestyCard.addView(bodyText(
            "Valores actuales de Android:\n" +
                "• Velocidad de puntero (pointer_speed): ${status.currentPointerSpeed} (rango real -7 a +7)\n" +
                "• Tiempo pulsación larga: ${status.longPressTimeoutMs} ms  •  Tap: ${status.tapTimeoutMs} ms  •  Touch slop: ${status.touchSlopPx} px\n" +
                "• WRITE_SETTINGS: ${if (status.canWriteSystemSettings) "Autorizado" else "Pendiente"}  •  WRITE_SECURE_SETTINGS: ${if (status.hasWriteSecureSettings) "Autorizado (ADB)" else "No otorgado"}"
        ))
        if (!status.canWriteSystemSettings) {
            honestyCard.addView(neonButton("Otorgar permiso 'Modificar ajustes del sistema'", primary = false) {
                CompatibilityDetector.openPermissionSettings(this, "write_settings")
            })
        }
        root.addView(honestyCard)

        var sensX = prefs.sensitivityX
        var sensY = prefs.sensitivityY
        var xInputRef: EditText? = null
        var yInputRef: EditText? = null

        root.addView(buildAxisPanel("SENSIBILIDAD X (Horizontal)", sensX, isVertical = false) { newVal, et ->
            sensX = newVal
            prefs.sensitivityX = newVal
            xInputRef = et
        })
        root.addView(buildAxisPanel("SENSIBILIDAD Y (Vertical)", sensY, isVertical = true) { newVal, et ->
            sensY = newVal
            prefs.sensitivityY = newVal
            yInputRef = et
        })

        val resultBox = bodyText("").apply {
            setBackgroundResource(R.drawable.bg_card_neon)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            visibility = View.GONE
        }

        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        btnRow.addView(neonButton("Guardar y aplicar", primary = true) {
            val xFinal = xInputRef?.text?.toString()?.toIntOrNull()?.coerceIn(0, 100) ?: sensX
            val yFinal = yInputRef?.text?.toString()?.toIntOrNull()?.coerceIn(0, 100) ?: sensY
            prefs.sensitivityX = xFinal
            prefs.sensitivityY = yFinal
            val res = SensitivityController.applyCompatibleSettings(this, xFinal, yFinal)
            resultBox.visibility = View.VISIBLE
            resultBox.text = buildString {
                append("CAMBIOS APLICADOS:\n")
                res.appliedChanges.forEach { append("• $it\n") }
                append("\nLIMITACIONES REALES DE ANDROID:\n")
                res.limitations.forEach { append("• $it\n") }
            }
            toast("Configuración táctil guardada (X=$xFinal, Y=$yFinal)")
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f).apply { marginEnd = dp(6) })

        btnRow.addView(neonButton("Restablecer", primary = false) {
            prefs.sensitivityX = 50
            prefs.sensitivityY = 50
            renderCategory(SidebarCategory.SENSITIVITY)
            toast("Valores X e Y restablecidos a 50")
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f))
        root.addView(btnRow)
        root.addView(resultBox)

        root.addView(neonButton("Abrir ajustes táctiles / puntero del sistema", primary = false) {
            SensitivityController.openTouchOrInputSettings(this)
        })

        // Interactive real X/Y touch test pad
        root.addView(sectionLabel("PRUEBA TÁCTIL EN VIVO (X / Y REALES)"))
        val padCard = card()
        val liveReadout = bodyText("ΔX: 0 px  •  ΔY: 0 px  •  Velocidad: 0 px/s")
        val pad = TouchTestPadView(this).apply {
            setBackgroundColor(Color.parseColor("#0B0617"))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(165)
            ).apply { topMargin = dp(8) }
            onDeltaChanged = { dx, dy, speed ->
                liveReadout.text = "ΔX: %.1f px  •  ΔY: %.1f px  •  Velocidad: %.0f px/s".format(dx, dy, speed)
            }
        }
        padCard.addView(liveReadout)
        padCard.addView(pad)
        root.addView(padCard)
    }

    @SuppressLint("SetTextI18n")
    private fun buildAxisPanel(
        title: String,
        initial: Int,
        isVertical: Boolean,
        onUpdate: (Int, EditText) -> Unit
    ): View {
        val c = card()
        var current = initial.coerceIn(0, 100)
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(cardTitle(title), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val edit = EditText(this).apply {
            setText("$current")
            inputType = InputType.TYPE_CLASS_NUMBER
            setTextColor(Color.parseColor("#E879F9"))
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.bg_button_outline)
            layoutParams = LinearLayout.LayoutParams(dp(58), dp(36)).apply {
                marginStart = dp(6); marginEnd = dp(6)
            }
        }
        var seekRef: SeekBar? = null
        var vSeekRef: VerticalSensitivitySlider? = null

        val minus = smallStepButton("−") {
            current = (current - 1).coerceIn(0, 100)
            edit.setText("$current")
            seekRef?.progress = current
            vSeekRef?.progress = current
            onUpdate(current, edit)
        }
        val plus = smallStepButton("+") {
            current = (current + 1).coerceIn(0, 100)
            edit.setText("$current")
            seekRef?.progress = current
            vSeekRef?.progress = current
            onUpdate(current, edit)
        }
        header.addView(minus)
        header.addView(edit)
        header.addView(plus)
        c.addView(header)

        if (isVertical) {
            val vRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(0, dp(10), 0, dp(6))
            }
            val vSlider = VerticalSensitivitySlider(this).apply {
                max = 100
                progress = current
                layoutParams = LinearLayout.LayoutParams(dp(58), dp(170))
                onProgressChanged = { value ->
                    current = value
                    edit.setText("$current")
                    onUpdate(current, edit)
                }
            }
            vSeekRef = vSlider
            val guideCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), 0, 0, 0)
            }
            guideCol.addView(TextView(this).apply {
                text = "▲ 100 (Máx)"
                setTextColor(Color.parseColor("#E879F9"))
                textSize = 11f
                typeface = Typeface.DEFAULT_BOLD
            })
            guideCol.addView(bodyText("Deslizador vertical independiente\npara respuesta del eje Y.\nArrastra arriba o abajo."))
            guideCol.addView(TextView(this).apply {
                text = "▼ 0 (Mín)"
                setTextColor(Color.parseColor("#A78BFA"))
                textSize = 11f
            })
            vRow.addView(vSlider)
            vRow.addView(guideCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            c.addView(vRow)
        } else {
            val sb = SeekBar(this).apply {
                max = 100
                progress = current
                progressTintList = ColorStateList.valueOf(Color.parseColor("#A855F7"))
                thumbTintList = ColorStateList.valueOf(Color.parseColor("#F0ABFC"))
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, value: Int, fromUser: Boolean) {
                        if (fromUser) {
                            current = value
                            edit.setText("$current")
                            onUpdate(current, edit)
                        }
                    }
                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {}
                })
            }
            seekRef = sb
            val hRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(8), 0, 0)
            }
            hRow.addView(TextView(this).apply {
                text = "↔ X"
                setTextColor(Color.parseColor("#C084FC"))
                textSize = 11f
                typeface = Typeface.DEFAULT_BOLD
                setPadding(0, 0, dp(8), 0)
            })
            hRow.addView(sb, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            c.addView(hRow)
        }

        edit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val parsed = s?.toString()?.toIntOrNull() ?: return
                val clamped = parsed.coerceIn(0, 100)
                if (clamped != current) {
                    current = clamped
                    seekRef?.progress = clamped
                    vSeekRef?.progress = clamped
                    onUpdate(clamped, edit)
                }
            }
        })
        onUpdate(current, edit)
        return c
    }

    // ==================== 3. VENTANAS EMERGENTES ====================
    private fun renderPopupWindows(root: LinearLayout) {
        val compat = CompatibilityDetector.detect(this)
        val noteCard = card()
        noteCard.addView(cardTitle("Ventanas flotantes sobre el juego"))
        noteCard.addView(bodyText(
            "Soporte nativo de ventana libre: ${if (compat.supportsFreeform) "Compatible según capa Android (${compat.oemSkin})" else "Limitado en este dispositivo"}.\n" +
                "Si una app no permite ventana libre nativa, DESPERTAR te ofrece una Mini-Ventana Flotante integrada (mover, redimensionar, minimizar, maximizar y cerrar)."
        ))
        root.addView(noteCard)

        root.addView(sectionLabel("MINI-VENTANAS INTEGRADA DESPERTAR (FUNCIONA EN TODOS)"))
        val webRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("WhatsApp" to "https://web.whatsapp.com", "YouTube" to "https://m.youtube.com", "Chrome/Web" to "https://www.google.com").forEach { (name, url) ->
            webRow.addView(neonButton("↗ $name", primary = false) {
                if (!Settings.canDrawOverlays(this)) {
                    CompatibilityDetector.openPermissionSettings(this, "overlay")
                    toast("Autoriza superposición para abrir mini-ventanas.")
                } else {
                    DespertarOverlayService.openFloatingWeb(this, name, url)
                    toast("Mini-ventana $name abierta")
                }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(4) })
        }
        root.addView(webRow)

        val searchBox = EditText(this).apply {
            hint = "Buscar aplicación instalada…"
            setHintTextColor(Color.parseColor("#8B7AA8"))
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.bg_card_neon)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10); bottomMargin = dp(8) }
        }
        root.addView(searchBox)

        val appsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(appsContainer)

        var allApps: List<InstalledAppInfo> = emptyList()
        fun renderApps(filter: String) {
            appsContainer.removeAllViews()
            val list = if (filter.isBlank()) allApps else allApps.filter {
                it.label.contains(filter, ignoreCase = true) || it.packageName.contains(filter, ignoreCase = true)
            }
            if (list.isEmpty()) {
                appsContainer.addView(bodyText("No se encontraron aplicaciones para '$filter'."))
                return
            }
            list.take(35).forEach { app ->
                val row = card().apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                if (app.icon != null) {
                    row.addView(ImageView(this).apply {
                        setImageDrawable(app.icon)
                        layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(10) }
                    })
                }
                val info = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                info.addView(cardTitle(app.label))
                info.addView(bodyText(if (app.isInstalled) app.packageName else "Alternativa mini-ventana web"))
                row.addView(info)

                val openBtn = neonButton(if (app.isInstalled) "Abrir" else "Web", primary = app.isPinnedQuickApp) {
                    val res = PopupWindowManager.launchInFloatingWindow(this, app)
                    if (!res.launched && res.webFallbackUrl != null && Settings.canDrawOverlays(this)) {
                        DespertarOverlayService.openFloatingWeb(this, app.label, res.webFallbackUrl)
                    } else if (!res.usedFreeform && res.webFallbackUrl != null) {
                        AlertDialog.Builder(this)
                            .setTitle(app.label)
                            .setMessage(res.message)
                            .setPositiveButton("Abrir Mini-Ventana Web") { _, _ ->
                                if (Settings.canDrawOverlays(this)) {
                                    DespertarOverlayService.openFloatingWeb(this, app.label, res.webFallbackUrl)
                                } else {
                                    CompatibilityDetector.openPermissionSettings(this, "overlay")
                                }
                            }
                            .setNegativeButton("Entendido", null)
                            .show()
                    } else {
                        toast(res.message)
                    }
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34))
                    setPadding(dp(12), dp(2), dp(12), dp(2))
                }
                row.addView(openBtn)
                appsContainer.addView(row)
            }
        }

        searchBox.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) = renderApps(s?.toString() ?: "")
        })

        lifecycleScope.launch {
            allApps = withContext(Dispatchers.IO) { PopupWindowManager.loadApps(this@MainActivity) }
            renderApps("")
        }
    }

    // ==================== 4. MONITOR EN JUEGO ====================
    @SuppressLint("SetTextI18n")
    private fun renderMonitor(root: LinearLayout) {
        var cfg = prefs.getMonitorConfig()

        // Live preview card
        val previewContainer = card()
        previewContainer.addView(cardTitle("Vista previa en vivo"))
        val previewBadge = TextView(this).apply {
            text = "FPS N/D   --°C   --ms"
            setTextColor(Color.parseColor("#E879F9"))
            typeface = Typeface.MONOSPACE
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(10), dp(14), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(8) }
        }
        fun refreshPreview(snap: TelemetrySnapshot?) {
            val bgRes = when (cfg.style) {
                MonitorStyle.COMPACT -> R.drawable.bg_monitor_compact
                MonitorStyle.MINIMALIST -> R.drawable.bg_monitor_minimal
                MonitorStyle.GAMER -> R.drawable.bg_monitor_gamer
                MonitorStyle.TRANSPARENT -> R.drawable.bg_monitor_transparent
            }
            previewBadge.setBackgroundResource(bgRes)
            previewBadge.alpha = cfg.alphaPercent / 100f
            val fps = if (snap?.fps != null) "FPS ${snap.fps}" else "FPS N/D"
            val temp = snap?.temperatureCelsius?.let { "${it.toInt()}°C" } ?: "--°C"
            val ping = snap?.pingMs?.let { "${it}ms" } ?: "--ms"
            previewBadge.text = if (cfg.soloFps) {
                fps
            } else {
                buildList {
                    if (cfg.showFps) add(fps)
                    if (cfg.showTemp) add(temp)
                    if (cfg.showPing) add(ping)
                    if (cfg.showHz) add("${snap?.displayRefreshHz ?: 60}Hz")
                    if (cfg.showRam) add("RAM ${snap?.ramUsedPercent ?: 0}%")
                    if (cfg.showBattery) add("BAT ${snap?.batteryPercent ?: 0}%")
                }.joinToString("   ")
            }
        }
        previewContainer.addView(previewBadge)
        previewContainer.addView(bodyText("Honestidad FPS: DESPERTAR nunca sustituye la tasa de refresco (Hz) como FPS falsos del juego."))
        root.addView(previewContainer)
        liveMonitorPreviewUpdater = { refreshPreview(it) }
        refreshPreview(latestSnapshot)

        fun applyMonitorCfg() {
            prefs.saveMonitorConfig(cfg)
            refreshPreview(latestSnapshot)
            if (cfg.enabled && Settings.canDrawOverlays(this)) {
                if (!DespertarOverlayService.isRunning) {
                    DespertarOverlayService.start(this, DespertarOverlayService.ACTION_SHOW_MONITOR)
                    updateServiceButton()
                } else {
                    DespertarOverlayService.sendAction(this, DespertarOverlayService.ACTION_REFRESH_CONFIG)
                }
            } else if (DespertarOverlayService.isRunning) {
                DespertarOverlayService.sendAction(this, DespertarOverlayService.ACTION_REFRESH_CONFIG)
            }
        }

        val switchesCard = card()
        switchesCard.addView(styledCheck("Mostrar Monitor flotante independiente", cfg.enabled) {
            if (it && !Settings.canDrawOverlays(this)) {
                CompatibilityDetector.openPermissionSettings(this, "overlay")
                toast("Autoriza superposición para mostrar el monitor.")
                return@styledCheck
            }
            cfg = cfg.copy(enabled = it)
            applyMonitorCfg()
        })
        switchesCard.addView(styledCheck("SOLO FPS (solo el contador visible encima del juego)", cfg.soloFps) {
            cfg = cfg.copy(soloFps = it, enabled = if (it) true else cfg.enabled)
            applyMonitorCfg()
        })
        root.addView(switchesCard)

        root.addView(sectionLabel("ESTILO VISUAL"))
        val styleRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        MonitorStyle.values().forEach { style ->
            styleRow.addView(neonButton(style.label, cfg.style == style) {
                cfg = cfg.copy(style = style)
                applyMonitorCfg()
                renderCategory(SidebarCategory.MONITOR)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(4) })
        }
        root.addView(styleRow)

        val infoCard = card()
        infoCard.addView(cardTitle("Información visible"))
        infoCard.addView(styledCheck("FPS reales", cfg.showFps) { cfg = cfg.copy(showFps = it); applyMonitorCfg() })
        infoCard.addView(styledCheck("Temperatura", cfg.showTemp) { cfg = cfg.copy(showTemp = it); applyMonitorCfg() })
        infoCard.addView(styledCheck("Latencia de red (ping)", cfg.showPing) { cfg = cfg.copy(showPing = it); applyMonitorCfg() })
        infoCard.addView(styledCheck("Frecuencia pantalla (Hz) [etiquetada]", cfg.showHz) { cfg = cfg.copy(showHz = it); applyMonitorCfg() })
        infoCard.addView(styledCheck("Uso de RAM (%)", cfg.showRam) { cfg = cfg.copy(showRam = it); applyMonitorCfg() })
        infoCard.addView(styledCheck("Batería (%)", cfg.showBattery) { cfg = cfg.copy(showBattery = it); applyMonitorCfg() })
        root.addView(infoCard)

        val customCard = card()
        customCard.addView(cardTitle("Tamaño (${cfg.scalePercent}%) y Transparencia (${cfg.alphaPercent}%)"))
        customCard.addView(labeledSeek("Tamaño", cfg.scalePercent - 70, 80) {
            cfg = cfg.copy(scalePercent = 70 + it); applyMonitorCfg()
        })
        customCard.addView(labeledSeek("Transparencia", cfg.alphaPercent - 25, 75) {
            cfg = cfg.copy(alphaPercent = 25 + it); applyMonitorCfg()
        })
        root.addView(customCard)
    }

    // ==================== 5. MODO CONCENTRACIÓN ====================
    private fun renderFocusMode(root: LinearLayout) {
        val state = FocusModeController.getState(this)
        val mainCard = card(active = state.active)
        mainCard.addView(cardTitle(if (state.active) "CONCENTRACIÓN ACTIVA" else "Modo Concentración inactivo"))
        mainCard.addView(bodyText(
            "No Molestar (sistema): ${if (state.dndCurrentlyOn) "Encendido" else "Apagado"}\n" +
                "Timbre actual: ${state.ringerModeLabel}\n" +
                "Alertas interceptadas en sesión: ${state.suppressedCount}\n" +
                "Permiso No Molestar: ${if (state.dndPermissionGranted) "Autorizado" else "Pendiente"}\n" +
                "Listener de notificaciones: ${if (state.notificationListenerGranted) "Autorizado" else "Opcional / pendiente"}"
        ))
        mainCard.addView(neonButton(
            if (state.active) "DESACTIVAR CONCENTRACIÓN" else "ACTIVAR CONCENTRACIÓN",
            primary = true
        ) {
            val (_, msg) = FocusModeController.setFocusMode(this, !state.active)
            toast(msg)
            renderCategory(SidebarCategory.FOCUS_MODE)
        })
        root.addView(mainCard)

        val optsCard = card()
        optsCard.addView(cardTitle("Reglas de distracción"))
        optsCard.addView(styledCheck("Activar No Molestar automáticamente", prefs.focusAutoDnd) { prefs.focusAutoDnd = it })
        optsCard.addView(styledCheck("Silenciar volumen de notificaciones", prefs.focusMuteNotifications) { prefs.focusMuteNotifications = it })
        optsCard.addView(styledCheck("Restaurar ajustes previos al desactivar", prefs.autoRestoreFocusSettings) { prefs.autoRestoreFocusSettings = it })
        root.addView(optsCard)

        if (!state.dndPermissionGranted) {
            root.addView(neonButton("Otorgar permiso de No Molestar", primary = false) {
                CompatibilityDetector.openPermissionSettings(this, "dnd")
            })
        }
        if (!state.notificationListenerGranted) {
            root.addView(neonButton("Activar Acceso a Notificaciones (opcional)", primary = false) {
                CompatibilityDetector.openPermissionSettings(this, "notification_listener")
            })
        }
        root.addView(neonButton("Ajustes de sonido", primary = false) { FocusModeController.openSoundSettings(this) })
        root.addView(neonButton("Ajustes de notificaciones del sistema", primary = false) { FocusModeController.openNotificationSettings(this) })
        root.addView(neonButton("Ajustes de No Molestar / interrupciones", primary = false) { FocusModeController.openDndSettings(this) })
    }

    // ==================== 6. HERRAMIENTAS RÁPIDAS ====================
    private fun renderQuickTools(root: LinearLayout) {
        val actionsCard = card()
        actionsCard.addView(cardTitle("Captura y Grabación"))
        actionsCard.addView(neonButton("📸 Tomar captura de pantalla (PNG)", primary = true) {
            val acc = DespertarAccessibilityService.instance
            if (acc != null) {
                acc.captureScreenshot { _, msg ->
                    runOnUiThread { toast(msg) }
                }
            } else {
                MediaProjectionRequestActivity.launch(this, screenshotOnly = true)
            }
        })
        val rec = ScreenRecordService.isRecording
        actionsCard.addView(neonButton(
            if (rec) "■ Detener grabación MP4" else "● Grabar pantalla (MP4)",
            primary = rec
        ) {
            if (ScreenRecordService.isRecording) {
                ScreenRecordService.stopRecording(this)
            } else {
                MediaProjectionRequestActivity.launch(this, screenshotOnly = false, includeAudio = false)
            }
            binding.root.postDelayed({ renderCategory(SidebarCategory.QUICK_TOOLS) }, 400)
        })
        actionsCard.addView(neonButton("🎙 Solicitar permiso de micrófono (grabación con audio)", primary = false) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                MediaProjectionRequestActivity.launch(this, screenshotOnly = false, includeAudio = true)
            } else {
                audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        })
        actionsCard.addView(neonButton("🔒 Activar Bloqueo Táctil (overlay)", primary = false) {
            if (!Settings.canDrawOverlays(this)) {
                CompatibilityDetector.openPermissionSettings(this, "overlay")
                toast("Autoriza superposición para usar Bloqueo Táctil.")
            } else {
                DespertarOverlayService.start(this, DespertarOverlayService.ACTION_TOGGLE_TOUCH_LOCK)
            }
        })
        root.addView(actionsCard)

        val sysCard = card()
        sysCard.addView(cardTitle("Brillo, Volumen y Rotación"))
        val br = QuickToolsController.getScreenBrightness(this)
        sysCard.addView(labeledSeek("Brillo de pantalla", br, 255) { v ->
            if (!QuickToolsController.setScreenBrightness(this, v)) {
                toast("Otorga WRITE_SETTINGS para controlar brillo.")
            }
        })
        sysCard.addView(styledCheck("Brillo automático", QuickToolsController.isAutoBrightness(this)) {
            if (!QuickToolsController.setAutoBrightness(this, it)) {
                toast("Falta permiso WRITE_SETTINGS.")
            }
        })
        sysCard.addView(styledCheck("Rotación automática de pantalla", QuickToolsController.isAutoRotateEnabled(this)) {
            if (!QuickToolsController.setAutoRotate(this, it)) {
                toast("Falta permiso WRITE_SETTINGS.")
            }
        })
        val (mVol, mMax) = QuickToolsController.getVolume(this, AudioManager.STREAM_MUSIC)
        sysCard.addView(labeledSeek("Volumen Multimedia", mVol, mMax) {
            QuickToolsController.setVolume(this, AudioManager.STREAM_MUSIC, it)
        })
        val (rVol, rMax) = QuickToolsController.getVolume(this, AudioManager.STREAM_RING)
        sysCard.addView(labeledSeek("Volumen Timbre", rVol, rMax) {
            QuickToolsController.setVolume(this, AudioManager.STREAM_RING, it)
        })
        val (nVol, nMax) = QuickToolsController.getVolume(this, AudioManager.STREAM_NOTIFICATION)
        sysCard.addView(labeledSeek("Volumen Notificaciones", nVol, nMax) {
            QuickToolsController.setVolume(this, AudioManager.STREAM_NOTIFICATION, it)
        })
        root.addView(sysCard)

        root.addView(sectionLabel("ACCESOS RÁPIDOS DEL DISPOSITIVO"))
        listOf(
            "Wi-Fi" to Settings.ACTION_WIFI_SETTINGS,
            "Bluetooth" to Settings.ACTION_BLUETOOTH_SETTINGS,
            "Pantalla / Frecuencia Hz" to Settings.ACTION_DISPLAY_SETTINGS,
            "Batería" to Intent.ACTION_POWER_USAGE_SUMMARY,
            "Opciones de desarrollador" to Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS
        ).forEach { (label, action) ->
            root.addView(neonButton(label, primary = false) {
                QuickToolsController.openQuickSystemSetting(this, action)
            })
        }
    }

    // ==================== 7. PERFILES GAMER ====================
    private fun renderProfiles(root: LinearLayout) {
        root.addView(neonButton("+ Crear Nuevo Perfil Gamer", primary = true) {
            showProfileEditorDialog(null)
        })

        val activeId = prefs.activeProfileId
        prefs.getProfiles().forEach { profile ->
            val selected = profile.id == activeId
            val c = card(active = selected)
            c.addView(cardTitle((if (selected) "★ " else "☆ ") + profile.name))
            c.addView(bodyText(
                "Modo: ${profile.performanceMode.label}  •  Tacto X/Y: ${profile.sensitivityX} / ${profile.sensitivityY}\n" +
                    "Monitor: ${if (profile.monitorEnabled) "${profile.monitorStyle.label}${if (profile.soloFps) " (SOLO FPS)" else ""}" else "Oculto"}\n" +
                    "Concentración auto-DND: ${if (profile.focusAutoDnd) "Sí" else "No"}  •  Lado barra: ${profile.sidebarSide.label}"
            ))
            val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            btnRow.addView(neonButton(if (selected) "Activo / Reaplicar" else "Aplicar", primary = !selected) {
                val report = ProfileApplier.applyProfile(this, profile)
                AlertDialog.Builder(this)
                    .setTitle(report.profileName)
                    .setMessage(
                        buildString {
                            append("Aplicados:\n")
                            report.appliedItems.forEach { append("• $it\n") }
                            if (report.skippedItems.isNotEmpty()) {
                                append("\nOmitidos por permisos:\n")
                                report.skippedItems.forEach { append("• $it\n") }
                            }
                        }
                    )
                    .setPositiveButton("Listo", null)
                    .show()
                renderCategory(SidebarCategory.PROFILES)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f).apply { marginEnd = dp(4) })

            btnRow.addView(neonButton("Editar", primary = false) {
                showProfileEditorDialog(profile)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.8f).apply { marginEnd = dp(4) })

            if (!profile.isBuiltIn) {
                btnRow.addView(neonButton("Borrar", primary = false) {
                    prefs.deleteProfile(profile.id)
                    toast("Perfil eliminado")
                    renderCategory(SidebarCategory.PROFILES)
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.8f))
            }
            c.addView(btnRow)
            root.addView(c)
        }
    }

    private fun showProfileEditorDialog(existing: GamerProfile?) {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(10), dp(18), dp(4))
        }
        val nameEt = EditText(this).apply {
            hint = "Nombre del perfil (ej: MI PERFIL PRO)"
            setText(existing?.name ?: "")
        }
        val sensXEt = EditText(this).apply {
            hint = "Sensibilidad X (0-100)"
            inputType = InputType.TYPE_CLASS_NUMBER
            setText((existing?.sensitivityX ?: prefs.sensitivityX).toString())
        }
        val sensYEt = EditText(this).apply {
            hint = "Sensibilidad Y (0-100)"
            inputType = InputType.TYPE_CLASS_NUMBER
            setText((existing?.sensitivityY ?: prefs.sensitivityY).toString())
        }
        val dndChk = CheckBox(this).apply {
            text = "Activar No Molestar automáticamente"
            isChecked = existing?.focusAutoDnd ?: false
        }
        val soloFpsChk = CheckBox(this).apply {
            text = "Monitor en modo SOLO FPS"
            isChecked = existing?.soloFps ?: false
        }
        val rightSideChk = CheckBox(this).apply {
            text = "Barra lateral en lado DERECHO"
            isChecked = (existing?.sidebarSide ?: prefs.sidebarSide) == SidebarSide.RIGHT
        }
        layout.addView(nameEt)
        layout.addView(sensXEt)
        layout.addView(sensYEt)
        layout.addView(dndChk)
        layout.addView(soloFpsChk)
        layout.addView(rightSideChk)

        AlertDialog.Builder(this)
            .setTitle(if (existing == null) "Nuevo Perfil Gamer" else "Editar Perfil")
            .setView(layout)
            .setPositiveButton("Guardar") { _, _ ->
                val p = GamerProfile(
                    id = existing?.id ?: prefs.newCustomProfileId(),
                    name = nameEt.text.toString().trim().ifBlank { "PERFIL PERSONALIZADO" }.uppercase(),
                    isBuiltIn = existing?.isBuiltIn ?: false,
                    performanceMode = existing?.performanceMode ?: prefs.performanceMode,
                    sensitivityX = (sensXEt.text.toString().toIntOrNull() ?: 50).coerceIn(0, 100),
                    sensitivityY = (sensYEt.text.toString().toIntOrNull() ?: 50).coerceIn(0, 100),
                    pointerSpeed = existing?.pointerSpeed ?: prefs.pointerSpeedOffset,
                    monitorEnabled = existing?.monitorEnabled ?: true,
                    monitorStyle = existing?.monitorStyle ?: MonitorStyle.GAMER,
                    soloFps = soloFpsChk.isChecked,
                    focusAutoDnd = dndChk.isChecked,
                    focusMuteNotifications = dndChk.isChecked,
                    targetBrightness = existing?.targetBrightness ?: -1,
                    lockRotation = existing?.lockRotation ?: false,
                    sidebarSide = if (rightSideChk.isChecked) SidebarSide.RIGHT else SidebarSide.LEFT
                )
                prefs.upsertProfile(p)
                toast("Perfil '${p.name}' guardado")
                renderCategory(SidebarCategory.PROFILES)
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    // ==================== 8. AJUSTES GENERALES Y COMPATIBILIDAD ====================
    private fun renderSettings(root: LinearLayout) {
        val compat = CompatibilityDetector.detect(this)
        val diagCard = card()
        diagCard.addView(cardTitle("Compatibilidad Universal Detectada"))
        diagCard.addView(bodyText(
            "Fabricante / Modelo: ${compat.manufacturer} ${compat.model}\n" +
                "Capa Android: ${compat.oemSkin}\n" +
                "Versión Android: ${compat.androidVersion} (API ${compat.apiLevel})\n" +
                "SoC / Hardware: ${compat.socInfo}\n" +
                "Pantalla: ${compat.screenResolution} • ${compat.refreshRateHz} Hz (soporta: ${compat.supportedRefreshRates.joinToString("/")} Hz)\n" +
                "Ventanas libres nativas: ${if (compat.supportsFreeform) "Compatible" else "Limitado"} (flag dev: ${if (compat.freeformEnabledFlag) "Sí" else "No"})\n" +
                "Sensores térmicos /sys: ${if (compat.hasThermalZoneAccess) "Accesibles" else "Restringidos (usa batería)"}\n" +
                "Ahorro batería sistema: ${if (compat.isPowerSaveMode) "Activo" else "Inactivo"}"
        ))
        diagCard.addView(bodyText("Guía de estabilidad (${compat.oemSkin}):\n${compat.oemKeepAliveGuide}\n\n${compat.restrictionsNote}"))
        root.addView(diagCard)

        // Sidebar configuration
        val barCard = card()
        barCard.addView(cardTitle("Configuración de Barra Lateral"))
        val sideRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        SidebarSide.values().forEach { side ->
            sideRow.addView(neonButton("Lado ${side.label}", prefs.sidebarSide == side) {
                prefs.sidebarSide = side
                DespertarOverlayService.sendAction(this, DespertarOverlayService.ACTION_REFRESH_CONFIG)
                renderCategory(SidebarCategory.SETTINGS)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(5) })
        }
        barCard.addView(sideRow)
        barCard.addView(styledCheck("Mostrar indicador flotante cuando está oculta", prefs.showCollapsedIndicator) {
            prefs.showCollapsedIndicator = it
            DespertarOverlayService.sendAction(this, DespertarOverlayService.ACTION_REFRESH_CONFIG)
        })
        barCard.addView(styledCheck("Mantener pantalla encendida con barra abierta", prefs.keepScreenOnOverlay) {
            prefs.keepScreenOnOverlay = it
        })
        barCard.addView(labeledSeek("Opacidad de la barra (${prefs.sidebarAlphaPercent}%)", prefs.sidebarAlphaPercent - 50, 50) {
            prefs.sidebarAlphaPercent = 50 + it
            DespertarOverlayService.sendAction(this, DespertarOverlayService.ACTION_REFRESH_CONFIG)
        })
        root.addView(barCard)

        // Permissions matrix
        root.addView(sectionLabel("PERMISOS (SOLO LOS NECESARIOS)"))
        CompatibilityDetector.getPermissionStatuses(this).forEach { p ->
            val pc = card(active = p.granted)
            pc.addView(cardTitle("${if (p.granted) "✓ " else "○ "}${p.title}${if (p.isOptional) " (Opcional)" else ""}"))
            pc.addView(bodyText("${p.description}\nUso: ${p.requiredFor}"))
            if (!p.granted) {
                pc.addView(neonButton("Configurar permiso", primary = false) {
                    if (p.key == "notifications" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else if (p.key == "record_audio") {
                        audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    } else {
                        CompatibilityDetector.openPermissionSettings(this, p.key)
                    }
                })
            }
            root.addView(pc)
        }
    }

    // ==================== REUSABLE UI FACTORIES ====================
    private fun heroHeader(category: SidebarCategory): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, 0, 0, dp(10))
        addView(TextView(this@MainActivity).apply {
            text = category.title.uppercase()
            setTextColor(Color.WHITE)
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.09f
        })
        addView(TextView(this@MainActivity).apply {
            text = category.subtitle
            setTextColor(Color.parseColor("#C084FC"))
            textSize = 11.5f
        })
    }

    private fun sectionLabel(label: String): TextView = TextView(this).apply {
        text = label
        setTextColor(Color.parseColor("#A78BFA"))
        textSize = 10.5f
        typeface = Typeface.DEFAULT_BOLD
        letterSpacing = 0.09f
        setPadding(dp(2), dp(12), dp(2), dp(5))
    }

    private fun card(active: Boolean = false): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundResource(if (active) R.drawable.bg_card_active else R.drawable.bg_card_neon)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(10) }
    }

    private fun cardTitle(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(Color.WHITE)
        textSize = 13.5f
        typeface = Typeface.DEFAULT_BOLD
    }

    private fun bodyText(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(Color.parseColor("#DDD6FE"))
        textSize = 11.5f
        setLineSpacing(dp(2).toFloat(), 1.0f)
        setPadding(0, dp(4), 0, dp(4))
    }

    private fun neonButton(label: String, primary: Boolean, onClick: () -> Unit): Button = Button(this).apply {
        text = label
        isAllCaps = false
        setTextColor(Color.WHITE)
        textSize = 12f
        typeface = if (primary) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        setBackgroundResource(if (primary) R.drawable.bg_button_neon else R.drawable.bg_button_outline)
        minHeight = dp(40)
        minimumHeight = dp(40)
        setPadding(dp(14), dp(8), dp(14), dp(8))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6); bottomMargin = dp(4) }
        setOnClickListener { onClick() }
    }

    private fun smallStepButton(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        setTextColor(Color.WHITE)
        textSize = 16f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        setBackgroundResource(R.drawable.bg_button_outline)
        layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
        setOnClickListener { onClick() }
    }

    private fun styledCheck(label: String, checked: Boolean, onChange: (Boolean) -> Unit): CheckBox = CheckBox(this).apply {
        text = label
        isChecked = checked
        setTextColor(Color.parseColor("#F3E8FF"))
        textSize = 12f
        buttonTintList = ColorStateList.valueOf(Color.parseColor("#C084FC"))
        setOnCheckedChangeListener { _, isChecked -> onChange(isChecked) }
    }

    private fun labeledSeek(label: String, progress: Int, max: Int, onChange: (Int) -> Unit): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, dp(6), 0, dp(2))
        val tv = TextView(this@MainActivity).apply {
            text = label
            setTextColor(Color.parseColor("#C4B5FD"))
            textSize = 11f
        }
        val sb = SeekBar(this@MainActivity).apply {
            this.max = max
            this.progress = progress.coerceIn(0, max)
            progressTintList = ColorStateList.valueOf(Color.parseColor("#A855F7"))
            thumbTintList = ColorStateList.valueOf(Color.parseColor("#F0ABFC"))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, value: Int, fromUser: Boolean) {
                    if (fromUser) onChange(value)
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        addView(tv); addView(sb)
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
