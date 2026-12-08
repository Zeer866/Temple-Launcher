package com.temple.launcher

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.Display
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast
import java.util.Locale
import kotlin.math.roundToInt

class MainActivity : Activity() {

    private lateinit var root: FrameLayout
    private lateinit var base: FrameLayout
    private lateinit var overlay: FrameLayout
    private lateinit var startBtn: View

    private lateinit var wRam: TextView
    private lateinit var wRamBar: BarView
    private lateinit var wStor: TextView
    private lateinit var wStorBar: BarView
    private lateinit var wDisp: TextView
    private lateinit var wNet: TextView
    private lateinit var trayRam: TextView
    private lateinit var trayNet: TextView
    private lateinit var trayFps: TextView

    private val handler = Handler(Looper.getMainLooper())
    private var overlayKind = ""
    private var pageTick: (() -> Unit)? = null

    @Volatile
    private var currentFps = 0

    private var swAccum = 0L
    private var swStartAt = 0L
    private var swRunning = false

    private val fpsMeter = FpsMeter { fps -> currentFps = fps }

    private val ticker = object : Runnable {
        override fun run() {
            updateLive()
            handler.postDelayed(this, 1000)
        }
    }

    private val pageNames = listOf(
        "🧠  Rendimiento",
        "🖥  Pantalla y FPS",
        "🤖  Asistente de juegos",
        "🎮  Juegos",
        "💾  Almacenamiento",
        "🌐  Red",
        "⏱  Cronómetro",
        "ℹ  Sistema",
        "🎨  Personalización",
        "⚙  Ajustes rápidos"
    )

    // ------------------------------------------------------------------
    // Ciclo de vida
    // ------------------------------------------------------------------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        root = FrameLayout(this)
        root.background = wallpaperDrawable()

        base = FrameLayout(this)
        base.addView(buildDesktop(), FrameLayout.LayoutParams(MATCH, MATCH))
        base.addView(buildTaskbar(), FrameLayout.LayoutParams(MATCH, dp(64), Gravity.BOTTOM))

        overlay = FrameLayout(this)
        overlay.visibility = View.GONE
        overlay.isClickable = true
        overlay.setBackgroundColor(Color.parseColor("#80000000"))
        overlay.setOnClickListener { closeOverlay() }

        root.addView(base, FrameLayout.LayoutParams(MATCH, MATCH))
        root.addView(overlay, FrameLayout.LayoutParams(MATCH, MATCH))
        setContentView(root)

        startBtn.requestFocus()

        val prefs = Theme.prefs(this)
        val reopen = prefs.getInt("reopen", -1)
        if (reopen >= 0) {
            prefs.edit().remove("reopen").apply()
            root.post { openCenter(reopen) }
        }
    }

    override fun onResume() {
        super.onResume()
        handler.post(ticker)
        fpsMeter.start()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
        fpsMeter.stop()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (overlayKind.isNotEmpty()) closeOverlay()
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        // Un launcher nunca se cierra: Atrás solo cierra paneles.
        if (overlayKind.isNotEmpty()) closeOverlay()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            toggleStart()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    // ------------------------------------------------------------------
    // Utilidades
    // ------------------------------------------------------------------

    private fun lp(w: Int, h: Int, topDp: Int = 0): LinearLayout.LayoutParams {
        val p = LinearLayout.LayoutParams(w, h)
        p.topMargin = dp(topDp)
        return p
    }

    private fun levelColor(f: Float): Int =
        if (f > 0.85f) Theme.BAD else if (f > 0.7f) Theme.WARN else Theme.accent(this)

    private fun wallpaperDrawable(): GradientDrawable {
        val w = Theme.wallpapers[Theme.wallpaperIndex(this)]
        return GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.parseColor(w.second), Color.parseColor(w.third))
        )
    }

    private fun openSettings(action: String) {
        try {
            val i = Intent(action)
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(i)
        } catch (e: Exception) {
            try {
                val i2 = Intent(Settings.ACTION_SETTINGS)
                i2.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(i2)
            } catch (e2: Exception) {
                Toast.makeText(this, "No se pudieron abrir los ajustes", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun cleanRamWithFeedback(msg: TextView?) {
        val before = SysInfo.memory(this).avail
        SysInfo.cleanRam(this)
        msg?.text = "Limpiando…"
        handler.postDelayed({
            val freed = (SysInfo.memory(this).avail - before).coerceAtLeast(0L)
            val text = "Listo: se liberaron ~${SysInfo.fmt(freed)}"
            msg?.text = text
            Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
        }, 2000)
    }

    private fun reopenAfterRecreate(page: Int) {
        Theme.prefs(this).edit().putInt("reopen", page).apply()
        recreate()
    }

    private fun toggleButton(
        label: String,
        key: String,
        def: Boolean,
        onChange: () -> Unit = {}
    ): TextView {
        fun caption(): String {
            val on = Theme.prefs(this).getBoolean(key, def)
            return "$label: ${if (on) "SÍ" else "NO"}"
        }
        val b = tButton(this, caption()) { }
        b.setOnClickListener {
            val p = Theme.prefs(this)
            p.edit().putBoolean(key, !p.getBoolean(key, def)).apply()
            b.text = caption()
            onChange()
        }
        return b
    }

    // ------------------------------------------------------------------
    // Escritorio
    // ------------------------------------------------------------------

    private fun buildDesktop(): View {
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.HORIZONTAL
        wrap.setPadding(dp(48), dp(36), dp(48), dp(92))

        val left = linear(this, true)

        val clock = TextClock(this)
        clock.format12Hour = "HH:mm"
        clock.format24Hour = "HH:mm"
        clock.textSize = 60f
        clock.setTextColor(Theme.TEXT)
        left.addView(clock)

        val date = TextClock(this)
        date.format12Hour = "EEEE, d MMMM"
        date.format24Hour = "EEEE, d MMMM"
        date.textSize = 18f
        date.setTextColor(Theme.TEXT_DIM)
        left.addView(date)

        val icons = linear(this, true)
        icons.addView(desktopIcon("🛠", "Temple Center") { openCenter(0) })
        icons.addView(desktopIcon("🎮", "Juegos") { openCenter(3) })
        icons.addView(desktopIcon("🤖", "Asistente de juegos") { openCenter(2) })
        icons.addView(desktopIcon("🖥", "Pantalla y FPS") { openCenter(1) })
        icons.addView(desktopIcon("⚙", "Ajustes de Android") { openSettings(Settings.ACTION_SETTINGS) })
        left.addView(icons, lp(WRAP, WRAP, 28))

        wrap.addView(left, LinearLayout.LayoutParams(0, MATCH, 1f))

        val right = linear(this, true)
        right.addView(widget("🧠  RAM", { openCenter(0) }) { c ->
            wRam = tText(this, "", 18f, Theme.TEXT, true)
            wRamBar = BarView(this)
            c.addView(wRam)
            c.addView(wRamBar, lp(MATCH, dp(8), 8))
        }, lp(MATCH, WRAP, 0))
        right.addView(widget("💾  Almacenamiento", { openCenter(4) }) { c ->
            wStor = tText(this, "", 18f, Theme.TEXT, true)
            wStorBar = BarView(this)
            c.addView(wStor)
            c.addView(wStorBar, lp(MATCH, dp(8), 8))
        }, lp(MATCH, WRAP, 10))
        right.addView(widget("🖥  Pantalla", { openCenter(1) }) { c ->
            wDisp = tText(this, "", 18f, Theme.TEXT, true)
            c.addView(wDisp)
        }, lp(MATCH, WRAP, 10))
        right.addView(widget("🌐  Red", { openCenter(5) }) { c ->
            wNet = tText(this, "", 18f, Theme.TEXT, true)
            c.addView(wNet)
        }, lp(MATCH, WRAP, 10))

        wrap.addView(right, LinearLayout.LayoutParams(dp(320), MATCH))
        return wrap
    }

    private fun widget(title: String, onClick: () -> Unit, content: (LinearLayout) -> Unit): View {
        val c = linear(this, true)
        c.background = focusableBg(this, Theme.CARD_T, Theme.CARD_FOCUS, 14)
        c.setPadding(dp(16), dp(12), dp(16), dp(12))
        c.isFocusable = true
        c.isClickable = true
        c.setOnClickListener { onClick() }
        c.addView(tText(this, title, 13f, Theme.TEXT_DIM))
        content(c)
        return c
    }

    private fun desktopIcon(emoji: String, label: String, onClick: () -> Unit): View {
        val v = linear(this, false)
        v.gravity = Gravity.CENTER_VERTICAL
        v.isFocusable = true
        v.isClickable = true
        v.setPadding(dp(14), dp(8), dp(22), dp(8))
        v.background = focusableBg(this, Color.TRANSPARENT, Theme.CARD_FOCUS, 12)
        v.setOnClickListener { onClick() }
        v.addView(tText(this, emoji, 30f))
        val lbl = lp(WRAP, WRAP)
        lbl.leftMargin = dp(14)
        v.addView(tText(this, label, 18f), lbl)
        return v
    }

    // ------------------------------------------------------------------
    // Barra de tareas
    // ------------------------------------------------------------------

    private fun taskBtn(symbol: String, onClick: () -> Unit): TextView {
        val t = tText(this, symbol, 22f)
        t.gravity = Gravity.CENTER
        t.isFocusable = true
        t.isClickable = true
        t.background = focusableBg(this, Color.TRANSPARENT, Theme.CARD_FOCUS, 10)
        t.setOnClickListener { onClick() }
        val p = LinearLayout.LayoutParams(dp(54), dp(48))
        p.setMargins(dp(4), 0, dp(4), 0)
        t.layoutParams = p
        return t
    }

    private fun buildTaskbar(): View {
        val bar = FrameLayout(this)
        bar.setBackgroundColor(Theme.TASKBAR)

        val center = linear(this, false)
        center.gravity = Gravity.CENTER_VERTICAL

        val logo = LogoView(this)
        logo.isFocusable = true
        logo.isClickable = true
        logo.background = focusableBg(this, Color.TRANSPARENT, Theme.CARD_FOCUS, 10)
        logo.setOnClickListener { toggleStart() }
        val lpLogo = LinearLayout.LayoutParams(dp(54), dp(48))
        lpLogo.setMargins(dp(4), 0, dp(4), 0)
        logo.layoutParams = lpLogo
        startBtn = logo
        center.addView(logo)

        center.addView(taskBtn("🛠") { openCenter(0) })
        center.addView(taskBtn("🎮") { openCenter(3) })
        center.addView(taskBtn("🧹") { cleanRamWithFeedback(null) })
        center.addView(taskBtn("⚙") { openSettings(Settings.ACTION_SETTINGS) })
        bar.addView(center, FrameLayout.LayoutParams(WRAP, MATCH, Gravity.CENTER))

        val tray = linear(this, false)
        tray.gravity = Gravity.CENTER_VERTICAL
        tray.setPadding(0, 0, dp(28), 0)

        trayFps = tText(this, "", 14f, Theme.TEXT_DIM)
        trayFps.visibility = View.GONE
        trayNet = tText(this, "", 16f)
        trayRam = tText(this, "", 14f, Theme.TEXT_DIM)
        val tClock = TextClock(this)
        tClock.format12Hour = "HH:mm"
        tClock.format24Hour = "HH:mm"
        tClock.textSize = 16f
        tClock.setTextColor(Theme.TEXT)

        val gap = lp(WRAP, WRAP)
        gap.leftMargin = dp(14)
        val gap2 = lp(WRAP, WRAP)
        gap2.leftMargin = dp(14)
        val gap3 = lp(WRAP, WRAP)
        gap3.leftMargin = dp(14)
        tray.addView(trayFps)
        tray.addView(trayRam, gap)
        tray.addView(trayNet, gap2)
        tray.addView(tClock, gap3)

        bar.addView(tray, FrameLayout.LayoutParams(WRAP, MATCH, Gravity.END or Gravity.CENTER_VERTICAL))
        return bar
    }

    // ------------------------------------------------------------------
    // Actualización en vivo
    // ------------------------------------------------------------------

    private fun updateLive() {
        val m = SysInfo.memory(this)
        val pct = (m.usedFrac * 100).roundToInt()
        val dm = resources.displayMetrics
        val st = SysInfo.storage()
        val stUsed = st.first - st.second
        val net = SysInfo.network(this)
        val hz = SysInfo.display(this).refreshRate.roundToInt()

        wRam.text = "${SysInfo.fmt(m.used)} / ${SysInfo.fmt(m.total)}  ($pct%)"
        wRamBar.barColor = levelColor(m.usedFrac)
        wRamBar.progress = m.usedFrac
        wStor.text = "${SysInfo.fmt(stUsed)} / ${SysInfo.fmt(st.first)}"
        wStorBar.progress = if (st.first > 0) stUsed.toFloat() / st.first.toFloat() else 0f
        wDisp.text = "${dm.widthPixels}×${dm.heightPixels} · $hz Hz"
        wNet.text = net

        trayRam.text = "RAM $pct%"
        trayNet.text = when (net) {
            "Ethernet" -> "🔌"
            "Wi-Fi" -> "📶"
            else -> "⚠"
        }
        val showFps = Theme.prefs(this).getBoolean("show_fps", false)
        trayFps.visibility = if (showFps) View.VISIBLE else View.GONE
        trayFps.text = "FPS $currentFps"

        pageTick?.invoke()
    }

    // ------------------------------------------------------------------
    // Superposiciones (menú Inicio y Temple Center)
    // ------------------------------------------------------------------

    private fun openOverlay(kind: String) {
        overlay.removeAllViews()
        overlayKind = kind
        pageTick = null
        overlay.visibility = View.VISIBLE
        base.descendantFocusability = FrameLayout.FOCUS_BLOCK_DESCENDANTS
    }

    private fun closeOverlay() {
        overlay.removeAllViews()
        overlay.visibility = View.GONE
        overlayKind = ""
        pageTick = null
        base.descendantFocusability = FrameLayout.FOCUS_AFTER_DESCENDANTS
        startBtn.requestFocus()
    }

    private fun toggleStart() {
        if (overlayKind == "start") closeOverlay() else showStart()
    }

    private fun tileParams(w: Int): GridLayout.LayoutParams {
        val p = GridLayout.LayoutParams()
        p.width = w
        p.height = WRAP
        return p
    }

    private fun appTile(app: AppInfo, width: Int): View {
        val t = linear(this, true)
        t.gravity = Gravity.CENTER_HORIZONTAL
        t.setPadding(dp(6), dp(10), dp(6), dp(8))
        t.background = focusableBg(this, Color.TRANSPARENT, Theme.CARD_FOCUS, 12)
        t.isFocusable = true
        t.isClickable = true
        t.isLongClickable = true
        t.setOnClickListener {
            closeOverlay()
            Apps.launch(this, app)
        }
        t.setOnLongClickListener {
            val now = Apps.toggleGame(this, app)
            val text = if (now) "${app.label}: marcado como juego 🎮" else "${app.label}: ya no es juego"
            Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
            true
        }
        val icon = ImageView(this)
        val d = app.icon.constantState?.newDrawable() ?: app.icon
        icon.setImageDrawable(d)
        t.addView(icon, LinearLayout.LayoutParams(dp(52), dp(52)))
        val label = tText(this, app.label, 12f)
        label.gravity = Gravity.CENTER
        label.maxLines = 1
        label.ellipsize = TextUtils.TruncateAt.END
        t.addView(label, lp(MATCH, WRAP, 4))
        return t
    }

    private fun showStart() {
        openOverlay("start")
        val dm = resources.displayMetrics
        val w = (dm.widthPixels * 0.64f).toInt()
        val h = (dm.heightPixels * 0.78f).toInt()

        val panel = linear(this, true)
        panel.background = rounded(this, Theme.PANEL, 24)
        panel.setPadding(dp(28), dp(24), dp(28), dp(18))
        panel.isClickable = true
        val params = FrameLayout.LayoutParams(w, h, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        params.bottomMargin = dp(76)
        overlay.addView(panel, params)

        panel.addView(tText(this, "Recomendados", 16f, Theme.TEXT_DIM, true))
        val recRow = linear(this, false)
        panel.addView(recRow, lp(MATCH, WRAP, 6))
        panel.addView(tText(this, "Todas las aplicaciones", 16f, Theme.TEXT_DIM, true), lp(WRAP, WRAP, 12))

        val scroll = ScrollView(this)
        val grid = GridLayout(this)
        val cols = 6
        grid.columnCount = cols
        scroll.addView(grid, FrameLayout.LayoutParams(MATCH, WRAP))
        panel.addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))

        val footer = linear(this, false)
        footer.gravity = Gravity.CENTER_VERTICAL
        footer.addView(tText(this, "👤  Temple User", 16f), LinearLayout.LayoutParams(0, WRAP, 1f))
        footer.addView(tButton(this, "🛠  Temple Center") { openCenter(0) })
        val settingsLp = lp(WRAP, WRAP)
        settingsLp.leftMargin = dp(10)
        footer.addView(tButton(this, "⚙  Ajustes") {
            closeOverlay()
            openSettings(Settings.ACTION_SETTINGS)
        }, settingsLp)
        panel.addView(footer, lp(MATCH, WRAP, 12))

        val tileW = (w - dp(56)) / cols
        grid.addView(tText(this, "Cargando aplicaciones…", 16f, Theme.TEXT_DIM))

        Apps.loadAsync(this) { apps ->
            runOnUiThread {
                if (overlayKind != "start") return@runOnUiThread
                grid.removeAllViews()
                for (app in apps) grid.addView(appTile(app, tileW), tileParams(tileW))
                val byPkg = apps.associateBy { it.pkg }
                var shown = 0
                for (pkg in Apps.recents(this)) {
                    val a = byPkg[pkg] ?: continue
                    if (shown >= 6) break
                    recRow.addView(appTile(a, tileW), LinearLayout.LayoutParams(tileW, WRAP))
                    shown++
                }
                if (shown == 0) {
                    recRow.addView(tText(this, "Aún no hay apps recientes", 14f, Theme.TEXT_DIM))
                }
                panel.requestFocus()
            }
        }
    }

    // ------------------------------------------------------------------
    // Temple Center
    // ------------------------------------------------------------------

    private fun openCenter(initial: Int) {
        openOverlay("center")
        val dm = resources.displayMetrics
        val w = (dm.widthPixels * 0.88f).toInt()
        val h = (dm.heightPixels * 0.82f).toInt()

        val win = linear(this, true)
        win.background = rounded(this, Theme.PANEL, 22)
        win.isClickable = true
        val winParams = FrameLayout.LayoutParams(w, h, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        winParams.topMargin = (dm.heightPixels * 0.05f).toInt()
        overlay.addView(win, winParams)

        val titleBar = linear(this, false)
        titleBar.gravity = Gravity.CENTER_VERTICAL
        titleBar.setPadding(dp(24), dp(14), dp(18), dp(6))
        titleBar.addView(
            tText(this, "🛠  Temple Center", 18f, Theme.TEXT, true),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        titleBar.addView(tButton(this, "✕") { closeOverlay() })
        win.addView(titleBar, LinearLayout.LayoutParams(MATCH, WRAP))

        val bodyRow = linear(this, false)
        win.addView(bodyRow, LinearLayout.LayoutParams(MATCH, 0, 1f))

        val nav = linear(this, true)
        nav.setPadding(dp(14), dp(6), dp(8), dp(14))
        val navScroll = ScrollView(this)
        navScroll.addView(nav, FrameLayout.LayoutParams(MATCH, WRAP))
        bodyRow.addView(navScroll, LinearLayout.LayoutParams(dp(250), MATCH))

        val content = ScrollView(this)
        bodyRow.addView(content, LinearLayout.LayoutParams(0, MATCH, 1f))

        val navViews = ArrayList<TextView>()
        var current = -1

        fun select(i: Int) {
            if (i == current) return
            current = i
            pageTick = null
            for ((idx, v) in navViews.withIndex()) {
                v.background = focusableBg(
                    this,
                    if (idx == i) Theme.accentDim(this) else Color.TRANSPARENT,
                    Theme.CARD_FOCUS,
                    10
                )
            }
            content.removeAllViews()
            val box = linear(this, true)
            box.setPadding(dp(24), dp(10), dp(28), dp(24))
            content.addView(box, FrameLayout.LayoutParams(MATCH, WRAP))
            buildPage(i, box, w)
            content.scrollTo(0, 0)
            pageTick?.invoke()
        }

        for ((i, name) in pageNames.withIndex()) {
            val b = tButton(this, name) { select(i) }
            b.gravity = Gravity.START or Gravity.CENTER_VERTICAL
            b.setOnFocusChangeListener { _, has -> if (has) select(i) }
            navViews.add(b)
            nav.addView(b, lp(MATCH, WRAP, 4))
        }

        select(initial)
        overlay.post { navViews[initial].requestFocus() }
    }

    private fun buildPage(i: Int, box: LinearLayout, winW: Int) {
        val cw = winW - dp(250) - dp(56)
        when (i) {
            0 -> pageRendimiento(box)
            1 -> pagePantalla(box)
            2 -> pageAsistente(box)
            3 -> pageJuegos(box, cw)
            4 -> pageAlmacenamiento(box)
            5 -> pageRed(box)
            6 -> pageCronometro(box)
            7 -> pageSistema(box)
            8 -> pagePersonalizacion(box)
            else -> pageAjustes(box, cw)
        }
    }

    // --- 0: Rendimiento ------------------------------------------------

    private fun pageRendimiento(box: LinearLayout) {
        box.addView(tText(this, "Rendimiento", 26f, Theme.TEXT, true))
        val ramText = tText(this, "", 17f)
        val ramBar = BarView(this)
        val cpuText = tText(
            this,
            "Núcleos de CPU: ${Runtime.getRuntime().availableProcessors()}",
            16f,
            Theme.TEXT_DIM
        )
        val msg = tText(this, "", 15f, Theme.TEXT_DIM)

        box.addView(ramText, lp(WRAP, WRAP, 14))
        box.addView(ramBar, lp(MATCH, dp(14), 8))
        box.addView(cpuText, lp(WRAP, WRAP, 14))
        box.addView(tButton(this, "🧹  Limpiar RAM ahora") { cleanRamWithFeedback(msg) }, lp(WRAP, WRAP, 18))
        box.addView(msg, lp(WRAP, WRAP, 10))
        box.addView(
            tText(
                this,
                "La limpieza cierra procesos en segundo plano de otras apps. Android puede reabrir algunos automáticamente.",
                13f,
                Theme.TEXT_DIM
            ),
            lp(WRAP, WRAP, 14)
        )

        pageTick = {
            val m = SysInfo.memory(this)
            ramText.text = "RAM: ${SysInfo.fmt(m.used)} usada de ${SysInfo.fmt(m.total)} (libre ${SysInfo.fmt(m.avail)})"
            ramBar.barColor = levelColor(m.usedFrac)
            ramBar.progress = m.usedFrac
        }
    }

    // --- 1: Pantalla y FPS ---------------------------------------------

    private fun setPreferredMode(id: Int) {
        val attrs = window.attributes
        attrs.preferredDisplayModeId = id
        window.attributes = attrs
        Toast.makeText(this, "Modo de pantalla aplicado al launcher", Toast.LENGTH_SHORT).show()
    }

    private fun pagePantalla(box: LinearLayout) {
        val d = SysInfo.display(this)
        val dm = resources.displayMetrics
        box.addView(tText(this, "Pantalla y FPS", 26f, Theme.TEXT, true))
        box.addView(
            tText(this, "Resolución: ${dm.widthPixels}×${dm.heightPixels} · ${d.refreshRate.roundToInt()} Hz", 17f),
            lp(WRAP, WRAP, 12)
        )

        val fpsText = tText(this, "", 22f, Theme.TEXT, true)
        box.addView(fpsText, lp(WRAP, WRAP, 12))
        pageTick = { fpsText.text = "FPS del launcher: $currentFps" }

        box.addView(
            toggleButton("Mostrar FPS en la barra de tareas", "show_fps", false) { updateLive() },
            lp(WRAP, WRAP, 12)
        )

        box.addView(
            tText(this, "Modos de pantalla (solo para el launcher)", 16f, Theme.TEXT_DIM, true),
            lp(WRAP, WRAP, 18)
        )
        val modes = d.supportedModes.sortedWith(
            compareByDescending<Display.Mode> { it.physicalWidth }.thenByDescending { it.refreshRate }
        )
        val cur = d.mode.modeId
        for (m in modes) {
            val mark = if (m.modeId == cur) "  ✓" else ""
            val label = "${m.physicalWidth}×${m.physicalHeight} @ ${m.refreshRate.roundToInt()} Hz$mark"
            box.addView(tButton(this, label) { setPreferredMode(m.modeId) }, lp(WRAP, WRAP, 6))
        }

        box.addView(
            tButton(this, "🖥  Abrir ajustes de pantalla de Android") {
                openSettings(Settings.ACTION_DISPLAY_SETTINGS)
            },
            lp(WRAP, WRAP, 18)
        )
        box.addView(
            tText(
                this,
                "Nota: Android no permite limitar los FPS de otros juegos sin permisos de sistema (root o ADB). " +
                    "Aquí puedes medir los FPS y elegir el modo de pantalla del launcher.",
                13f,
                Theme.TEXT_DIM
            ),
            lp(WRAP, WRAP, 14)
        )
    }

    // --- 2: Asistente de juegos ----------------------------------------

    private fun pageAsistente(box: LinearLayout) {
        box.addView(tText(this, "Asistente de juegos", 26f, Theme.TEXT, true))
        box.addView(
            tText(this, "Revisa tu TV y te dice cómo dejarla lista para jugar.", 14f, Theme.TEXT_DIM),
            lp(WRAP, WRAP, 4)
        )

        val result = linear(this, true)
        var latency = -2L

        fun render() {
            result.removeAllViews()
            val m = SysInfo.memory(this)
            val st = SysInfo.storage()
            val d = SysInfo.display(this)
            val net = SysInfo.network(this)
            var score = 100
            val items = ArrayList<Pair<Int, String>>()

            val freePct = (m.avail * 100 / m.total).toInt()
            if (freePct < 15) {
                score -= 30
                items.add(Pair(Theme.BAD, "RAM libre muy baja ($freePct%). Pulsa «Optimizar ahora»."))
            } else if (freePct < 30) {
                score -= 15
                items.add(Pair(Theme.WARN, "RAM libre justa ($freePct%). Conviene optimizar."))
            } else {
                items.add(Pair(Theme.GOOD, "RAM libre correcta ($freePct%)."))
            }

            val freeGb = st.second / 1073741824.0
            val freeGbText = String.format(Locale.US, "%.1f", freeGb)
            if (freeGb < 2.0) {
                score -= 20
                items.add(Pair(Theme.BAD, "Poco almacenamiento libre ($freeGbText GB). Borra apps o datos."))
            } else if (freeGb < 5.0) {
                score -= 8
                items.add(Pair(Theme.WARN, "Almacenamiento libre justo ($freeGbText GB)."))
            } else {
                items.add(Pair(Theme.GOOD, "Almacenamiento libre correcto ($freeGbText GB)."))
            }

            if (net == "Ethernet") {
                items.add(Pair(Theme.GOOD, "Conexión por cable: ideal para juegos online."))
            } else if (net == "Wi-Fi") {
                score -= 5
                items.add(Pair(Theme.WARN, "Estás en Wi-Fi. Con cable Ethernet tendrás menos latencia."))
            } else if (net == "Sin conexión") {
                score -= 15
                items.add(Pair(Theme.BAD, "Sin conexión a internet."))
            } else {
                score -= 10
                items.add(Pair(Theme.WARN, "Conexión: $net."))
            }

            val hz = d.refreshRate.roundToInt()
            if (hz < 59) {
                score -= 10
                items.add(Pair(Theme.WARN, "Pantalla a $hz Hz. Revisa los modos en «Pantalla y FPS»."))
            } else {
                items.add(Pair(Theme.GOOD, "Pantalla a $hz Hz."))
            }

            if (latency == -2L) {
                items.add(Pair(Theme.TEXT_DIM, "Latencia: sin probar. Pulsa «Probar latencia»."))
            } else if (latency < 0L) {
                score -= 10
                items.add(Pair(Theme.BAD, "Latencia: sin respuesta de internet."))
            } else if (latency < 40L) {
                items.add(Pair(Theme.GOOD, "Latencia excelente ($latency ms)."))
            } else if (latency < 90L) {
                score -= 5
                items.add(Pair(Theme.WARN, "Latencia aceptable ($latency ms)."))
            } else {
                score -= 15
                items.add(Pair(Theme.BAD, "Latencia alta ($latency ms)."))
            }

            if (score < 0) score = 0
            val scoreColor = if (score >= 80) Theme.GOOD else if (score >= 55) Theme.WARN else Theme.BAD
            result.addView(tText(this, "Preparación: $score / 100", 30f, scoreColor, true), lp(WRAP, WRAP, 16))
            val bar = BarView(this)
            bar.barColor = scoreColor
            bar.progress = score / 100f
            result.addView(bar, lp(MATCH, dp(12), 8))
            for ((c, t) in items) {
                result.addView(tText(this, "● $t", 16f, c), lp(WRAP, WRAP, 10))
            }
        }

        box.addView(result)
        render()

        box.addView(
            tButton(this, "⚡  Optimizar ahora") {
                cleanRamWithFeedback(null)
                handler.postDelayed({ render() }, 2300)
            },
            lp(WRAP, WRAP, 18)
        )
        box.addView(
            tButton(this, "📡  Probar latencia") {
                SysInfo.ping("1.1.1.1", 443) { ms ->
                    runOnUiThread {
                        latency = ms
                        render()
                    }
                }
            },
            lp(WRAP, WRAP, 8)
        )
        box.addView(
            toggleButton("Limpiar RAM al abrir un juego", "clean_before_game", true),
            lp(WRAP, WRAP, 8)
        )
        box.addView(tText(this, "Consejos", 16f, Theme.TEXT_DIM, true), lp(WRAP, WRAP, 18))
        box.addView(
            tText(
                this,
                "• Activa el «Modo juego» (ALLM) en los ajustes de imagen de tu TV.\n" +
                    "• Usa cable HDMI de alta velocidad para 120 Hz.\n" +
                    "• Cierra apps pesadas antes de jugar.\n" +
                    "• Reinicia el TV si se siente lento.",
                14f,
                Theme.TEXT_DIM
            ),
            lp(WRAP, WRAP, 6)
        )
    }

    // --- 3: Juegos -----------------------------------------------------

    private fun pageJuegos(box: LinearLayout, contentW: Int) {
        box.addView(tText(this, "Juegos", 26f, Theme.TEXT, true))
        box.addView(
            tText(
                this,
                "Mantén pulsado OK sobre una app (en Inicio o aquí) para marcarla o desmarcarla como juego.",
                14f,
                Theme.TEXT_DIM
            ),
            lp(WRAP, WRAP, 6)
        )
        box.addView(
            toggleButton("Limpiar RAM al abrir un juego", "clean_before_game", true),
            lp(WRAP, WRAP, 12)
        )

        val cols = 5
        val grid = GridLayout(this)
        grid.columnCount = cols
        box.addView(grid, lp(MATCH, WRAP, 12))
        val tileW = (contentW - dp(8)) / cols
        grid.addView(tText(this, "Buscando juegos…", 15f, Theme.TEXT_DIM))

        Apps.loadAsync(this) { apps ->
            runOnUiThread {
                if (overlayKind != "center") return@runOnUiThread
                grid.removeAllViews()
                val games = apps.filter { Apps.isGame(this, it) }
                if (games.isEmpty()) {
                    grid.addView(tText(this, "Aún no hay juegos marcados.", 15f, Theme.TEXT_DIM))
                } else {
                    for (g in games) grid.addView(appTile(g, tileW), tileParams(tileW))
                }
            }
        }
    }

    // --- 4: Almacenamiento ---------------------------------------------

    private fun pageAlmacenamiento(box: LinearLayout) {
        box.addView(tText(this, "Almacenamiento", 26f, Theme.TEXT, true))
        val st = SysInfo.storage()
        val used = st.first - st.second
        val frac = if (st.first > 0) used.toFloat() / st.first.toFloat() else 0f
        box.addView(
            tText(
                this,
                "Usado ${SysInfo.fmt(used)} de ${SysInfo.fmt(st.first)} (libre ${SysInfo.fmt(st.second)})",
                17f
            ),
            lp(WRAP, WRAP, 14)
        )
        val bar = BarView(this)
        bar.barColor = levelColor(frac)
        bar.progress = frac
        box.addView(bar, lp(MATCH, dp(14), 8))

        val count = tText(this, "Aplicaciones instaladas: …", 16f, Theme.TEXT_DIM)
        box.addView(count, lp(WRAP, WRAP, 14))
        Apps.loadAsync(this) { apps ->
            runOnUiThread { count.text = "Aplicaciones instaladas: ${apps.size}" }
        }

        box.addView(
            tButton(this, "💾  Abrir almacenamiento de Android") {
                openSettings(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
            },
            lp(WRAP, WRAP, 18)
        )
    }

    // --- 5: Red --------------------------------------------------------

    private fun testPing(host: String, port: Int, out: TextView) {
        out.append("Probando $host…\n")
        SysInfo.ping(host, port) { ms ->
            runOnUiThread {
                out.append(if (ms >= 0L) "$host: $ms ms\n" else "$host: sin respuesta\n")
            }
        }
    }

    private fun pageRed(box: LinearLayout) {
        box.addView(tText(this, "Red", 26f, Theme.TEXT, true))
        val netText = tText(this, "", 17f)
        box.addView(netText, lp(WRAP, WRAP, 12))
        val out = tText(this, "", 15f, Theme.TEXT_DIM)

        box.addView(
            tButton(this, "📡  Probar latencia (Cloudflare 1.1.1.1)") { testPing("1.1.1.1", 443, out) },
            lp(WRAP, WRAP, 16)
        )
        box.addView(
            tButton(this, "📡  Probar latencia (Google 8.8.8.8)") { testPing("8.8.8.8", 443, out) },
            lp(WRAP, WRAP, 8)
        )
        box.addView(
            tButton(this, "📶  Ajustes de Wi-Fi de Android") { openSettings(Settings.ACTION_WIFI_SETTINGS) },
            lp(WRAP, WRAP, 8)
        )
        box.addView(out, lp(WRAP, WRAP, 14))

        pageTick = { netText.text = "Conexión actual: ${SysInfo.network(this)}" }
    }

    // --- 6: Cronómetro -------------------------------------------------

    private fun pageCronometro(box: LinearLayout) {
        box.addView(tText(this, "Cronómetro de sesión", 26f, Theme.TEXT, true))
        box.addView(
            tText(this, "Mide cuánto llevas jugando.", 14f, Theme.TEXT_DIM),
            lp(WRAP, WRAP, 4)
        )
        val timeText = tText(this, "00:00:00", 54f, Theme.TEXT, true)
        box.addView(timeText, lp(WRAP, WRAP, 16))

        val toggle = tButton(this, if (swRunning) "⏸  Pausar" else "▶  Iniciar") { }
        toggle.setOnClickListener {
            if (swRunning) {
                swAccum += System.currentTimeMillis() - swStartAt
                swRunning = false
            } else {
                swStartAt = System.currentTimeMillis()
                swRunning = true
            }
            toggle.text = if (swRunning) "⏸  Pausar" else "▶  Iniciar"
        }
        box.addView(toggle, lp(WRAP, WRAP, 16))

        val reset = tButton(this, "⟲  Reiniciar") {
            swAccum = 0L
            swStartAt = 0L
            swRunning = false
            toggle.text = "▶  Iniciar"
        }
        box.addView(reset, lp(WRAP, WRAP, 8))

        pageTick = {
            val elapsed = swAccum + (if (swRunning) System.currentTimeMillis() - swStartAt else 0L)
            val s = elapsed / 1000L
            timeText.text = String.format(Locale.US, "%02d:%02d:%02d", s / 3600L, (s / 60L) % 60L, s % 60L)
        }
    }

    // --- 7: Sistema ----------------------------------------------------

    private fun row(box: LinearLayout, k: String, v: String) {
        val r = linear(this, false)
        r.addView(tText(this, k, 16f, Theme.TEXT_DIM), LinearLayout.LayoutParams(dp(190), WRAP))
        r.addView(tText(this, v, 16f), LinearLayout.LayoutParams(0, WRAP, 1f))
        box.addView(r, lp(MATCH, WRAP, 10))
    }

    private fun pageSistema(box: LinearLayout) {
        box.addView(tText(this, "Sistema", 26f, Theme.TEXT, true))
        val dm = resources.displayMetrics
        val m = SysInfo.memory(this)
        row(box, "Fabricante", Build.MANUFACTURER)
        row(box, "Modelo", Build.MODEL)
        row(box, "Dispositivo", Build.DEVICE)
        row(box, "Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        row(box, "Arquitectura", Build.SUPPORTED_ABIS.joinToString(", "))
        row(box, "Núcleos de CPU", Runtime.getRuntime().availableProcessors().toString())
        row(box, "RAM total", SysInfo.fmt(m.total))
        row(box, "Resolución", "${dm.widthPixels}×${dm.heightPixels}")
        row(box, "Densidad", "${dm.densityDpi} dpi")
        row(box, "Temple Launcher", "1.0")
    }

    // --- 8: Personalización --------------------------------------------

    private fun pagePersonalizacion(box: LinearLayout) {
        box.addView(tText(this, "Personalización", 26f, Theme.TEXT, true))

        box.addView(tText(this, "Color de acento", 16f, Theme.TEXT_DIM, true), lp(WRAP, WRAP, 14))
        val current = Theme.prefs(this).getString("accent", "Azul") ?: "Azul"
        for (name in Theme.accents.keys) {
            val label = if (name == current) "$name  ✓" else name
            box.addView(
                tButton(this, label) {
                    Theme.prefs(this).edit().putString("accent", name).apply()
                    reopenAfterRecreate(8)
                },
                lp(WRAP, WRAP, 6)
            )
        }

        box.addView(tText(this, "Fondo de pantalla", 16f, Theme.TEXT_DIM, true), lp(WRAP, WRAP, 18))
        val curWp = Theme.wallpaperIndex(this)
        for ((i, wp) in Theme.wallpapers.withIndex()) {
            val label = if (i == curWp) "${wp.first}  ✓" else wp.first
            box.addView(
                tButton(this, label) {
                    Theme.prefs(this).edit().putInt("wallpaper", i).apply()
                    reopenAfterRecreate(8)
                },
                lp(WRAP, WRAP, 6)
            )
        }
    }

    // --- 9: Ajustes rápidos --------------------------------------------

    private fun pageAjustes(box: LinearLayout, contentW: Int) {
        box.addView(tText(this, "Ajustes rápidos", 26f, Theme.TEXT, true))
        box.addView(
            tText(this, "Atajos a los ajustes de Android.", 14f, Theme.TEXT_DIM),
            lp(WRAP, WRAP, 4)
        )
        val items = listOf(
            Pair("📶  Wi-Fi", Settings.ACTION_WIFI_SETTINGS),
            Pair("🔵  Bluetooth", Settings.ACTION_BLUETOOTH_SETTINGS),
            Pair("🖥  Pantalla", Settings.ACTION_DISPLAY_SETTINGS),
            Pair("🔊  Sonido", Settings.ACTION_SOUND_SETTINGS),
            Pair("📦  Aplicaciones", Settings.ACTION_APPLICATION_SETTINGS),
            Pair("💾  Almacenamiento", Settings.ACTION_INTERNAL_STORAGE_SETTINGS),
            Pair("♿  Accesibilidad", Settings.ACTION_ACCESSIBILITY_SETTINGS),
            Pair("🕒  Fecha y hora", Settings.ACTION_DATE_SETTINGS),
            Pair("🌍  Idioma", Settings.ACTION_LOCALE_SETTINGS),
            Pair("🏠  Launcher predeterminado", Settings.ACTION_HOME_SETTINGS),
            Pair("⚙  Todos los ajustes", Settings.ACTION_SETTINGS)
        )
        val grid = GridLayout(this)
        grid.columnCount = 2
        box.addView(grid, lp(MATCH, WRAP, 14))
        val cellW = (contentW - dp(8)) / 2
        for ((label, action) in items) {
            val b = tButton(this, label) { openSettings(action) }
            val p = GridLayout.LayoutParams()
            p.width = cellW - dp(8)
            p.height = WRAP
            p.setMargins(0, dp(4), dp(8), dp(4))
            grid.addView(b, p)
        }
    }
}
