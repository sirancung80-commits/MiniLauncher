package com.mini.launcher

import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.app.WallpaperManager
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.*
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.*
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.*
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.*
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.abs
import kotlin.math.ceil

data class AppEntry(
    val label: String,
    val packageName: String,
    val componentName: ComponentName,
    val icon: Drawable,
    val category: String,
    val launchCount: Int
)

enum class ScrollEffect(val title: String) {
    CLASSIC("Classic"),
    TURNTABLE("Turntable"),
    DEPTH("Depth"),
    ZOOM_OUT("Zoom Out")
}

enum class LauncherFont(val title: String, val family: String, val style: Int) {
    MODERN_SANS("Modern Sans", "sans-serif-medium", Typeface.NORMAL),
    LIGHT_CLEAN("Light Elegan", "sans-serif-light", Typeface.NORMAL),
    ROUNDED("Casual / Tegak", "sans-serif", Typeface.NORMAL),
    BOLD_PRO("Tegas / Bold", "sans-serif-condensed", Typeface.BOLD)
}

enum class LauncherTheme(
    val title: String,
    val glassBg: String,
    val cardBg: String,
    val borderColor: String,
    val accentColor: String,
    val textColor: String,
    val subTextColor: String,
    val isLight: Boolean
) {
    ZEN_GLASS("Zen Glass (Gelap Kaca)", "#7812161F", "#E6141923", "#4DFFFFFF", "#FF2196F3", "#FFFFFFFF", "#B3FFFFFF", false),
    CRYSTAL_LIGHT("Crystal Light (Kaca Terang)", "#B8FFFFFF", "#F2F5F7FA", "#4D000000", "#FF1976D2", "#FF14181F", "#B314181F", true),
    ROG_DARK("ROG Cyber (Hitam Merah)", "#85140C10", "#EB1A0F14", "#55FF5252", "#FFFF1744", "#FFFFFFFF", "#B3FFCDD2", false),
    ZEN_OCEAN("Zen Ocean (Biru Tua)", "#80091E36", "#EB0D2642", "#554FC3F7", "#FF00B0FF", "#FFFFFFFF", "#B3B3E5FC", false),
    EMERALD_MIST("Emerald Mist (Hijau)", "#800A261D", "#EB0E3327", "#5569F0AE", "#FF00E676", "#FFFFFFFF", "#B3B9F6CA", false)
}

class MainActivity : Activity() {

    private val prefs by lazy { getSharedPreferences("zen_launcher_prefs", Context.MODE_PRIVATE) }

    // Layer Utama
    private lateinit var rootLayout: FrameLayout
    private lateinit var homeStageContainer: FrameLayout
    private lateinit var homeMainColumn: LinearLayout
    private lateinit var clockText: TextView
    private lateinit var dateBatteryText: TextView
    private lateinit var widgetContainer: FrameLayout
    private lateinit var pagerView: ZenPagerView
    private lateinit var pageIndicator: TextView
    private lateinit var searchBar: LinearLayout
    private lateinit var searchText: TextView
    private lateinit var manageQuickBtn: TextView
    private lateinit var dockContainer: LinearLayout

    // Overlay Modern (Sneak Peek Panel, App Drawer Layar Penuh, Folder Kaca)
    private lateinit var sneakPeekTray: LinearLayout
    private lateinit var sneakPeekTitle: TextView
    private lateinit var appDrawerOverlay: LinearLayout
    private lateinit var drawerSearchInput: EditText
    private lateinit var drawerGrid: GridView
    private lateinit var drawerTabAll: TextView
    private lateinit var drawerTabSmart: TextView
    private lateinit var drawerTabLocked: TextView
    private lateinit var folderOverlay: FrameLayout
    private lateinit var folderCard: LinearLayout
    private lateinit var folderTitleView: TextView
    private lateinit var folderGrid: GridView

    private lateinit var appWidgetManager: AppWidgetManager
    private lateinit var appWidgetHost: AppWidgetHost
    private lateinit var iconPackEngine: IconPackEngine
    private lateinit var swipeDetector: GestureDetector

    private var allApps: List<AppEntry> = emptyList()
    private var drawerMode = 0 // 0 = Semua, 1 = Sering Dipakai, 2 = Terkunci
    private var isSneakPeekOpen = false
    private var isDrawerOpen = false
    private var isFolderOpen = false
    private var topSystemInset = 0
    private var bottomSystemInset = 0

    companion object {
        private const val REQ_PICK_WIDGET = 101
        private const val REQ_CONFIGURE_WIDGET = 102
        private const val REQ_PICK_WALLPAPER = 103
    }

    // Pengaturan tersimpan
    private var isTwoLayerMode: Boolean
        get() = prefs.getBoolean("two_layer_mode", true)
        set(v) = prefs.edit().putBoolean("two_layer_mode", v).apply()

    private var isSmartGroupEnabled: Boolean
        get() = prefs.getBoolean("smart_group", true)
        set(v) = prefs.edit().putBoolean("smart_group", v).apply()

    private var currentEffect: ScrollEffect
        get() = ScrollEffect.values().getOrElse(prefs.getInt("scroll_effect", 1)) { ScrollEffect.TURNTABLE }
        set(v) = prefs.edit().putInt("scroll_effect", v.ordinal).apply()

    private var currentTheme: LauncherTheme
        get() = LauncherTheme.values().getOrElse(prefs.getInt("color_theme", 0)) { LauncherTheme.ZEN_GLASS }
        set(v) = prefs.edit().putInt("color_theme", v.ordinal).apply()

    private var currentFont: LauncherFont
        get() = LauncherFont.values().getOrElse(prefs.getInt("font_style", 0)) { LauncherFont.MODERN_SANS }
        set(v) = prefs.edit().putInt("font_style", v.ordinal).apply()

    private var gridCols: Int
        get() = prefs.getInt("grid_cols", 4)
        set(v) = prefs.edit().putInt("grid_cols", v).apply()

    private var gridRows: Int
        get() = prefs.getInt("grid_rows", 4)
        set(v) = prefs.edit().putInt("grid_rows", v).apply()

    private var selectedIconPack: String
        get() = prefs.getString("icon_pack_pkg", "") ?: ""
        set(v) = prefs.edit().putString("icon_pack_pkg", v).apply()

    private val clockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            updateClockAndBattery()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        appWidgetManager = AppWidgetManager.getInstance(this)
        appWidgetHost = AppWidgetHost(this, 2048)
        iconPackEngine = IconPackEngine(this)
        iconPackEngine.loadIconPack(selectedIconPack)

        setupGestures()
        buildModernUI()
        applyThemeStyles()
        refreshLauncherData()
        updateClockAndBattery()
    }

    private fun enableEdgeToEdge() {
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        )
    }

    override fun onStart() {
        super.onStart()
        appWidgetHost.startListening()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }
        registerReceiver(clockReceiver, filter)
        updateClockAndBattery()
    }

    override fun onStop() {
        super.onStop()
        appWidgetHost.stopListening()
        try { unregisterReceiver(clockReceiver) } catch (_: Exception) {}
    }

    override fun onResume() {
        super.onResume()
        refreshLauncherData()
        updateClockAndBattery()
    }

    private fun setupGestures() {
        swipeDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                if (e1 == null || isDrawerOpen || isFolderOpen || isSneakPeekOpen) return false
                val dy = e1.y - e2.y
                val dx = abs(e1.x - e2.x)
                if (dy > dp(55) && dy > dx * 1.4f && abs(velocityY) > 220) {
                    openAppDrawer()
                    return true
                }
                return false
            }

            override fun onLongPress(e: MotionEvent) {
                if (!isDrawerOpen && !isFolderOpen && !isSneakPeekOpen) {
                    enterSneakPeekMode()
                }
            }
        })
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        swipeDetector.onTouchEvent(ev)
        return super.dispatchTouchEvent(ev)
    }

    private fun buildModernUI() {
        rootLayout = FrameLayout(this)

        // 1. PANGGUNG UTAMA BERANDA (Bisa mengecil untuk Live Sneak Peek)
        homeStageContainer = FrameLayout(this)

        homeMainColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(36), dp(16), dp(16))
        }

        // A. Header Jam & Cuaca/Baterai ala ASUS ZenUI
        val headerBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(10), dp(8), dp(12))
        }

        clockText = TextView(this).apply {
            text = "07:00"
            textSize = 48f
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            setTextColor(Color.WHITE)
            setShadowLayer(8f, 0f, 2f, Color.parseColor("#66000000"))
            setOnClickListener {
                try {
                    startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS))
                } catch (_: Exception) {}
            }
        }

        dateBatteryText = TextView(this).apply {
            text = "Selasa, 8 Des  •  🔋 100%"
            textSize = 14f
            setTextColor(Color.parseColor("#E6FFFFFF"))
            setShadowLayer(6f, 0f, 1f, Color.parseColor("#80000000"))
            setPadding(dp(2), dp(2), 0, 0)
            setOnClickListener {
                try {
                    val uri = CalendarContract.CONTENT_URI.buildUpon().appendPath("time").build()
                    startActivity(Intent(Intent.ACTION_VIEW, uri))
                } catch (_: Exception) {}
            }
        }

        headerBox.addView(clockText)
        headerBox.addView(dateBatteryText)
        homeMainColumn.addView(headerBox)

        // B. Slot Widget Tambahan
        widgetContainer = FrameLayout(this)
        homeMainColumn.addView(widgetContainer, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        // C. Area Grid Aplikasi & Folder (Ditaruh proporsional di tengah-bawah)
        pagerView = ZenPagerView(this).apply {
            effect = currentEffect
            onPageChanged = { page, total ->
                val dots = StringBuilder()
                for (i in 0 until total) {
                    dots.append(if (i == page) "━━  " else "•  ")
                }
                pageIndicator.text = dots.toString().trim()
            }
        }
        homeMainColumn.addView(pagerView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        // D. Indikator Halaman Modern
        pageIndicator = TextView(this).apply {
            gravity = Gravity.CENTER
            textSize = 11f
            setTextColor(Color.parseColor("#E6FFFFFF"))
            setPadding(0, dp(4), 0, dp(8))
        }
        homeMainColumn.addView(pageIndicator)

        // E. Bilah Pencarian Pill Modern (Tepat di atas Dock agar mudah dijangkau jempol)
        searchBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(10), dp(12), dp(10))
            setOnClickListener { openAppDrawer(focusSearch = true) }
        }
        searchText = TextView(this).apply {
            text = "🔍  Cari aplikasi..."
            textSize = 13.5f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        manageQuickBtn = TextView(this).apply {
            text = "✦ Kelola"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(10), dp(4), dp(10), dp(4))
            setOnClickListener {
                if (isSneakPeekOpen) exitSneakPeekMode() else enterSneakPeekMode()
            }
        }
        searchBar.addView(searchText)
        searchBar.addView(manageQuickBtn)
        homeMainColumn.addView(searchBar, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(10) })

        // F. Glass Dock Bawah
        dockContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(9), dp(8), dp(9))
        }
        homeMainColumn.addView(dockContainer, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        homeStageContainer.addView(homeMainColumn)
        rootLayout.addView(homeStageContainer)

        // 2. PANEL PRATINJAU LANGSUNG (LIVE SNEAK PEEK) ALA ASUS ZENUI
        buildSneakPeekTray()
        rootLayout.addView(sneakPeekTray)

        // 3. LACI APLIKASI LAYAR PENUH (FULL-SCREEN SLIDING APP DRAWER)
        buildFullScreenAppDrawer()
        rootLayout.addView(appDrawerOverlay)

        // 4. POPUP FOLDER KACA MELAYANG
        buildGlassFolderOverlay()
        rootLayout.addView(folderOverlay)

        // Terapkan padding otomatis agar tidak tertutup status bar / tombol navigasi Samsung
        rootLayout.setOnApplyWindowInsetsListener { _, insets ->
            @Suppress("DEPRECATION")
            topSystemInset = insets.systemWindowInsetTop
            @Suppress("DEPRECATION")
            bottomSystemInset = insets.systemWindowInsetBottom

            homeMainColumn.setPadding(
                dp(16),
                topSystemInset + dp(10),
                dp(16),
                bottomSystemInset + dp(12)
            )
            appDrawerOverlay.setPadding(
                dp(14),
                topSystemInset + dp(12),
                dp(14),
                bottomSystemInset + dp(10)
            )
            sneakPeekTray.setPadding(
                dp(14),
                dp(14),
                dp(14),
                bottomSystemInset + dp(14)
            )
            insets
        }

        setContentView(rootLayout)
    }

    // --- PANEL SNEAK PEEK "KELOLA LAYAR BERANDA" ---
    private fun buildSneakPeekTray() {
        sneakPeekTray = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            translationY = dp(320).toFloat()
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), 0, dp(4), dp(10))
        }
        sneakPeekTitle = TextView(this).apply {
            text = "Kelola Layar Beranda (Pratinjau Langsung)"
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val doneBtn = TextView(this).apply {
            text = "Selesai ✓"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(12), dp(6), dp(12), dp(6))
            setTextColor(Color.WHITE)
            background = createRoundBg(Color.parseColor("#FF2196F3"), dp(16).toFloat(), Color.TRANSPARENT)
            setOnClickListener { exitSneakPeekMode() }
        }
        topBar.addView(sneakPeekTitle)
        topBar.addView(doneBtn)
        sneakPeekTray.addView(topBar)

        val hScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
        }
        val cardsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val items = listOf(
            Triple("🖼", "Wallpaper") { pickWallpaperImage() },
            Triple("🌈", "Tema") { showColorThemePicker() },
            Triple("🎨", "Icon Pack") { showIconPackPicker() },
            Triple("🔤", "Font") { showFontPicker() },
            Triple("🎞", "Efek Gulir") { showScrollEffectPicker() },
            Triple("📐", "Grid") { showGridSizePicker() },
            Triple("📑", "Lapisan") {
                isTwoLayerMode = !isTwoLayerMode
                refreshLauncherData()
                Toast.makeText(this, if (isTwoLayerMode) "Mode 2 Lapisan" else "Mode 1 Lapisan", Toast.LENGTH_SHORT).show()
            },
            Triple("📁", "Smart Group") {
                isSmartGroupEnabled = !isSmartGroupEnabled
                refreshLauncherData()
                Toast.makeText(this, if (isSmartGroupEnabled) "Smart Group Aktif" else "Smart Group Nonaktif", Toast.LENGTH_SHORT).show()
            },
            Triple("🧩", "Widget") { pickAndroidWidget() },
            Triple("🔐", "AppLock/Hide") { showSecurityCenterDialog() }
        )

        for ((emoji, title, action) in items) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(12), dp(12), dp(12))
                background = createRoundBg(Color.parseColor("#26FFFFFF"), dp(16).toFloat(), Color.parseColor("#33FFFFFF"))
                setOnClickListener {
                    attachBounceAnim(this)
                    action()
                }
            }
            val iconTv = TextView(this).apply {
                text = emoji
                textSize = 22f
                gravity = Gravity.CENTER
            }
            val nameTv = TextView(this).apply {
                text = title
                textSize = 11.5f
                maxLines = 1
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setPadding(0, dp(4), 0, 0)
            }
            card.addView(iconTv)
            card.addView(nameTv)
            cardsRow.addView(card, LinearLayout.LayoutParams(dp(84), dp(76)).apply {
                marginEnd = dp(8)
            })
        }

        hScroll.addView(cardsRow)
        sneakPeekTray.addView(hScroll)
    }

    private fun enterSneakPeekMode() {
        isSneakPeekOpen = true
        homeStageContainer.pivotX = homeStageContainer.width * 0.5f
        homeStageContainer.pivotY = dp(40).toFloat()
        homeStageContainer.animate()
            .scaleX(0.76f)
            .scaleY(0.76f)
            .translationY(-dp(18).toFloat())
            .setDuration(260)
            .setInterpolator(DecelerateInterpolator())
            .start()

        sneakPeekTray.visibility = View.VISIBLE
        sneakPeekTray.animate()
            .translationY(0f)
            .setDuration(260)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    private fun exitSneakPeekMode() {
        isSneakPeekOpen = false
        homeStageContainer.animate()
            .scaleX(1f)
            .scaleY(1f)
            .translationY(0f)
            .setDuration(220)
            .setInterpolator(DecelerateInterpolator())
            .start()

        sneakPeekTray.animate()
            .translationY(dp(320).toFloat())
            .setDuration(220)
            .withEndAction { sneakPeekTray.visibility = View.GONE }
            .start()
    }

    // --- LACI APLIKASI LAYAR PENUH ---
    private fun buildFullScreenAppDrawer() {
        appDrawerOverlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            alpha = 0f
            translationY = dp(140).toFloat()
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        // Bilah atas laci aplikasi (Pencarian + Tombol Tutup)
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(6), dp(8), dp(6))
            background = createRoundBg(Color.parseColor("#22FFFFFF"), dp(22).toFloat(), Color.parseColor("#33FFFFFF"))
        }

        drawerSearchInput = EditText(this).apply {
            hint = "Cari aplikasi di perangkat..."
            setHintTextColor(Color.parseColor("#99FFFFFF"))
            setTextColor(Color.WHITE)
            textSize = 14.5f
            background = null
            setSingleLine(true)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val closeDrawerBtn = TextView(this).apply {
            text = "✕"
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = createRoundBg(Color.parseColor("#33FFFFFF"), dp(16).toFloat(), Color.TRANSPARENT)
            setOnClickListener { closeAppDrawer() }
        }

        topRow.addView(drawerSearchInput)
        topRow.addView(closeDrawerBtn, LinearLayout.LayoutParams(dp(32), dp(32)))
        appDrawerOverlay.addView(topRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(10) })

        // Tab Kategori Laci Aplikasi
        val tabRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(10))
        }
        drawerTabAll = createDrawerTab("Semua Aplikasi", 0)
        drawerTabSmart = createDrawerTab("Sering Dipakai", 1)
        drawerTabLocked = createDrawerTab("Terkunci 🔒", 2)

        tabRow.addView(drawerTabAll)
        tabRow.addView(drawerTabSmart)
        tabRow.addView(drawerTabLocked)
        appDrawerOverlay.addView(tabRow)

        // Grid Aplikasi Layar Penuh
        drawerGrid = GridView(this).apply {
            numColumns = gridCols
            verticalSpacing = dp(14)
            horizontalSpacing = dp(4)
            isVerticalScrollBarEnabled = false
        }
        appDrawerOverlay.addView(drawerGrid, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        drawerSearchInput.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                updateDrawerGrid()
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })
    }

    private fun createDrawerTab(title: String, modeIndex: Int): TextView {
        return TextView(this).apply {
            text = title
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(14), dp(7), dp(14), dp(7))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(8) }
            setOnClickListener {
                drawerMode = modeIndex
                updateDrawerTabsUI()
                updateDrawerGrid()
            }
        }
    }

    private fun updateDrawerTabsUI() {
        val accent = Color.parseColor(currentTheme.accentColor)
        val tabs = listOf(drawerTabAll, drawerTabSmart, drawerTabLocked)
        tabs.forEachIndexed { idx, tv ->
            if (idx == drawerMode) {
                tv.setTextColor(Color.WHITE)
                tv.background = createRoundBg(accent, dp(18).toFloat(), Color.TRANSPARENT)
            } else {
                tv.setTextColor(Color.parseColor("#B3FFFFFF"))
                tv.background = createRoundBg(Color.parseColor("#1FFFFFFF"), dp(18).toFloat(), Color.TRANSPARENT)
            }
        }
    }

    private fun updateDrawerGrid() {
        drawerGrid.numColumns = gridCols
        val query = drawerSearchInput.text?.toString()?.trim() ?: ""
        val lockedSet = getLockedSet()

        val baseList = when (drawerMode) {
            1 -> allApps.sortedByDescending { it.launchCount }
            2 -> allApps.filter { lockedSet.contains(it.packageName) }
            else -> allApps
        }

        val filtered = if (query.isEmpty()) {
            baseList
        } else {
            baseList.filter { it.label.contains(query, ignoreCase = true) }
        }

        drawerGrid.adapter = object : BaseAdapter() {
            override fun getCount() = filtered.size
            override fun getItem(p: Int) = filtered[p]
            override fun getItemId(p: Int) = p.toLong()
            override fun getView(p: Int, cv: View?, parent: ViewGroup?): View {
                val app = filtered[p]
                return createAppIconView(app, forceWhiteText = true).apply {
                    setOnClickListener {
                        closeAppDrawer()
                        launchAppWithLockCheck(app)
                    }
                    setOnLongClickListener {
                        showAppOptionsDialog(app)
                        true
                    }
                }
            }
        }
    }

    private fun openAppDrawer(focusSearch: Boolean = false) {
        if (isSneakPeekOpen) exitSneakPeekMode()
        isDrawerOpen = true
        drawerSearchInput.setText("")
        updateDrawerTabsUI()
        updateDrawerGrid()

        appDrawerOverlay.visibility = View.VISIBLE
        appDrawerOverlay.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(240)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                if (focusSearch) drawerSearchInput.requestFocus()
            }
            .start()
    }

    private fun closeAppDrawer() {
        isDrawerOpen = false
        drawerSearchInput.clearFocus()
        appDrawerOverlay.animate()
            .alpha(0f)
            .translationY(dp(120).toFloat())
            .setDuration(200)
            .withEndAction { appDrawerOverlay.visibility = View.GONE }
            .start()
    }

    // --- POPUP FOLDER KACA MELAYANG ---
    private fun buildGlassFolderOverlay() {
        folderOverlay = FrameLayout(this).apply {
            visibility = View.GONE
            setBackgroundColor(Color.parseColor("#80000000"))
            setOnClickListener { closeFolderOverlay() }
        }

        folderCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            isClickable = true
            layoutParams = FrameLayout.LayoutParams(
                dp(310),
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        }

        folderTitleView = TextView(this).apply {
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, dp(14))
        }

        folderGrid = GridView(this).apply {
            numColumns = 3
            verticalSpacing = dp(14)
            horizontalSpacing = dp(8)
        }

        folderCard.addView(folderTitleView)
        folderCard.addView(folderGrid, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(250)
        ))
        folderOverlay.addView(folderCard)
    }

    private fun openFolderOverlay(title: String, apps: List<AppEntry>) {
        isFolderOpen = true
        folderTitleView.text = title
        folderCard.background = createRoundBg(
            Color.parseColor(currentTheme.cardBg),
            dp(26).toFloat(),
            Color.parseColor(currentTheme.borderColor)
        )
        folderGrid.adapter = object : BaseAdapter() {
            override fun getCount() = apps.size
            override fun getItem(p: Int) = apps[p]
            override fun getItemId(p: Int) = p.toLong()
            override fun getView(p: Int, cv: View?, parent: ViewGroup?): View {
                val app = apps[p]
                return createAppIconView(app, forceWhiteText = true).apply {
                    setOnClickListener {
                        closeFolderOverlay()
                        launchAppWithLockCheck(app)
                    }
                    setOnLongClickListener {
                        closeFolderOverlay()
                        showAppOptionsDialog(app)
                        true
                    }
                }
            }
        }

        folderOverlay.visibility = View.VISIBLE
        folderOverlay.alpha = 0f
        folderCard.scaleX = 0.85f
        folderCard.scaleY = 0.85f
        folderOverlay.animate().alpha(1f).setDuration(180).start()
        folderCard.animate().scaleX(1f).scaleY(1f).setDuration(220).setInterpolator(OvershootInterpolator(1.1f)).start()
    }

    private fun closeFolderOverlay() {
        isFolderOpen = false
        folderOverlay.animate()
            .alpha(0f)
            .setDuration(160)
            .withEndAction { folderOverlay.visibility = View.GONE }
            .start()
    }

    // --- TEMA & FONT ---
    private fun applyThemeStyles() {
        val t = currentTheme
        val f = currentFont
        val glassFill = Color.parseColor(t.glassBg)
        val cardFill = Color.parseColor(t.cardBg)
        val stroke = Color.parseColor(t.borderColor)
        val txtColor = Color.parseColor(t.textColor)
        val subColor = Color.parseColor(t.subTextColor)
        val accent = Color.parseColor(t.accentColor)

        val customTypeface = Typeface.create(f.family, f.style)
        dateBatteryText.typeface = customTypeface
        searchText.typeface = customTypeface

        searchBar.background = createRoundBg(glassFill, dp(24).toFloat(), stroke)
        searchText.setTextColor(subColor)

        manageQuickBtn.setTextColor(Color.WHITE)
        manageQuickBtn.background = createRoundBg(accent, dp(14).toFloat(), Color.TRANSPARENT)

        dockContainer.background = createRoundBg(glassFill, dp(26).toFloat(), stroke)

        sneakPeekTray.background = GradientDrawable().apply {
            setColor(Color.parseColor("#F0121620"))
            cornerRadii = floatArrayOf(dp(26).toFloat(), dp(26).toFloat(), dp(26).toFloat(), dp(26).toFloat(), 0f, 0f, 0f, 0f)
            setStroke(dp(1), Color.parseColor("#33FFFFFF"))
        }
        sneakPeekTitle.setTextColor(Color.WHITE)

        appDrawerOverlay.setBackgroundColor(Color.parseColor("#EB0F131C"))
    }

    private fun updateClockAndBattery() {
        val now = Date()
        clockText.text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(now)
        val dateStr = SimpleDateFormat("EEEE, d MMM", Locale("id", "ID")).format(now)

        val batIntent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100 / scale) else 100

        dateBatteryText.text = "$dateStr   •   🔋 $pct%"
    }

    private fun refreshLauncherData() {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val hidden = getHiddenSet()
        allApps = pm.queryIntentActivities(intent, 0)
            .filter { it.activityInfo.packageName != packageName }
            .filter { !hidden.contains(it.activityInfo.packageName) }
            .map { info ->
                val pkg = info.activityInfo.packageName
                val comp = ComponentName(pkg, info.activityInfo.name)
                val defaultIcon = info.loadIcon(pm)
                val themedIcon = iconPackEngine.getThemedIcon(comp, defaultIcon)
                AppEntry(
                    label = info.loadLabel(pm).toString(),
                    packageName = pkg,
                    componentName = comp,
                    icon = themedIcon,
                    category = detectSmartCategory(info.activityInfo.applicationInfo, pkg),
                    launchCount = prefs.getInt("count_$pkg", 0)
                )
            }
            .sortedBy { it.label.lowercase() }

        renderHomePages()
        renderDock()
        if (isDrawerOpen) updateDrawerGrid()
    }

    private fun detectSmartCategory(appInfo: ApplicationInfo, pkg: String): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            when (appInfo.category) {
                ApplicationInfo.CATEGORY_GAME -> return "Game"
                ApplicationInfo.CATEGORY_SOCIAL -> return "Sosial & Chat"
                ApplicationInfo.CATEGORY_VIDEO, ApplicationInfo.CATEGORY_AUDIO -> return "Multimedia"
                ApplicationInfo.CATEGORY_PRODUCTIVITY -> return "Internet & Alat"
            }
        }
        val p = pkg.lowercase()
        return when {
            p.contains("whatsapp") || p.contains("telegram") || p.contains("instagram") ||
            p.contains("facebook") || p.contains("tiktok") || p.contains("twitter") -> "Sosial & Chat"
            p.contains("freefire") || p.contains("game") || p.contains("pubg") ||
            p.contains("mobilelegends") || p.contains("roblox") -> "Game"
            p.contains("youtube") || p.contains("music") || p.contains("gallery") ||
            p.contains("camera") || p.contains("video") -> "Multimedia"
            p.contains("chrome") || p.contains("brave") || p.contains("browser") ||
            p.contains("calc") || p.contains("files") || p.contains("settings") -> "Internet & Alat"
            else -> "Lainnya"
        }
    }

    private fun renderHomePages() {
        val items = mutableListOf<Any>()
        val perPage = gridCols * gridRows

        if (isSmartGroupEnabled) {
            val grouped = allApps.groupBy { it.category }
            val order = listOf("Sosial & Chat", "Game", "Multimedia", "Internet & Alat", "Lainnya")
            for (cat in order) {
                val list = grouped[cat] ?: continue
                if (list.size >= 2) {
                    items.add(Pair(cat, list))
                } else {
                    items.addAll(list)
                }
            }
        } else {
            if (isTwoLayerMode) {
                items.addAll(allApps.sortedByDescending { it.launchCount }.take(perPage))
            } else {
                items.addAll(allApps)
            }
        }

        if (!isTwoLayerMode && isSmartGroupEnabled && items.isEmpty()) {
            items.addAll(allApps)
        }

        val pageCount = maxOf(1, ceil(items.size / perPage.toDouble()).toInt())
        val pages = mutableListOf<View>()

        for (p in 0 until pageCount) {
            val slice = items.drop(p * perPage).take(perPage)
            pages.add(buildGridPage(slice))
        }

        pagerView.effect = currentEffect
        pagerView.setPages(pages)
    }

    private fun buildGridPage(slice: List<Any>): View {
        val pageGrid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.BOTTOM // Susun dari bawah agar jari mudah menjangkau
            setPadding(dp(2), dp(4), dp(2), dp(2))
        }

        for (row in 0 until gridRows) {
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                weightSum = gridCols.toFloat()
            }
            for (col in 0 until gridCols) {
                val idx = row * gridCols + col
                val cell = if (idx < slice.size) {
                    val item = slice[idx]
                    if (item is AppEntry) {
                        createAppIconView(item)
                    } else {
                        @Suppress("UNCHECKED_CAST")
                        val folder = item as Pair<String, List<AppEntry>>
                        createFolderIconView(folder.first, folder.second)
                    }
                } else {
                    View(this)
                }
                rowLayout.addView(cell, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
            pageGrid.addView(rowLayout, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            ))
        }
        return pageGrid
    }

    private fun createAppIconView(app: AppEntry, forceWhiteText: Boolean = false): View {
        val isCompact = gridCols >= 5 || gridRows >= 5
        val iconSize = if (isCompact) dp(44) else dp(52)
        val fontSize = if (isCompact) 10.5f else 11.5f
        val tf = Typeface.create(currentFont.family, currentFont.style)

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(2), dp(4), dp(2), dp(4))
            attachTouchScaleFeedback(this)
            setOnClickListener { launchAppWithLockCheck(app) }
            setOnLongClickListener {
                showAppOptionsDialog(app)
                true
            }
        }

        val iconView = ImageView(this).apply {
            setImageDrawable(app.icon)
        }
        box.addView(iconView, LinearLayout.LayoutParams(iconSize, iconSize))

        val lockBadge = if (isAppLocked(app.packageName)) "🔒 " else ""
        val label = TextView(this).apply {
            text = lockBadge + app.label
            textSize = fontSize
            typeface = tf
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
