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
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognizerIntent
import android.text.Editable
import android.text.InputType
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.view.*
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.*
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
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
    ZEN_CLEAN("ZenUI Clean", "sans-serif", Typeface.NORMAL),
    MEDIUM_PRO("Medium Modern", "sans-serif-medium", Typeface.NORMAL),
    LIGHT_SLIM("Light Tipis", "sans-serif-light", Typeface.NORMAL),
    CONDENSED("Condensed Tegas", "sans-serif-condensed", Typeface.BOLD)
}

enum class LauncherTheme(
    val title: String,
    val searchPillBg: String,
    val searchTextColor: String,
    val drawerBg: String,
    val sheetBg: String,
    val accentColor: String
) {
    ZEN_WHITE("Zenfone Default (Pill Putih)", "#EBFFFFFF", "#FF3C4043", "#F012151C", "#F5161A24", "#FF1A73E8"),
    ZEN_GLASS_DARK("Zen Dark (Pill Gelap Kaca)", "#8C151922", "#E6FFFFFF", "#F20E1117", "#F5131720", "#FF4FC3F7"),
    ROG_RED("ROG Cyber (Gelap Merah)", "#8C1C1014", "#FFFFFFFF", "#F2140B0E", "#F51A0E12", "#FFFF1744"),
    ZEN_BLUE("Zen Blue (Biru Laut)", "#990D2847", "#FFFFFFFF", "#F20A1E36", "#F50D2542", "#FF00B0FF")
}

class MainActivity : Activity() {

    private val prefs by lazy { getSharedPreferences("zen_launcher_prefs", Context.MODE_PRIVATE) }

    // Layer Utama
    private lateinit var rootLayout: FrameLayout
    private lateinit var homeStageContainer: FrameLayout
    private lateinit var homeMainColumn: LinearLayout
    private lateinit var topSearchPill: LinearLayout
    private lateinit var gLogoText: TextView
    private lateinit var searchHintText: TextView
    private lateinit var micBtn: TextView
    private lateinit var sneakPeekBtn: TextView
    private lateinit var widgetContainer: FrameLayout
    private lateinit var pagerView: ZenPagerView
    private lateinit var pageIndicator: TextView
    private lateinit var dockContainer: LinearLayout

    // Overlay Modern (Sneak Peek Panel, App Drawer Layar Penuh, Folder Kaca)
    private lateinit var sneakPeekTray: LinearLayout
    private lateinit var sneakPeekTitle: TextView
    private lateinit var appDrawerOverlay: LinearLayout
    private lateinit var drawerSearchInput: EditText
    private lateinit var drawerTabAll: TextView
    private lateinit var drawerTabSmart: TextView
    private lateinit var drawerTabLocked: TextView
    private lateinit var drawerRecommendTitle: TextView
    private lateinit var drawerGrid: GridView
    private lateinit var folderOverlay: FrameLayout
    private lateinit var folderCard: LinearLayout
    private lateinit var folderTitleView: TextView
    private lateinit var folderGrid: GridView

    private lateinit var appWidgetManager: AppWidgetManager
    private lateinit var appWidgetHost: AppWidgetHost
    private lateinit var iconPackEngine: IconPackEngine
    private lateinit var gestureDetector: GestureDetector

    private var allApps: List<AppEntry> = emptyList()
    private var drawerMode = 0 // 0 = Semua, 1 = Smart Group, 2 = Terkunci
    private var isSneakPeekOpen = false
    private var isDrawerOpen = false
    private var isFolderOpen = false
    private var isIconLongHandled = false

    companion object {
        private const val REQ_PICK_WIDGET = 101
        private const val REQ_CONFIGURE_WIDGET = 102
        private const val REQ_PICK_WALLPAPER = 103
        private const val REQ_VOICE_SEARCH = 104
    }

    // Pengaturan tersimpan (Default mirip foto Zenfone modern: 4 kolom x 2 baris di bawah + 4 dock bulat)
    private var isTwoLayerMode: Boolean
        get() = prefs.getBoolean("two_layer_mode", true)
        set(v) = prefs.edit().putBoolean("two_layer_mode", v).apply()

    private var isSmartGroupHome: Boolean
        get() = prefs.getBoolean("smart_group_home", false)
        set(v) = prefs.edit().putBoolean("smart_group_home", v).apply()

    private var isRoundMaskEnabled: Boolean
        get() = prefs.getBoolean("round_mask", true)
        set(v) = prefs.edit().putBoolean("round_mask", v).apply()

    private var currentEffect: ScrollEffect
        get() = ScrollEffect.values().getOrElse(prefs.getInt("scroll_effect", 0)) { ScrollEffect.CLASSIC }
        set(v) = prefs.edit().putInt("scroll_effect", v.ordinal).apply()

    private var currentTheme: LauncherTheme
        get() = LauncherTheme.values().getOrElse(prefs.getInt("color_theme", 0)) { LauncherTheme.ZEN_WHITE }
        set(v) = prefs.edit().putInt("color_theme", v.ordinal).apply()

    private var currentFont: LauncherFont
        get() = LauncherFont.values().getOrElse(prefs.getInt("font_style", 0)) { LauncherFont.ZEN_CLEAN }
        set(v) = prefs.edit().putInt("font_style", v.ordinal).apply()

    private var gridCols: Int
        get() = prefs.getInt("grid_cols", 4)
        set(v) = prefs.edit().putInt("grid_cols", v).apply()

    private var gridRows: Int
        get() = prefs.getInt("grid_rows", 2)
        set(v) = prefs.edit().putInt("grid_rows", v).apply()

    private var selectedIconPack: String
        get() = prefs.getString("icon_pack_pkg", "") ?: ""
        set(v) = prefs.edit().putString("icon_pack_pkg", v).apply()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableFullEdgeToEdge()

        appWidgetManager = AppWidgetManager.getInstance(this)
        appWidgetHost = AppWidgetHost(this, 2048)
        iconPackEngine = IconPackEngine(this)
        iconPackEngine.loadIconPack(selectedIconPack)

        setupGestures()
        buildZenModernUI()
        applyThemeStyles()
        refreshLauncherData()
    }

    private fun enableFullEdgeToEdge() {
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
    }

    override fun onStop() {
        super.onStop()
        appWidgetHost.stopListening()
    }

    override fun onResume() {
        super.onResume()
        refreshLauncherData()
    }

    private fun setupGestures() {
        gestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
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
                if (!isIconLongHandled && !isDrawerOpen && !isFolderOpen && !isSneakPeekOpen) {
                    enterSneakPeekMode()
                }
            }
        })
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.action == MotionEvent.ACTION_DOWN) {
            isIconLongHandled = false
        }
        gestureDetector.onTouchEvent(ev)
        return super.dispatchTouchEvent(ev)
    }

    private fun buildZenModernUI() {
        rootLayout = FrameLayout(this)

        // 1. PANGGUNG UTAMA BERANDA
        homeStageContainer = FrameLayout(this)

        homeMainColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(36), dp(18), dp(16))
        }

        // A. Bilah Pencarian Pill Khas Zenfone di Bagian Atas
        topSearchPill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(10), dp(14), dp(10))
            elevation = dp(3).toFloat()
            setOnClickListener { openAppDrawer(focusSearch = true) }
        }

        gLogoText = TextView(this).apply {
            text = buildColoredGoogleG()
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, dp(12), 0)
        }

        searchHintText = TextView(this).apply {
            text = ""
            hint = "Cari aplikasi..."
            textSize = 14f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        micBtn = TextView(this).apply {
            text = "🎙"
            textSize = 16f
            setPadding(dp(8), dp(2), dp(10), dp(2))
            setOnClickListener { startVoiceSearch() }
        }

        sneakPeekBtn = TextView(this).apply {
            text = "⋮"
            textSize = 19f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(6), dp(2), dp(4), dp(2))
            setOnClickListener {
                if (isSneakPeekOpen) exitSneakPeekMode() else enterSneakPeekMode()
            }
        }

        topSearchPill.addView(gLogoText)
        topSearchPill.addView(searchHintText)
        topSearchPill.addView(micBtn)
        topSearchPill.addView(sneakPeekBtn)

        homeMainColumn.addView(topSearchPill, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(46)
        ).apply { topMargin = dp(6) })

        // B. Ruang Tengah-Atas Terbuka untuk Wallpaper + Slot Widget Opsional
        widgetContainer = FrameLayout(this).apply {
            setPadding(0, dp(12), 0, 0)
        }
        homeMainColumn.addView(widgetContainer, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        // C. Area Grid Aplikasi Bagian Bawah (Proporsional seperti Zenfone)
        pagerView = ZenPagerView(this).apply {
            effect = currentEffect
            onPageChanged = { page, total ->
                if (total <= 1) {
                    pageIndicator.visibility = View.INVISIBLE
                } else {
                    pageIndicator.visibility = View.VISIBLE
                    val dots = StringBuilder()
                    for (i in 0 until total) {
                        dots.append(if (i == page) "●  " else "◦  ")
                    }
                    pageIndicator.text = dots.toString().trim()
                }
            }
        }
        homeMainColumn.addView(pagerView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        // D. Indikator Titik Halaman Tipis
        pageIndicator = TextView(this).apply {
            gravity = Gravity.CENTER
            textSize = 10f
            setTextColor(Color.parseColor("#E6FFFFFF"))
            setPadding(0, dp(4), 0, dp(6))
        }
        homeMainColumn.addView(pageIndicator)

        // E. Dock Bawah Transparan Tanpa Kotak & Tanpa Label Teks (Persis Foto)
        dockContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(4), dp(4), dp(6))
        }
        homeMainColumn.addView(dockContainer, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        homeStageContainer.addView(homeMainColumn)
        rootLayout.addView(homeStageContainer)

        // 2. PANEL PRATINJAU LANGSUNG (LIVE SNEAK PEEK)
        buildSneakPeekTray()
        rootLayout.addView(sneakPeekTray)

        // 3. LACI APLIKASI LAYAR PENUH (SWIPE UP)
        buildFullScreenAppDrawer()
        rootLayout.addView(appDrawerOverlay)

        // 4. POPUP FOLDER KACA MELAYANG
        buildGlassFolderOverlay()
        rootLayout.addView(folderOverlay)

        // Padding otomatis mengikuti tinggi status bar & gesture bar Samsung A20
        rootLayout.setOnApplyWindowInsetsListener { _, insets ->
            @Suppress("DEPRECATION")
            val topInset = insets.systemWindowInsetTop
            @Suppress("DEPRECATION")
            val bottomInset = insets.systemWindowInsetBottom

            homeMainColumn.setPadding(
                dp(18),
                topInset + dp(8),
                dp(18),
                bottomInset + dp(10)
            )
            appDrawerOverlay.setPadding(
                dp(16),
                topInset + dp(10),
                dp(16),
                bottomInset + dp(10)
            )
            sneakPeekTray.setPadding(
                dp(14),
                dp(14),
                dp(14),
                bottomInset + dp(14)
            )
            insets
        }

        setContentView(rootLayout)
    }

    private fun buildColoredGoogleG(): SpannableString {
        val s = SpannableString("G")
        s.setSpan(ForegroundColorSpan(Color.parseColor("#4285F4")), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return s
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
            setPadding(dp(6), 0, dp(6), dp(10))
        }
        sneakPeekTitle = TextView(this).apply {
            text = "Sesuaikan Peluncur (Pratinjau Langsung)"
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val doneBtn = TextView(this).apply {
            text = "Selesai"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(14), dp(6), dp(14), dp(6))
            setTextColor(Color.WHITE)
            background = createRoundBg(Color.parseColor("#FF1A73E8"), dp(16).toFloat(), Color.TRANSPARENT)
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
            Triple("🎨", "Icon Pack") { showIconPackPicker() },
            Triple("⭕", "Bentuk Ikon") {
                isRoundMaskEnabled = !isRoundMaskEnabled
                refreshLauncherData()
                Toast.makeText(this, if (isRoundMaskEnabled) "Ikon Bulat ZenUI" else "Ikon Asli", Toast.LENGTH_SHORT).show()
            },
            Triple("🌈", "Tema") { showColorThemePicker() },
            Triple("🔤", "Font") { showFontPicker() },
            Triple("🎞", "Efek Gulir") { showScrollEffectPicker() },
            Triple("📐", "Grid") { showGridSizePicker() },
            Triple("📁", "Smart Group") {
                isSmartGroupHome = !isSmartGroupHome
                refreshLauncherData()
                Toast.makeText(this, if (isSmartGroupHome) "Folder Smart Group di Beranda" else "Grid Bersih Zenfone", Toast.LENGTH_SHORT).show()
            },
            Triple("📑", "1/2 Lapisan") {
                isTwoLayerMode = !isTwoLayerMode
                refreshLauncherData()
                Toast.makeText(this, if (isTwoLayerMode) "Mode 2 Lapisan (Geser Atas)" else "Mode 1 Lapisan (Semua di Beranda)", Toast.LENGTH_SHORT).show()
            },
            Triple("🧩", "Widget") { pickAndroidWidget() },
            Triple("🔐", "AppLock/Hide") { showSecurityCenterDialog() }
        )

        for ((emoji, title, action) in items) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(10), dp(10), dp(10))
                background = createRoundBg(Color.parseColor("#24FFFFFF"), dp(16).toFloat(), Color.parseColor("#33FFFFFF"))
                setOnClickListener {
                    attachBounceAnim(this)
                    action()
                }
            }
            val iconTv = TextView(this).apply {
                text = emoji
                textSize = 21f
                gravity = Gravity.CENTER
            }
            val nameTv = TextView(this).apply {
                text = title
                textSize = 11f
                maxLines = 1
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setPadding(0, dp(4), 0, 0)
            }
            card.addView(iconTv)
            card.addView(nameTv)
            cardsRow.addView(card, LinearLayout.LayoutParams(dp(82), dp(74)).apply {
                marginEnd = dp(8)
            })
        }

        hScroll.addView(cardsRow)
        sneakPeekTray.addView(hScroll)
    }

    private fun enterSneakPeekMode() {
        isSneakPeekOpen = true
        homeStageContainer.pivotX = homeStageContainer.width * 0.5f
        homeStageContainer.pivotY = dp(30).toFloat()
        homeStageContainer.animate()
            .scaleX(0.78f)
            .scaleY(0.78f)
            .translationY(-dp(16).toFloat())
            .setDuration(250)
            .setInterpolator(DecelerateInterpolator())
            .start()

        sneakPeekTray.visibility = View.VISIBLE
        sneakPeekTray.animate()
            .translationY(0f)
            .setDuration(250)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    private fun exitSneakPeekMode() {
        isSneakPeekOpen = false
        homeStageContainer.animate()
            .scaleX(1f)
            .scaleY(1f)
            .translationY(0f)
            .setDuration(210)
            .setInterpolator(DecelerateInterpolator())
            .start()

        sneakPeekTray.animate()
            .translationY(dp(320).toFloat())
            .setDuration(210)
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

        // Bilah Pencarian Cerdas di Laci Aplikasi
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(6), dp(8), dp(6))
            background = createRoundBg(Color.parseColor("#24FFFFFF"), dp(24).toFloat(), Color.parseColor("#33FFFFFF"))
        }

        drawerSearchInput = EditText(this).apply {
            hint = "Cari aplikasi & penemuan kontekstual..."
            setHintTextColor(Color.parseColor("#99FFFFFF"))
            setTextColor(Color.WHITE)
            textSize = 14f
            background = null
            setSingleLine(true)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val closeDrawerBtn = TextView(this).apply {
            text = "✕"
            textSize = 15f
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

        // Tab Kategori: Semua | Smart Group | Terkunci
        val tabRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(8))
        }
        drawerTabAll = createDrawerTab("Semua", 0)
        drawerTabSmart = createDrawerTab("Smart Group", 1)
        drawerTabLocked = createDrawerTab("Terkunci 🔒", 2)

        tabRow.addView(drawerTabAll)
        tabRow.addView(drawerTabSmart)
        tabRow.addView(drawerTabLocked)
        appDrawerOverlay.addView(tabRow)

        drawerRecommendTitle = TextView(this).apply {
            text = "✨ Sering Digunakan"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#90CAF9"))
            setPadding(dp(4), dp(2), 0, dp(8))
        }
        appDrawerOverlay.addView(drawerRecommendTitle)

        drawerGrid = GridView(this).apply {
            numColumns = 4
            verticalSpacing = dp(14)
            horizontalSpacing = dp(4)
            isVerticalScrollBarEnabled = false
        }
        appDrawerOverlay.addView(drawerGrid, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        drawerSearchInput.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { updateDrawerGrid() }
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

        if (drawerMode == 1 && query.isEmpty()) {
            // Tampilan Folder Smart Group Otomatis
            drawerRecommendTitle.visibility = View.VISIBLE
            drawerRecommendTitle.text = "📁 Pengelompokan Aplikasi Otomatis (Smart Group)"
            val grouped = allApps.groupBy { it.category }
            val order = listOf("Sosial & Chat", "Game", "Multimedia", "Internet & Alat", "Lainnya")
            val folders = order.mapNotNull { cat -> grouped[cat]?.let { Pair(cat, it) } }

            drawerGrid.adapter = object : BaseAdapter() {
                override fun getCount() = folders.size
                override fun getItem(p: Int) = folders[p]
                override fun getItemId(p: Int) = p.toLong()
                override fun getView(p: Int, cv: View?, parent: ViewGroup?): View {
                    val (title, list) = folders[p]
                    return createFolderIconView(title, list)
                }
            }
            return
        }

        val baseList = when (drawerMode) {
            2 -> allApps.filter { lockedSet.contains(it.packageName) }
            else -> allApps
        }

        val filtered = if (query.isEmpty()) {
            drawerRecommendTitle.visibility = View.VISIBLE
            drawerRecommendTitle.text = if (drawerMode == 2) "🔐 Aplikasi Terkunci" else "Semua Aplikasi (${baseList.size})"
            baseList
        } else {
            drawerRecommendTitle.visibility = View.VISIBLE
            drawerRecommendTitle.text = "Hasil Pencarian \"$query\""
            baseList.filter { it.label.contains(query, ignoreCase = true) }
                .sortedByDescending { it.launchCount }
        }

        drawerGrid.adapter = object : BaseAdapter() {
            override fun getCount() = filtered.size
            override fun getItem(p: Int) = filtered[p]
            override fun getItemId(p: Int) = p.toLong()
            override fun getView(p: Int, cv: View?, parent: ViewGroup?): View {
                val app = filtered[p]
                return createAppIconView(app).apply {
                    setOnClickListener {
                        closeAppDrawer()
                        launchAppWithLockCheck(app)
                    }
                    setOnLongClickListener {
                        isIconLongHandled = true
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
            .setDuration(230)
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
            .setDuration(190)
            .withEndAction { appDrawerOverlay.visibility = View.GONE }
            .start()
    }

    // --- POPUP FOLDER KACA MELAYANG ---
    private fun buildGlassFolderOverlay() {
        folderOverlay = FrameLayout(this).apply {
            visibility = View.GONE
            setBackgroundColor(Color.parseColor("#88000000"))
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
            Color.parseColor(currentTheme.sheetBg),
            dp(26).toFloat(),
            Color.parseColor("#33FFFFFF")
        )
        folderGrid.adapter = object : BaseAdapter() {
            override fun getCount() = apps.size
            override fun getItem(p: Int) = apps[p]
            override fun getItemId(p: Int) = p.toLong()
            override fun getView(p: Int, cv: View?, parent: ViewGroup?): View {
                val app = apps[p]
                return createAppIconView(app).apply {
                    setOnClickListener {
                        closeFolderOverlay()
                        launchAppWithLockCheck(app)
                    }
                    setOnLongClickListener {
                        isIconLongHandled = true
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
        folderOverlay.animate().alpha(1f).setDuration(170).start()
        folderCard.animate().scaleX(1f).scaleY(1f).setDuration(210).setInterpolator(OvershootInterpolator(1.1f)).start()
    }

    private fun closeFolderOverlay() {
        isFolderOpen = false
        folderOverlay.animate()
            .alpha(0f)
            .setDuration(150)
            .withEndAction { folderOverlay.visibility = View.GONE }
            .start()
    }

    // --- TEMA & FONT ---
    private fun applyThemeStyles() {
        val t = currentTheme
        val pillColor = Color.parseColor(t.searchPillBg)
        val txtColor = Color.parseColor(t.searchTextColor)

        topSearchPill.background = createRoundBg(pillColor, dp(24).toFloat(), Color.parseColor("#22000000"))
        searchHintText.setHintTextColor(txtColor)
        searchHintText.setTextColor(txtColor)
        micBtn.setTextColor(txtColor)
        sneakPeekBtn.setTextColor(txtColor)

        sneakPeekTray.background = GradientDrawable().apply {
            setColor(Color.parseColor(t.sheetBg))
            cornerRadii = floatArrayOf(dp(26).toFloat(), dp(26).toFloat(), dp(26).toFloat(), dp(26).toFloat(), 0f, 0f, 0f, 0f)
            setStroke(dp(1), Color.parseColor("#33FFFFFF"))
        }

        appDrawerOverlay.setBackgroundColor(Color.parseColor(t.drawerBg))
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
                val rawIcon = info.loadIcon(pm)
                val packedIcon = iconPackEngine.getThemedIcon(comp, rawIcon)
                val finalIcon = if (isRoundMaskEnabled) toZenCircularIcon(packedIcon) else packedIcon
                AppEntry(
                    label = info.loadLabel(pm).toString(),
                    packageName = pkg,
                    componentName = comp,
                    icon = finalIcon,
                    category = detectSmartCategory(info.activityInfo.applicationInfo, pkg),
                    launchCount = prefs.getInt("count_$pkg", 0)
                )
            }
            .sortedBy { it.label.lowercase() }

        renderHomePages()
        renderDock()
        if (isDrawerOpen) updateDrawerGrid()
    }

    // Potong ikon menjadi bulat penuh khas ASUS ZenUI
    private fun toZenCircularIcon(source: Drawable): Drawable {
        return try {
            val size = 144
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val path = Path().apply {
                addCircle(size / 2f, size / 2f, size / 2f, Path.Direction.CW)
            }
            canvas.clipPath(path)

            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
            canvas.drawCircle(size / 2f, size / 2f, size / 2f, bgPaint)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && source is AdaptiveIconDrawable) {
                val pad = size / 6
                source.background?.let { bg ->
                    bg.setBounds(-pad, -pad, size + pad, size + pad)
                    bg.draw(canvas)
                }
                source.foreground?.let { fg ->
                    fg.setBounds(-pad, -pad, size + pad, size + pad)
                    fg.draw(canvas)
                }
            } else {
                val inset = (size * 0.10f).toInt()
                source.setBounds(inset, inset, size - inset, size - inset)
                source.draw(canvas)
            }
            BitmapDrawable(resources, bmp)
        } catch (_: Exception) {
            source
        }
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
            p.contains("facebook") || p.contains("tiktok") || p.contains("discord") -> "Sosial & Chat"
            p.contains("freefire") || p.contains("game") || p.contains("pubg") ||
            p.contains("mobilelegends") || p.contains("roblox") -> "Game"
            p.contains("youtube") || p.contains("music") || p.contains("gallery") ||
            p.contains("camera") || p.contains("video") || p.contains("poweramp") -> "Multimedia"
            p.contains("chrome") || p.contains("brave") || p.contains("browser") ||
            p.contains("calc") || p.contains("files") || p.contains("settings") -> "Internet & Alat"
            else -> "Lainnya"
        }
    }

    private fun renderHomePages() {
        val items = mutableListOf<Any>()
        val perPage = gridCols * gridRows

        if (isSmartGroupHome) {
            val grouped = allApps.groupBy { it.category }
            val order = listOf("Sosial & Chat", "Game", "Multimedia", "Internet & Alat", "Lainnya")
            for (cat in order) {
                val list = grouped[cat] ?: continue
                if (list.size >= 2) items.add(Pair(cat, list)) else items.addAll(list)
            }
        } else {
            // Sisihkan 4 aplikasi untuk dock bawah agar tidak duplikat di layar utama
            val dockPkgs = allApps.sortedByDescending { it.launchCount }.take(4).map { it.packageName }.toSet()
            val homeCandidates = allApps.filter { !dockPkgs.contains(it.packageName) }

            if (isTwoLayerMode) {
                items.addAll(homeCandidates)
            } else {
                items.addAll(homeCandidates)
            }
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
            gravity = Gravity.BOTTOM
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
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) })
        }
        return pageGrid
    }

    private fun createAppIconView(app: AppEntry): View {
        val isCompact = gridCols >= 5
        val iconSize = if (isCompact) dp(46) else dp(54)
        val fontSize = if (isCompact) 10.5f else 11.5f
        val tf = Typeface.create(currentFont.family, currentFont.style)

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(2), dp(2), dp(2), dp(2))
            attachTouchScaleFeedback(this)
            setOnClickListener { launchAppWithLockCheck(app) }
            setOnLongClickListener {
                isIconLongHandled = true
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
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setShadowLayer(6f, 0f, 1.5f, Color.parseColor("#DD000000"))
            setPadding(0, dp(4), 0, 0)
        }
        box.addView(label)
        return box
    }

    private fun createFolderIconView(title: String, apps: List<AppEntry>): View {
        val isCompact = gridCols >= 5
        val folderSize = if (isCompact) dp(46) else dp(54)
        val miniSize = if (isCompact) dp(15) else dp(18)
        val fontSize = if (isCompact) 10.5f else 11.5f
        val tf = Typeface.create(currentFont.family, currentFont.style)

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(2), dp(2), dp(2), dp(2))
            attachTouchScaleFeedback(this)
            setOnClickListener { openFolderOverlay(title, apps) }
        }

        // Folder lingkaran kaca bundar selaras dengan ikon bulat ZenUI
        val folderCircle = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(6), dp(6), dp(6))
            background = createRoundBg(
                Color.parseColor("#661E2430"),
                (folderSize / 2f),
                Color.parseColor("#88FFFFFF")
            )
        }

        for (r in 0 until 2) {
            val miniRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            for (c in 0 until 2) {
                val idx = r * 2 + c
                val miniIcon = ImageView(this).apply {
                    if (idx < apps.size) setImageDrawable(apps[idx].icon)
                }
                miniRow.addView(miniIcon, LinearLayout.LayoutParams(miniSize, miniSize).apply {
                    setMargins(dp(1), dp(1), dp(1), dp(1))
                })
            }
            folderCircle.addView(miniRow)
        }
        box.addView(folderCircle, LinearLayout.LayoutParams(folderSize, folderSize))

        val label = TextView(this).apply {
            text = title
            textSize = fontSize
            typeface = tf
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setShadowLayer(6f, 0f, 1.5f, Color.parseColor("#DD000000"))
            setPadding(0, dp(4), 0, 0)
        }
        box.addView(label)
        return box
    }

    // Dock Bawah Transparan Tanpa Label Teks & Tanpa Kotak Pembungkus (Persis Zenfone)
    private fun renderDock() {
        dockContainer.removeAllViews()
        val dockApps = allApps.sortedByDescending { it.launchCount }.take(4)
        for (app in dockApps) {
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                attachTouchScaleFeedback(this)
                setOnClickListener { launchAppWithLockCheck(app) }
                setOnLongClickListener {
                    isIconLongHandled = true
                    showAppOptionsDialog(app)
                    true
                }
            }
            val iv = ImageView(this).apply { setImageDrawable(app.icon) }
            cell.addView(iv, LinearLayout.LayoutParams(dp(54), dp(54)))
            dockContainer.addView(cell, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
    }

    // --- DIALOG PENGATURAN ---
    private fun dialogThemeRes(): Int = android.R.style.Theme_DeviceDefault_Dialog_Alert

    private fun startVoiceSearch() {
        try {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Sebutkan nama aplikasi...")
            }
            startActivityForResult(intent, REQ_VOICE_SEARCH)
        } catch (_: Exception) {
            openAppDrawer(focusSearch = true)
        }
    }

    private fun showIconPackPicker() {
        val packs = iconPackEngine.findInstalledIconPacks()
        val labels = mutableListOf("Bawaan Sistem (Default)")
        val packages = mutableListOf("")
        for ((pkg, title) in packs) {
            labels.add(title)
            packages.add(pkg)
        }
        val currentIdx = packages.indexOf(selectedIconPack).coerceAtLeast(0)
        AlertDialog.Builder(this, dialogThemeRes())
            .setTitle(if (packs.isEmpty()) "Paket Ikon (Belum ada Icon Pack terinstal)" else "Pilih Paket Ikon")
            .setSingleChoiceItems(labels.toTypedArray(), currentIdx) { dialog, idx ->
                selectedIconPack = packages[idx]
                iconPackEngine.loadIconPack(selectedIconPack)
                refreshLauncherData()
                dialog.dismiss()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun showColorThemePicker() {
        val themes = LauncherTheme.values()
        val names = themes.map { it.title }.toTypedArray()
        AlertDialog.Builder(this, dialogThemeRes())
            .setTitle("Pilih Tema")
            .setSingleChoiceItems(names, currentTheme.ordinal) { dialog, idx ->
                currentTheme = themes[idx]
                applyThemeStyles()
                refreshLauncherData()
                dialog.dismiss()
            }
            .show()
    }

    private fun showFontPicker() {
        val fonts = LauncherFont.values()
        val names = fonts.map { it.title }.toTypedArray()
        AlertDialog.Builder(this, dialogThemeRes())
            .setTitle("Pilih Gaya Font")
            .setSingleChoiceItems(names, currentFont.ordinal) { dialog, idx ->
                currentFont = fonts[idx]
                refreshLauncherData()
                dialog.dismiss()
            }
            .show()
    }

    private fun showGridSizePicker() {
        val labels = arrayOf(
            "4 × 2 (Gaya Zenfone Minimalis)",
            "4 × 3 (12 ikon per halaman)",
            "4 × 4 (16 ikon per halaman)",
            "5 × 4 (20 ikon per halaman)"
        )
        val currentIdx = when {
            gridCols == 4 && gridRows == 2 -> 0
            gridCols == 4 && gridRows == 3 -> 1
            gridCols == 4 && gridRows == 4 -> 2
            else -> 3
        }
        AlertDialog.Builder(this, dialogThemeRes())
            .setTitle("Pilih Ukuran Grid Beranda")
            .setSingleChoiceItems(labels, currentIdx) { dialog, idx ->
                when (idx) {
                    0 -> { gridCols = 4; gridRows = 2 }
                    1 -> { gridCols = 4; gridRows = 3 }
                    2 -> { gridCols = 4; gridRows = 4 }
                    3 -> { gridCols = 5; gridRows = 4 }
                }
                refreshLauncherData()
                pagerView.playPreviewBounce()
                dialog.dismiss()
            }
            .show()
    }

    private fun showScrollEffectPicker() {
        val effects = ScrollEffect.values()
        val names = effects.map { it.title }.toTypedArray()
        AlertDialog.Builder(this, dialogThemeRes())
            .setTitle("Pilih Efek Gulir Halaman")
            .setSingleChoiceItems(names, currentEffect.ordinal) { dialog, idx ->
                currentEffect = effects[idx]
                pagerView.effect = currentEffect
                pagerView.playPreviewBounce()
                dialog.dismiss()
            }
            .show()
    }

    private fun showSecurityCenterDialog() {
        val opts = arrayOf("👁‍🗨  Kelola Aplikasi Tersembunyi (Hide App)", "🔐  Atur / Ubah PIN AppLock")
        AlertDialog.Builder(this, dialogThemeRes())
            .setTitle("Keamanan Aplikasi")
            .setItems(opts) { _, idx ->
                if (idx == 0) verifyPinThen { showHiddenAppsManager() }
                else showSetPinDialog(null)
            }
            .show()
    }

    private fun pickWallpaperImage() {
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }
        startActivityForResult(Intent.createChooser(intent, "Pilih Gambar Wallpaper"), REQ_PICK_WALLPAPER)
    }

    private fun pickAndroidWidget() {
        val widgetId = appWidgetHost.allocateAppWidgetId()
        val pickIntent = Intent(AppWidgetManager.ACTION_APPWIDGET_PICK).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        }
        startActivityForResult(pickIntent, REQ_PICK_WIDGET)
    }

    // --- MENU TEKAN LAMA IKON: APPLOCK & HIDE APP ---
    private fun showAppOptionsDialog(app: AppEntry) {
        val locked = isAppLocked(app.packageName)
        val actions = arrayOf(
            if (locked) "🔓  Buka Kunci (AppLock)" else "🔒  Kunci Aplikasi (AppLock)",
            "🙈  Sembunyikan (Hide App)",
            "ℹ  Info Aplikasi"
        )
        AlertDialog.Builder(this, dialogThemeRes())
            .setTitle(app.label)
            .setItems(actions) { _, which ->
                when (which) {
                    0 -> verifyPinThen {
                        toggleAppLock(app.packageName)
                        refreshLauncherData()
                        Toast.makeText(this, if (!locked) "${app.label} dikunci" else "Kunci dilepas", Toast.LENGTH_SHORT).show()
                    }
                    1 -> verifyPinThen {
                        toggleHideApp(app.packageName)
                        refreshLauncherData()
                        Toast.makeText(this, "${app.label} disembunyikan", Toast.LENGTH_SHORT).show()
                    }
                    2 -> {
                        val infoIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.parse("package:${app.packageName}")
                        }
                        startActivity(infoIntent)
                    }
                }
            }
            .show()
    }

    private fun showHiddenAppsManager() {
        val hiddenPkgs = getHiddenSet().toList()
        if (hiddenPkgs.isEmpty()) {
            Toast.makeText(this, "Belum ada aplikasi tersembunyi", Toast.LENGTH_SHORT).show()
            return
        }
        val pm = packageManager
        val names = hiddenPkgs.map { pkg ->
            try { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() } catch (_: Exception) { pkg }
        }.toTypedArray()

        AlertDialog.Builder(this, dialogThemeRes())
            .setTitle("Aplikasi Tersembunyi (Ketuk untuk Tampilkan)")
            .setItems(names) { _, idx ->
                toggleHideApp(hiddenPkgs[idx])
                refreshLauncherData()
                Toast.makeText(this, "${names[idx]} ditampilkan kembali", Toast.LENGTH_SHORT).show()
            }
            .setPositiveButton("Selesai", null)
            .show()
    }

    // --- KEAMANAN PIN ---
    private fun getSavedPin(): String? = prefs.getString("applock_pin", null)
    private fun getLockedSet(): Set<String> = prefs.getStringSet("locked_apps", emptySet()) ?: emptySet()
    private fun getHiddenSet(): Set<String> = prefs.getStringSet("hidden_apps", emptySet()) ?: emptySet()
    private fun isAppLocked(pkg: String): Boolean = getLockedSet().contains(pkg)

    private fun toggleAppLock(pkg: String) {
        val set = getLockedSet().toMutableSet()
        if (!set.add(pkg)) set.remove(pkg)
        prefs.edit().putStringSet("locked_apps", set).apply()
    }

    private fun toggleHideApp(pkg: String) {
        val set = getHiddenSet().toMutableSet()
        if (!set.add(pkg)) set.remove(pkg)
        prefs.edit().putStringSet("hidden_apps", set).apply()
    }

    private fun verifyPinThen(onSuccess: () -> Unit) {
        val savedPin = getSavedPin()
        if (savedPin == null) {
            showSetPinDialog(onSuccess)
            return
        }
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            hint = "Masukkan PIN 4 digit"
        }
        AlertDialog.Builder(this, dialogThemeRes())
            .setTitle("🔐 Verifikasi PIN")
            .setView(input)
            .setPositiveButton("Buka") { _, _ ->
                if (input.text.toString() == savedPin) onSuccess()
                else Toast.makeText(this, "PIN salah!", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun showSetPinDialog(onComplete: (() -> Unit)?) {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            hint = "Buat PIN baru (minimal 4 angka)"
        }
        AlertDialog.Builder(this, dialogThemeRes())
            .setTitle("Atur PIN AppLock & Hide App")
            .setView(input)
            .setPositiveButton("Simpan") { _, _ ->
                val pin = input.text.toString().trim()
                if (pin.length >= 4) {
                    prefs.edit().putString("applock_pin", pin).apply()
                    Toast.makeText(this, "PIN disimpan", Toast.LENGTH_SHORT).show()
                    onComplete?.invoke()
                } else {
                    Toast.makeText(this, "PIN minimal 4 angka", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun launchAppWithLockCheck(app: AppEntry) {
        if (isAppLocked(app.packageName)) {
            verifyPinThen { openPackage(app.packageName) }
        } else {
            openPackage(app.packageName)
        }
    }

    private fun openPackage(pkg: String) {
        val intent = packageManager.getLaunchIntentForPackage(pkg)
        if (intent != null) {
            val count = prefs.getInt("count_$pkg", 0) + 1
            prefs.edit().putInt("count_$pkg", count).apply()
            startActivity(intent)
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_PICK_WALLPAPER && resultCode == RESULT_OK && data?.data != null) {
            val uri = data.data!!
            val targets = arrayOf("Layar Beranda Saja", "Layar Kunci Saja", "Beranda & Layar Kunci")
            AlertDialog.Builder(this, dialogThemeRes())
                .setTitle("Terapkan Wallpaper ke:")
                .setItems(targets) { _, choice ->
                    try {
                        val stream = contentResolver.openInputStream(uri)
                        val bmp = BitmapFactory.decodeStream(stream)
                        stream?.close()
                        if (bmp != null) {
                            val wm = WallpaperManager.getInstance(this)
                            when (choice) {
                                0 -> wm.setBitmap(bmp, null, true, WallpaperManager.FLAG_SYSTEM)
                                1 -> wm.setBitmap(bmp, null, true, WallpaperManager.FLAG_LOCK)
                                2 -> {
                                    wm.setBitmap(bmp, null, true, WallpaperManager.FLAG_SYSTEM)
                                    wm.setBitmap(bmp, null, true, WallpaperManager.FLAG_LOCK)
                                }
                            }
                            Toast.makeText(this, "Wallpaper diterapkan!", Toast.LENGTH_SHORT).show()
                        }
                    } catch (_: Exception) {
                        Toast.makeText(this, "Gagal memuat wallpaper", Toast.LENGTH_SHORT).show()
                    }
                }
                .show()
        } else if (requestCode == REQ_VOICE_SEARCH && resultCode == RESULT_OK && data != null) {
            val spoken = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrEmpty()) {
                openAppDrawer(focusSearch = false)
                drawerSearchInput.setText(spoken)
            }
        } else if (requestCode == REQ_PICK_WIDGET && data != null) {
            val widgetId = data.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1)
            if (resultCode == RESULT_OK && widgetId != -1) {
                val info = appWidgetManager.getAppWidgetInfo(widgetId)
                if (info?.configure != null) {
                    val cfgIntent = Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE).apply {
                        component = info.configure
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                    }
                    startActivityForResult(cfgIntent, REQ_CONFIGURE_WIDGET)
                } else {
                    attachWidgetToHome(widgetId)
                }
            } else if (widgetId != -1) {
                appWidgetHost.deleteAppWidgetId(widgetId)
            }
        } else if (requestCode == REQ_CONFIGURE_WIDGET && data != null) {
            val widgetId = data.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1)
            if (resultCode == RESULT_OK && widgetId != -1) attachWidgetToHome(widgetId)
        }
    }

    private fun attachWidgetToHome(widgetId: Int) {
        val info = appWidgetManager.getAppWidgetInfo(widgetId) ?: return
        val hostView = appWidgetHost.createView(this, widgetId, info)
        hostView.setAppWidget(widgetId, info)
        widgetContainer.removeAllViews()
        widgetContainer.addView(hostView, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(150), Gravity.TOP
        ))
    }

    private fun attachTouchScaleFeedback(target: View) {
        target.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.90f).scaleY(0.90f).setDuration(90).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
            }
            false
        }
    }

    private fun attachBounceAnim(v: View) {
        v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(80).withEndAction {
            v.animate().scaleX(1f).scaleY(1f).setDuration(130).start()
        }.start()
    }

    private fun createRoundBg(fillColor: Int, radius: Float, strokeColor: Int): GradientDrawable {
        return GradientDrawable().apply {
            setColor(fillColor)
            cornerRadius = radius
            if (strokeColor != Color.TRANSPARENT) setStroke(dp(1), strokeColor)
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onBackPressed() {
        when {
            isFolderOpen -> closeFolderOverlay()
            isDrawerOpen -> closeAppDrawer()
            isSneakPeekOpen -> exitSneakPeekMode()
        }
    }

    // --- MESIN PEMBACA ICON PACK PIHAK KETIGA ---
    inner class IconPackEngine(private val ctx: Context) {
        private var packPkg: String = ""
        private var packRes: Resources? = null
        private val componentMap = HashMap<String, String>()
        private val packageMap = HashMap<String, String>()
        private val iconCache = HashMap<String, Drawable>()
        private val iconBacks = mutableListOf<String>()
        private var iconMask: String? = null
        private var iconUpon: String? = null
        private var iconScale: Float = 0.85f

        fun findInstalledIconPacks(): List<Pair<String, String>> {
            val pm = ctx.packageManager
            val found = LinkedHashMap<String, String>()
            val intents = listOf(
                Intent("org.adw.launcher.THEMES"),
                Intent("com.novalauncher.THEME"),
                Intent("com.gau.go.launcherex.theme"),
                Intent(Intent.ACTION_MAIN).addCategory("com.anddoes.launcher.THEME"),
                Intent(Intent.ACTION_MAIN).addCategory("com.fede.launcher.THEME_ICONPACK")
            )
            for (intent in intents) {
                val list = pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
                for (ri in list) {
                    val pkg = ri.activityInfo.packageName
                    if (!found.containsKey(pkg)) found[pkg] = ri.loadLabel(pm).toString()
                }
            }
            return found.map { Pair(it.key, it.value) }.sortedBy { it.second.lowercase() }
        }

        fun loadIconPack(pkg: String) {
            packPkg = pkg
            packRes = null
            componentMap.clear()
            packageMap.clear()
            iconCache.clear()
            iconBacks.clear()
            iconMask = null
            iconUpon = null
            iconScale = 0.85f
            if (pkg.isEmpty()) return

            try {
                val res = ctx.packageManager.getResourcesForApplication(pkg)
                packRes = res
                val xmlId = res.getIdentifier("appfilter", "xml", pkg)
                if (xmlId != 0) {
                    parseAppFilter(res.getXml(xmlId))
                } else {
                    val stream = res.assets.open("appfilter.xml")
                    val parser = XmlPullParserFactory.newInstance().newPullParser()
                    parser.setInput(stream, "UTF-8")
                    parseAppFilter(parser)
                    stream.close()
                }
            } catch (_: Exception) {
                packPkg = ""
                packRes = null
            }
        }

        private fun parseAppFilter(parser: XmlPullParser) {
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG) {
                    when (parser.name) {
                        "item" -> {
                            val comp = parser.getAttributeValue(null, "component")
                            val drawable = parser.getAttributeValue(null, "drawable")
                            if (!comp.isNullOrEmpty() && !drawable.isNullOrEmpty()) {
                                componentMap[comp] = drawable
                                val start = comp.indexOf('{')
                                val slash = comp.indexOf('/')
                                if (start != -1 && slash > start) {
                                    val pkgName = comp.substring(start + 1, slash)
                                    if (!packageMap.containsKey(pkgName)) packageMap[pkgName] = drawable
                                }
                            }
                        }
                        "iconback" -> for (i in 0 until parser.attributeCount) {
                            parser.getAttributeValue(i)?.let { if (it.isNotEmpty()) iconBacks.add(it) }
                        }
                        "iconmask" -> if (parser.attributeCount > 0) iconMask = parser.getAttributeValue(0)
                        "iconupon" -> if (parser.attributeCount > 0) iconUpon = parser.getAttributeValue(0)
                        "scale" -> parser.getAttributeValue(null, "factor")?.toFloatOrNull()?.let {
                            if (it in 0.3f..1.2f) iconScale = it
                        }
                    }
                }
                event = parser.next()
            }
        }

        fun getThemedIcon(component: ComponentName, fallback: Drawable): Drawable {
            if (packPkg.isEmpty() || packRes == null) return fallback
            val key = "ComponentInfo{${component.packageName}/${component.className}}"
            iconCache[key]?.let { return it }

            val drawableName = componentMap[key] ?: packageMap[component.packageName]
            if (drawableName != null) {
                loadPackDrawable(drawableName)?.let {
                    iconCache[key] = it
                    return it
                }
            }
            if (iconBacks.isNotEmpty() || iconMask != null || iconUpon != null) {
                composeMaskedIcon(fallback, component.packageName.hashCode())?.let {
                    iconCache[key] = it
                    return it
                }
            }
            return fallback
        }

        private fun loadPackDrawable(name: String): Drawable? {
            val res = packRes ?: return null
            return try {
                val id = res.getIdentifier(name, "drawable", packPkg)
                if (id != 0) res.getDrawable(id, null) else null
            } catch (_: Exception) { null }
        }

        private fun composeMaskedIcon(base: Drawable, seed: Int): Drawable? {
            return try {
                val size = 144
                val result = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(result)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

                if (iconBacks.isNotEmpty()) {
                    loadPackDrawable(iconBacks[abs(seed) % iconBacks.size])?.let {
                        it.setBounds(0, 0, size, size)
                        it.draw(canvas)
                    }
                }
                val scaled = (size * iconScale).toInt()
                val offset = (size - scaled) / 2
                base.setBounds(offset, offset, offset + scaled, offset + scaled)
                base.draw(canvas)

                iconMask?.let { maskName ->
                    loadPackDrawable(maskName)?.let { maskDrawable ->
                        val maskBmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                        val maskCanvas = Canvas(maskBmp)
                        maskDrawable.setBounds(0, 0, size, size)
                        maskDrawable.draw(maskCanvas)
                        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
                        canvas.drawBitmap(maskBmp, 0f, 0f, paint)
                        paint.xfermode = null
                    }
                }
                iconUpon?.let { uponName ->
                    loadPackDrawable(uponName)?.let {
                        it.setBounds(0, 0, size, size)
                        it.draw(canvas)
                    }
                }
                BitmapDrawable(ctx.resources, result)
            } catch (_: Exception) { null }
        }
    }

    // --- KOMPONEN HALAMAN GESER DENGAN EFEK TRANSISI ---
    inner class ZenPagerView(context: Context) : FrameLayout(context) {
        private val pages = mutableListOf<View>()
        private var currentPage = 0
        private var scrollOffset = 0f
        private var downX = 0f
        private var downY = 0f
        private var startOffset = 0f
        private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

        var effect: ScrollEffect = ScrollEffect.CLASSIC
        var onPageChanged: ((Int, Int) -> Unit)? = null

        fun setPages(newPages: List<View>) {
            removeAllViews()
            pages.clear()
            pages.addAll(newPages)
            pages.forEach { addView(it, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)) }
            currentPage = currentPage.coerceIn(0, maxOf(0, pages.size - 1))
            scrollOffset = currentPage.toFloat()
            post {
                applyTransforms()
                onPageChanged?.invoke(currentPage, pages.size)
            }
        }

        fun playPreviewBounce() {
            if (pages.isEmpty()) return
            val anim = ValueAnimator.ofFloat(currentPage.toFloat(), currentPage + 0.35f, currentPage.toFloat())
            anim.duration = 550
            anim.addUpdateListener {
                scrollOffset = it.animatedValue as Float
                applyTransforms()
            }
            anim.start()
        }

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
            if (pages.size <= 1) return false
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.x
                    downY = ev.y
                    startOffset = scrollOffset
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.x - downX
                    val dy = ev.y - downY
                    if (abs(dx) > touchSlop && abs(dx) > abs(dy) * 1.2f) return true
                }
            }
            return false
        }

        override fun onTouchEvent(ev: MotionEvent): Boolean {
            if (pages.size <= 1 || width == 0) return false
            when (ev.action) {
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.x - downX
                    scrollOffset = (startOffset - dx / width.toFloat()).coerceIn(0f, (pages.size - 1).toFloat())
                    applyTransforms()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val target = Math.round(scrollOffset).coerceIn(0, pages.size - 1)
                    smoothSnapTo(target)
                }
            }
            return true
        }

        private fun smoothSnapTo(targetPage: Int) {
            currentPage = targetPage
            val anim = ValueAnimator.ofFloat(scrollOffset, targetPage.toFloat())
            anim.duration = 240
            anim.interpolator = DecelerateInterpolator()
            anim.addUpdateListener {
                scrollOffset = it.animatedValue as Float
                applyTransforms()
            }
            anim.start()
            onPageChanged?.invoke(currentPage, pages.size)
        }

        private fun applyTransforms() {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f) return

            for (i in pages.indices) {
                val page = pages[i]
                val pos = i - scrollOffset
                if (pos <= -1f || pos >= 1f) {
                    page.visibility = View.INVISIBLE
                    continue
                }
                page.visibility = View.VISIBLE
                page.rotation = 0f
                page.scaleX = 1f
                page.scaleY = 1f
                page.alpha = 1f

                when (effect) {
                    ScrollEffect.CLASSIC -> page.translationX = pos * w
                    ScrollEffect.TURNTABLE -> {
                        page.translationX = pos * w
                        page.pivotX = w * 0.5f
                        page.pivotY = h
                        page.rotation = 22f * pos
                        page.alpha = 1f - abs(pos) * 0.25f
                    }
                    ScrollEffect.DEPTH -> {
                        if (pos <= 0f) page.translationX = pos * w
                        else {
                            page.translationX = 0f
                            val scale = 0.82f + 0.18f * (1f - pos)
                            page.scaleX = scale
                            page.scaleY = scale
                            page.alpha = 1f - pos
                        }
                    }
                    ScrollEffect.ZOOM_OUT -> {
                        page.translationX = pos * w
                        val scale = maxOf(0.84f, 1f - abs(pos) * 0.16f)
                        page.scaleX = scale
                        page.scaleY = scale
                        page.alpha = maxOf(0.5f, 1f - abs(pos) * 0.5f)
                    }
                }
            }
        }
    }
}
