package com.mini.launcher

import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.app.WallpaperManager
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.*
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.*
import android.view.animation.DecelerateInterpolator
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
    CLASSIC("Classic (Normal)"),
    TURNTABLE("Turntable (Miring)"),
    DEPTH("Depth (Kedalaman)"),
    ZOOM_OUT("Zoom Out")
}

enum class LauncherTheme(
    val title: String,
    val barBg: String,
    val borderColor: String,
    val accentColor: String,
    val folderBg: String,
    val barTextColor: String,
    val isLightDialog: Boolean
) {
    ZEN_DARK("Zen Dark (Gelap Transparan)", "#6615181E", "#44FFFFFF", "#CC1E88E5", "#66232834", "#FFFFFF", false),
    ZEN_LIGHT("Zen Light (Kaca Terang)", "#CCFFFFFF", "#55000000", "#FF1976D2", "#CCE8EEF5", "#1A1C20", true),
    ZEN_BLUE("Zen Blue (Biru ASUS)", "#770A2540", "#664FC3F7", "#FF0288D1", "#7710365C", "#FFFFFF", false),
    EMERALD("Emerald (Hijau Zamrud)", "#770B2E23", "#664DB6AC", "#FF00897B", "#77124233", "#FFFFFF", false),
    CRIMSON("Crimson (Merah Senja)", "#77361018", "#66EF9A9A", "#FFD32F2F", "#774D1823", "#FFFFFF", false),
    VIOLET("Royal Violet (Ungu Neon)", "#77221138", "#66CE93D8", "#FF8E24AA", "#7731194F", "#FFFFFF", false)
}

class MainActivity : Activity() {

    private val prefs by lazy { getSharedPreferences("zen_launcher_prefs", Context.MODE_PRIVATE) }
    private lateinit var rootLayout: FrameLayout
    private lateinit var searchBar: LinearLayout
    private lateinit var searchText: TextView
    private lateinit var menuBtn: TextView
    private lateinit var pagerView: ZenPagerView
    private lateinit var pageIndicator: TextView
    private lateinit var dockContainer: LinearLayout
    private lateinit var widgetContainer: FrameLayout
    private lateinit var swipeDetector: GestureDetector

    private lateinit var appWidgetManager: AppWidgetManager
    private lateinit var appWidgetHost: AppWidgetHost
    private lateinit var iconPackEngine: IconPackEngine

    private var allApps: List<AppEntry> = emptyList()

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
        get() = LauncherTheme.values().getOrElse(prefs.getInt("color_theme", 0)) { LauncherTheme.ZEN_DARK }
        set(v) = prefs.edit().putInt("color_theme", v.ordinal).apply()

    private var gridCols: Int
        get() = prefs.getInt("grid_cols", 4)
        set(v) = prefs.edit().putInt("grid_cols", v).apply()

    private var gridRows: Int
        get() = prefs.getInt("grid_rows", 4)
        set(v) = prefs.edit().putInt("grid_rows", v).apply()

    private var selectedIconPack: String
        get() = prefs.getString("icon_pack_pkg", "") ?: ""
        set(v) = prefs.edit().putString("icon_pack_pkg", v).apply()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        appWidgetManager = AppWidgetManager.getInstance(this)
        appWidgetHost = AppWidgetHost(this, 2048)
        iconPackEngine = IconPackEngine(this)
        iconPackEngine.loadIconPack(selectedIconPack)

        setupSwipeUpGesture()
        buildMainUI()
        applyThemeToChrome()
        refreshLauncherData()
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

    private fun dialogThemeRes(): Int {
        return if (currentTheme.isLightDialog) {
            android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
        } else {
            android.R.style.Theme_DeviceDefault_Dialog_Alert
        }
    }

    private fun setupSwipeUpGesture() {
        swipeDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                if (e1 != null) {
                    val dy = e1.y - e2.y
                    val dx = abs(e1.x - e2.x)
                    if (dy > 160 && dy > dx * 1.6f && abs(velocityY) > 250) {
                        showQuickManageMenu()
                        return true
                    }
                }
                return false
            }
        })
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        swipeDetector.onTouchEvent(ev)
        return super.dispatchTouchEvent(ev)
    }

    private fun buildMainUI() {
        rootLayout = FrameLayout(this)

        val mainColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(34), dp(12), dp(12))
        }

        // 1. Bilah Pencarian Cerdas & Penemuan Kontekstual
        searchBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(11), dp(16), dp(11))
            setOnClickListener { showSmartSearchDialog() }
        }
        searchText = TextView(this).apply {
            text = "🔍  Cari aplikasi & rekomendasi cerdas..."
            textSize = 14f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        menuBtn = TextView(this).apply {
            text = "⚙"
            textSize = 18f
            setPadding(dp(8), 0, 0, 0)
            setOnClickListener { showQuickManageMenu() }
        }
        searchBar.addView(searchText)
        searchBar.addView(menuBtn)
        mainColumn.addView(searchBar, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8) })

        // 2. Slot Widget Beranda
        widgetContainer = FrameLayout(this)
        mainColumn.addView(widgetContainer, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        // 3. Area Halaman Utama dengan Efek Gulir
        pagerView = ZenPagerView(this).apply {
            effect = currentEffect
            onPageChanged = { page, total ->
                pageIndicator.text = "● ".repeat(page) + "◉ " + "● ".repeat((total - page - 1).coerceAtLeast(0))
            }
        }
        mainColumn.addView(pagerView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        // 4. Indikator Halaman & Tombol Geser Atas
        pageIndicator = TextView(this).apply {
            gravity = Gravity.CENTER
            textSize = 11f
            setTextColor(Color.parseColor("#CCFFFFFF"))
            setPadding(0, dp(4), 0, dp(2))
        }
        mainColumn.addView(pageIndicator)

        val swipeHint = TextView(this).apply {
            text = "▲  Geser ke atas atau ketuk untuk kelola peluncur"
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#B3FFFFFF"))
            setPadding(0, dp(2), 0, dp(8))
            setOnClickListener { showQuickManageMenu() }
        }
        mainColumn.addView(swipeHint)

        // 5. Dock Bawah Ala ASUS ZenUI
        dockContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        mainColumn.addView(dockContainer, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        rootLayout.addView(mainColumn)
        setContentView(rootLayout)
    }

    private fun applyThemeToChrome() {
        val t = currentTheme
        val barFill = Color.parseColor(t.barBg)
        val stroke = Color.parseColor(t.borderColor)
        val txtColor = Color.parseColor(t.barTextColor)

        searchBar.background = createRoundBg(barFill, dp(24).toFloat(), stroke)
        searchText.setTextColor(txtColor)
        menuBtn.setTextColor(txtColor)
        dockContainer.background = createRoundBg(barFill, dp(22).toFloat(), stroke)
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
            gravity = Gravity.TOP
            setPadding(dp(2), dp(6), dp(2), dp(2))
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

    private fun createAppIconView(app: AppEntry): View {
        val isCompact = gridCols >= 5 || gridRows >= 5
        val iconSize = if (isCompact) dp(42) else dp(50)
        val fontSize = if (isCompact) 10.5f else 11.5f

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(2), dp(4), dp(2), dp(4))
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
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setShadowLayer(4f, 1f, 1f, Color.BLACK)
            setPadding(0, dp(3), 0, 0)
        }
        box.addView(label)
        return box
    }

    private fun createFolderIconView(title: String, apps: List<AppEntry>): View {
        val isCompact = gridCols >= 5 || gridRows >= 5
        val folderSize = if (isCompact) dp(42) else dp(50)
        val miniSize = if (isCompact) dp(14) else dp(17)
        val fontSize = if (isCompact) 10.5f else 11.5f
        val t = currentTheme

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(2), dp(4), dp(2), dp(4))
            setOnClickListener { showFolderPopup(title, apps) }
        }

        val folderSquare = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(4), dp(4), dp(4))
            background = createRoundBg(
                Color.parseColor(t.folderBg),
                dp(15).toFloat(),
                Color.parseColor(t.borderColor)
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
            folderSquare.addView(miniRow)
        }
        box.addView(folderSquare, LinearLayout.LayoutParams(folderSize, folderSize))

        val label = TextView(this).apply {
            text = title
            textSize = fontSize
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setShadowLayer(4f, 1f, 1f, Color.BLACK)
            setPadding(0, dp(3), 0, 0)
        }
        box.addView(label)
        return box
    }

    private fun renderDock() {
        dockContainer.removeAllViews()
        val favorites = allApps.sortedByDescending { it.launchCount }.take(4)
        val accent = Color.parseColor(currentTheme.accentColor)

        if (isTwoLayerMode) {
            favorites.take(2).forEach { app ->
                dockContainer.addView(createDockItem(app), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
            val drawerBtn = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setOnClickListener { showAllAppsDrawer() }
            }
            val circle = TextView(this).apply {
                text = "⋮⋮⋮"
                textSize = 20f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                background = createRoundBg(accent, dp(25).toFloat(), Color.WHITE)
            }
            drawerBtn.addView(circle, LinearLayout.LayoutParams(dp(48), dp(48)))
            dockContainer.addView(drawerBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            favorites.drop(2).take(2).forEach { app ->
                dockContainer.addView(createDockItem(app), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
        } else {
            favorites.forEach { app ->
                dockContainer.addView(createDockItem(app), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
        }
    }

    private fun createDockItem(app: AppEntry): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setOnClickListener { launchAppWithLockCheck(app) }
        }
        val iv = ImageView(this).apply { setImageDrawable(app.icon) }
        box.addView(iv, LinearLayout.LayoutParams(dp(46), dp(46)))
        return box
    }

    // --- POPUP FOLDER SMART GROUP ---
    private fun showFolderPopup(title: String, apps: List<AppEntry>) {
        val grid = GridView(this).apply {
            numColumns = 3
            verticalSpacing = dp(12)
            horizontalSpacing = dp(8)
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        var dialog: AlertDialog? = null
        grid.adapter = object : BaseAdapter() {
            override fun getCount() = apps.size
            override fun getItem(p: Int) = apps[p]
            override fun getItemId(p: Int) = p.toLong()
            override fun getView(p: Int, cv: View?, parent: ViewGroup?): View {
                val item = apps[p]
                return createAppIconView(item).apply {
                    setOnClickListener {
                        dialog?.dismiss()
                        launchAppWithLockCheck(item)
                    }
                    setOnLongClickListener {
                        dialog?.dismiss()
                        showAppOptionsDialog(item)
                        true
                    }
                }
            }
        }
        dialog = AlertDialog.Builder(this, dialogThemeRes())
            .setTitle("📁  $title (${apps.size})")
            .setView(grid)
            .setPositiveButton("Tutup", null)
            .show()
    }

    // --- LACI SEMUA APLIKASI (MODE 2 LAPISAN) ---
    private fun showAllAppsDrawer() {
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        val searchInput = EditText(this).apply {
            hint = "Ketik nama aplikasi..."
            setSingleLine(true)
        }
        wrapper.addView(searchInput)

        val grid = GridView(this).apply {
            numColumns = gridCols
            verticalSpacing = dp(10)
            setPadding(0, dp(10), 0, 0)
        }
        wrapper.addView(grid, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(420)))

        var filtered = allApps
        var dialog: AlertDialog? = null

        val adapter = object : BaseAdapter() {
            override fun getCount() = filtered.size
            override fun getItem(p: Int) = filtered[p]
            override fun getItemId(p: Int) = p.toLong()
            override fun getView(p: Int, cv: View?, parent: ViewGroup?): View {
                val app = filtered[p]
                return createAppIconView(app).apply {
                    setOnClickListener {
                        dialog?.dismiss()
                        launchAppWithLockCheck(app)
                    }
                    setOnLongClickListener {
                        dialog?.dismiss()
                        showAppOptionsDialog(app)
                        true
                    }
                }
            }
        }
        grid.adapter = adapter

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                val q = s?.toString()?.trim() ?: ""
                filtered = if (q.isEmpty()) allApps else allApps.filter { it.label.contains(q, true) }
                adapter.notifyDataSetChanged()
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })

        dialog = AlertDialog.Builder(this, dialogThemeRes())
            .setTitle("Semua Aplikasi (${allApps.size})")
            .setView(wrapper)
            .setNegativeButton("Tutup", null)
            .show()
    }

    // --- PENCARIAN CERDAS & REKOMENDASI KONTEKSTUAL ---
    private fun showSmartSearchDialog() {
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        val input = EditText(this).apply {
            hint = "Cari aplikasi..."
            setSingleLine(true)
        }
        val subtitle = TextView(this).apply {
            text = "✨ Rekomendasi Kontekstual (Sering Dipakai)"
            textSize = 12f
            setTextColor(Color.parseColor(currentTheme.accentColor))
            setPadding(0, dp(8), 0, dp(8))
        }
        val grid = GridView(this).apply {
            numColumns = 4
            verticalSpacing = dp(10)
        }
        wrapper.addView(input)
        wrapper.addView(subtitle)
        wrapper.addView(grid, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(260)))

        var currentList = allApps.sortedByDescending { it.launchCount }.take(8)
        var dialog: AlertDialog? = null

        val adapter = object : BaseAdapter() {
            override fun getCount() = currentList.size
            override fun getItem(p: Int) = currentList[p]
            override fun getItemId(p: Int) = p.toLong()
            override fun getView(p: Int, cv: View?, parent: ViewGroup?): View {
                val app = currentList[p]
                return createAppIconView(app).apply {
                    setOnClickListener {
                        dialog?.dismiss()
                        launchAppWithLockCheck(app)
                    }
                }
            }
        }
        grid.adapter = adapter

        input.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                val q = s?.toString()?.trim() ?: ""
                if (q.isEmpty()) {
                    subtitle.text = "✨ Rekomendasi Kontekstual (Sering Dipakai)"
                    currentList = allApps.sortedByDescending { it.launchCount }.take(8)
                } else {
                    subtitle.text = "Hasil Pencarian \"$q\""
                    currentList = allApps.filter { it.label.contains(q, true) }
                        .sortedByDescending { it.launchCount }
                }
                adapter.notifyDataSetChanged()
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })

        dialog = AlertDialog.Builder(this, dialogThemeRes())
            .setTitle("Pencarian Cerdas")
            .setView(wrapper)
            .setNegativeButton("Tutup", null)
            .show()
    }

    // --- MENU SWIPE-UP: KELOLA LAYAR BERANDA ---
    private fun showQuickManageMenu() {
        val modeLabel = if (isTwoLayerMode) "Mode: Dua Lapisan (App Drawer)" else "Mode: Satu Lapisan (Semua di Beranda)"
        val groupLabel = if (isSmartGroupEnabled) "Smart Group Folder: AKTIF" else "Smart Group Folder: NONAKTIF"
        val gridLabel = "Ukuran Grid: ${gridCols}×${gridRows}"
        val packName = iconPackEngine.getActivePackLabel()

        val options = arrayOf(
            "🎨  Paket Ikon: $packName",
            "🌈  Tema Warna: ${currentTheme.title}",
            "📐  $gridLabel",
            "📑  $modeLabel",
            "📁  $groupLabel",
            "🎞  Efek Gulir: ${currentEffect.title}",
            "🖼  Atur Wallpaper (Beranda / Layar Kunci)",
            "🧩  Tambah Widget ke Beranda",
            "👁‍🗨  Aplikasi Tersembunyi (Hide App)",
            "🔐  Ubah PIN AppLock"
        )

        AlertDialog.Builder(this, dialogThemeRes())
            .setTitle("Kelola Layar Beranda")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> showIconPackPicker()
                    1 -> showColorThemePicker()
                    2 -> showGridSizePicker()
                    3 -> {
                        isTwoLayerMode = !isTwoLayerMode
                        refreshLauncherData()
                        Toast.makeText(this, if (isTwoLayerMode) "Mode 2 Lapisan Aktif" else "Mode 1 Lapisan Aktif", Toast.LENGTH_SHORT).show()
                    }
                    4 -> {
                        isSmartGroupEnabled = !isSmartGroupEnabled
                        refreshLauncherData()
                        Toast.makeText(this, if (isSmartGroupEnabled) "Smart Group Aktif" else "Smart Group Nonaktif", Toast.LENGTH_SHORT).show()
                    }
                    5 -> showScrollEffectPicker()
                    6 -> pickWallpaperImage()
                    7 -> pickAndroidWidget()
                    8 -> verifyPinThen { showHiddenAppsManager() }
                    9 -> showSetPinDialog(null)
                }
            }
            .setNegativeButton("Tutup", null)
            .show()
    }

    // --- PEMILIH ICON PACK PIHAK KETIGA ---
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
            .setTitle(if (packs.isEmpty()) "Pilih Paket Ikon (Belum ada Icon Pack terinstal)" else "Pilih Paket Ikon")
            .setSingleChoiceItems(labels.toTypedArray(), currentIdx) { dialog, idx ->
                val chosenPkg = packages[idx]
                selectedIconPack = chosenPkg
                iconPackEngine.loadIconPack(chosenPkg)
                refreshLauncherData()
                Toast.makeText(this, "Paket Ikon: ${labels[idx]}", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    // --- PEMILIH TEMA WARNA ---
    private fun showColorThemePicker() {
        val themes = LauncherTheme.values()
        val names = themes.map { it.title }.toTypedArray()
        AlertDialog.Builder(this, dialogThemeRes())
            .setTitle("Pilih Tema Warna")
            .setSingleChoiceItems(names, currentTheme.ordinal) { dialog, idx ->
                currentTheme = themes[idx]
                applyThemeToChrome()
                refreshLauncherData()
                Toast.makeText(this, "Tema: ${currentTheme.title}", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }
            .show()
    }

    // --- PEMILIH UKURAN GRID (4x4, 4x5, 5x5) ---
    private fun showGridSizePicker() {
        val labels = arrayOf(
            "4 × 4 (16 ikon per halaman)",
            "4 × 5 (20 ikon per halaman)",
            "5 × 5 (25 ikon per halaman)"
        )
        val currentIdx = when {
            gridCols == 4 && gridRows == 4 -> 0
            gridCols == 4 && gridRows == 5 -> 1
            else -> 2
        }
        AlertDialog.Builder(this, dialogThemeRes())
            .setTitle("Pilih Ukuran Grid Beranda")
            .setSingleChoiceItems(labels, currentIdx) { dialog, idx ->
                when (idx) {
                    0 -> { gridCols = 4; gridRows = 4 }
                    1 -> { gridCols = 4; gridRows = 5 }
                    2 -> { gridCols = 5; gridRows = 5 }
                }
                refreshLauncherData()
                pagerView.playPreviewBounce()
                Toast.makeText(this, "Grid ${gridCols}×${gridRows} diterapkan", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }
            .show()
    }

    private fun showScrollEffectPicker() {
        val effects = ScrollEffect.values()
        val names = effects.map { it.title }.toTypedArray()
        AlertDialog.Builder(this, dialogThemeRes())
            .setTitle("Pilih Efek Transisi Halaman")
            .setSingleChoiceItems(names, currentEffect.ordinal) { dialog, idx ->
                currentEffect = effects[idx]
                pagerView.effect = currentEffect
                pagerView.playPreviewBounce()
                dialog.dismiss()
            }
            .show()
    }

    private fun pickWallpaperImage() {
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "image/*"
        }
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
            if (locked) "🔓  Buka Kunci Aplikasi (AppLock)" else "🔒  Kunci Aplikasi (AppLock)",
            "🙈  Sembunyikan Aplikasi (Hide App)",
            "ℹ  Info Aplikasi"
        )
        AlertDialog.Builder(this, dialogThemeRes())
            .setTitle(app.label)
            .setItems(actions) { _, which ->
                when (which) {
                    0 -> verifyPinThen {
                        toggleAppLock(app.packageName)
                        refreshLauncherData()
                        Toast.makeText(this, if (!locked) "${app.label} dikunci" else "Kunci ${app.label} dilepas", Toast.LENGTH_SHORT).show()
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
            Toast.makeText(this, "Belum ada aplikasi yang disembunyikan", Toast.LENGTH_SHORT).show()
            return
        }
        val pm = packageManager
        val names = hiddenPkgs.map { pkg ->
            try {
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            } catch (e: Exception) {
                pkg
            }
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

    // --- KEAMANAN PIN APPLOCK ---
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
                if (input.text.toString() == savedPin) {
                    onSuccess()
                } else {
                    Toast.makeText(this, "PIN salah!", Toast.LENGTH_SHORT).show()
                }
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
                    Toast.makeText(this, "PIN berhasil disimpan", Toast.LENGTH_SHORT).show()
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
                            Toast.makeText(this, "Wallpaper berhasil diterapkan!", Toast.LENGTH_SHORT).show()
                        }
                    } catch (e: Exception) {
                        Toast.makeText(this, "Gagal memuat gambar wallpaper", Toast.LENGTH_SHORT).show()
                    }
                }
                .show()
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
            if (resultCode == RESULT_OK && widgetId != -1) {
                attachWidgetToHome(widgetId)
            }
        }
    }

    private fun attachWidgetToHome(widgetId: Int) {
        val info = appWidgetManager.getAppWidgetInfo(widgetId) ?: return
        val hostView = appWidgetHost.createView(this, widgetId, info)
        hostView.setAppWidget(widgetId, info)
        widgetContainer.removeAllViews()
        widgetContainer.addView(hostView, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(130)
        ).apply { bottomMargin = dp(6) })
        Toast.makeText(this, "Widget ditambahkan ke layar beranda", Toast.LENGTH_SHORT).show()
    }

    private fun createRoundBg(fillColor: Int, radius: Float, strokeColor: Int): GradientDrawable {
        return GradientDrawable().apply {
            setColor(fillColor)
            cornerRadius = radius
            setStroke(dp(1), strokeColor)
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onBackPressed() {
        // Layar utama tidak tertutup tombol kembali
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
                    if (!found.containsKey(pkg)) {
                        found[pkg] = ri.loadLabel(pm).toString()
                    }
                }
            }
            return found.map { Pair(it.key, it.value) }.sortedBy { it.second.lowercase() }
        }

        fun getActivePackLabel(): String {
            if (packPkg.isEmpty()) return "Bawaan Sistem"
            return try {
                val pm = ctx.packageManager
                pm.getApplicationLabel(pm.getApplicationInfo(packPkg, 0)).toString()
            } catch (e: Exception) {
                "Bawaan Sistem"
            }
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
                                    if (!packageMap.containsKey(pkgName)) {
                                        packageMap[pkgName] = drawable
                                    }
                                }
                            }
                        }
                        "iconback" -> {
                            for (i in 0 until parser.attributeCount) {
                                val v = parser.getAttributeValue(i)
                                if (!v.isNullOrEmpty()) iconBacks.add(v)
                            }
                        }
                        "iconmask" -> {
                            if (parser.attributeCount > 0) iconMask = parser.getAttributeValue(0)
                        }
                        "iconupon" -> {
                            if (parser.attributeCount > 0) iconUpon = parser.getAttributeValue(0)
                        }
                        "scale" -> {
                            val f = parser.getAttributeValue(null, "factor")?.toFloatOrNull()
                            if (f != null && f in 0.3f..1.2f) iconScale = f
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
            } catch (_: Exception) {
                null
            }
        }

        private fun composeMaskedIcon(base: Drawable, seed: Int): Drawable? {
            return try {
                val size = 144
                val result = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(result)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

                if (iconBacks.isNotEmpty()) {
                    val backName = iconBacks[abs(seed) % iconBacks.size]
                    loadPackDrawable(backName)?.let { back ->
                        back.setBounds(0, 0, size, size)
                        back.draw(canvas)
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
                    loadPackDrawable(uponName)?.let { upon ->
                        upon.setBounds(0, 0, size, size)
                        upon.draw(canvas)
                    }
                }

                BitmapDrawable(ctx.resources, result)
            } catch (_: Exception) {
                null
            }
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
        private var isDragging = false
        private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

        var effect: ScrollEffect = ScrollEffect.TURNTABLE
        var onPageChanged: ((Int, Int) -> Unit)? = null

        fun setPages(newPages: List<View>) {
            removeAllViews()
            pages.clear()
            pages.addAll(newPages)
            pages.forEach { addView(it, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)) }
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
                    isDragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.x - downX
                    val dy = ev.y - downY
                    if (abs(dx) > touchSlop && abs(dx) > abs(dy) * 1.2f) {
                        isDragging = true
                        return true
                    }
                }
            }
            return false
        }

        override fun onTouchEvent(ev: MotionEvent): Boolean {
            if (pages.size <= 1 || width == 0) return false
            when (ev.action) {
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.x - downX
                    scrollOffset = (startOffset - dx / width.toFloat())
                        .coerceIn(0f, (pages.size - 1).toFloat())
                    applyTransforms()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val target = Math.round(scrollOffset).coerceIn(0, pages.size - 1)
                    smoothSnapTo(target)
                    isDragging = false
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
                    ScrollEffect.CLASSIC -> {
                        page.translationX = pos * w
                    }
                    ScrollEffect.TURNTABLE -> {
                        page.translationX = pos * w
                        page.pivotX = w * 0.5f
                        page.pivotY = h
                        page.rotation = 22f * pos
                        page.alpha = 1f - abs(pos) * 0.25f
                    }
                    ScrollEffect.DEPTH -> {
                        if (pos <= 0f) {
                            page.translationX = pos * w
                        } else {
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
