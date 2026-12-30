package dev.ksw

import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.*
import android.text.*
import android.util.LruCache
import android.view.*
import android.view.ViewGroup.LayoutParams.*
import android.widget.*
import java.util.concurrent.Executors
import org.json.*

@Suppress("DEPRECATION")
class MainActivity : Activity() {
    private fun m3(attr: Int, fallback: Int) =
        com.google.android.material.color.MaterialColors.getColor(this, attr, fallback)

    // Material 3 tonal color roles (dynamically harmonized with Android 12+ Material You).
    val surfaceBg by lazy { m3(com.google.android.material.R.attr.colorSurface, 0xff0f1413.toInt()) }
    val surfaceContainerLowest by lazy {
        m3(com.google.android.material.R.attr.colorSurfaceContainerLowest, 0xff0a0f0e.toInt())
    }
    val surfaceContainerLow by lazy {
        m3(com.google.android.material.R.attr.colorSurfaceContainerLow, 0xff171d1b.toInt())
    }
    val surfaceContainer by lazy {
        m3(com.google.android.material.R.attr.colorSurfaceContainer, 0xff1b2120.toInt())
    }
    val surfaceContainerHigh by lazy {
        m3(com.google.android.material.R.attr.colorSurfaceContainerHigh, 0xff252b2a.toInt())
    }
    val surfaceContainerHighest by lazy {
        m3(com.google.android.material.R.attr.colorSurfaceContainerHighest, 0xff303635.toInt())
    }
    val primary by lazy { m3(androidx.appcompat.R.attr.colorPrimary, 0xff80d5c8.toInt()) }
    val onPrimary by lazy { m3(com.google.android.material.R.attr.colorOnPrimary, 0xff003731.toInt()) }
    val primaryContainer by lazy {
        m3(com.google.android.material.R.attr.colorPrimaryContainer, 0xff005048.toInt())
    }
    val onPrimaryContainer by lazy {
        m3(com.google.android.material.R.attr.colorOnPrimaryContainer, 0xff9cf2e4.toInt())
    }
    val secondaryContainer by lazy {
        m3(com.google.android.material.R.attr.colorSecondaryContainer, 0xff334b47.toInt())
    }
    val onSecondaryContainer by lazy {
        m3(com.google.android.material.R.attr.colorOnSecondaryContainer, 0xffcce8e2.toInt())
    }
    val onSurface by lazy { m3(com.google.android.material.R.attr.colorOnSurface, 0xffdee4e1.toInt()) }
    val onSurfaceVariant by lazy {
        m3(com.google.android.material.R.attr.colorOnSurfaceVariant, 0xffbec9c5.toInt())
    }
    val outline by lazy { m3(com.google.android.material.R.attr.colorOutline, 0xff89938f.toInt()) }
    val outlineVariant by lazy {
        m3(com.google.android.material.R.attr.colorOutlineVariant, 0xff3f4946.toInt())
    }
    val rippleColor by lazy { (onSurface and 0x00ffffff) or 0x24000000 }

    // Legacy aliases mapped directly to Material 3 color roles.
    val mint: Int
        get() = primary
    val muted: Int
        get() = onSurfaceVariant
    val panel: Int
        get() = surfaceContainer
    val white: Int
        get() = onSurface
    val Int.dp
        get() = (this * resources.displayMetrics.density).toInt()

    val sky by lazy { Aurora(this).apply { surfaceColor = surfaceBg } }
    private var menuDepth = 0

    internal fun menuVisible(visible: Boolean) {
        menuDepth += if (visible) 1 else -1
        sky.running = resumed && current == null && menuDepth == 0
    }

    val root by lazy { FrameLayout(this) }
    val player by lazy {
        Player(applicationContext) { message ->
            runOnUiThread {
                status?.text = message
                status?.visibility = if (message.isBlank()) View.GONE else View.VISIBLE
                applyButton?.isEnabled =
                    !message.startsWith("Ошибка") && !message.startsWith("Загрузка")
            }
        }
    }
    var status: TextView? = null
    var applyButton: TextView? = null
    var current: Entry? = null
    private var surface: Surface? = null
    private var resumed = false
    private var paused = false
    private var category = "Все"
    private var query = ""
    private var position = 0
    private var scrollOffset = 0
    var items = listOf<Entry>()
    var cfg = JSONObject()
    val executor = Executors.newFixedThreadPool(2)
    val cache =
        object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
            override fun sizeOf(key: String, b: Bitmap) = b.byteCount
        }
    val favorites
        get() = prefs.getStringSet("favorites", emptySet())!!

    val playlist
        get() =
            JSONArray(prefs.getString("playlist", "[]")).let { a ->
                List(a.length()) { a.getString(it) }
            }

    fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    fun bg(color: Int, radius: Int = 16, strokeColor: Int = Color.TRANSPARENT, strokeDp: Int = 0) =
        GradientDrawable().apply {
            val resolved =
                when (color) {
                    0xff283749.toInt(),
                    0xcc161e2a.toInt(),
                    0xb409101b.toInt(),
                    0xbb0c1018.toInt(),
                    0xb009101a.toInt() -> surfaceContainerHigh
                    0xff141c27.toInt(),
                    0xff102335.toInt() -> surfaceContainer
                    0xff111922.toInt() -> surfaceContainerLow
                    else -> color
                }
            setColor(resolved)
            if (strokeDp > 0 && strokeColor != Color.TRANSPARENT) {
                setStroke(strokeDp.dp, strokeColor)
            }
            cornerRadius = radius.dp.toFloat()
        }

    fun col() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    fun row() = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }

    fun View.pad(x: Int, y: Int = x) = apply { setPadding(x.dp, y.dp, x.dp, y.dp) }

    fun label(s: String, size: Int = 15, color: Int = white, bold: Boolean = false) =
        TextView(this).apply {
            text = s
            textSize = size.toFloat()
            setTextColor(color)
            gravity = Gravity.CENTER_VERTICAL
            typeface =
                if (bold) Typeface.create("sans-serif-medium", Typeface.NORMAL)
                else Typeface.create("sans-serif", Typeface.NORMAL)
        }

    fun button(s: String, primaryBtn: Boolean = false, click: () -> Unit) =
        label(
                s,
                14,
                if (primaryBtn) onPrimary else onSecondaryContainer,
                true,
            )
            .apply {
                gravity = Gravity.CENTER
                pad(16, 8)
                minHeight = 44.dp
                letterSpacing = 0.01f
                val fill = if (primaryBtn) primary else secondaryContainer
                val rColor =
                    if (primaryBtn) (onPrimary and 0x00ffffff) or 0x33000000 else rippleColor
                background =
                    android.graphics.drawable.RippleDrawable(
                        android.content.res.ColorStateList.valueOf(rColor),
                        bg(fill, 24),
                        bg(0xffffffff.toInt(), 24),
                    )
                elastic()
                openOnClick(click)
            }

    fun textButton(s: String, click: () -> Unit) =
        label(s, 14, primary, true).apply {
            gravity = Gravity.CENTER
            pad(16, 8)
            minHeight = 40.dp
            background =
                android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(rippleColor),
                    null,
                    bg(0xffffffff.toInt(), 20),
                )
            elastic()
            openOnClick(click)
        }

    fun outlinedButton(s: String, click: () -> Unit) =
        label(s, 14, primary, true).apply {
            gravity = Gravity.CENTER
            pad(16, 8)
            minHeight = 44.dp
            background =
                android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(rippleColor),
                    bg(Color.TRANSPARENT, 24, outlineVariant, 1),
                    bg(0xffffffff.toInt(), 24),
                )
            elastic()
            openOnClick(click)
        }

    fun LinearLayout.add(
        v: View,
        w: Int = MATCH_PARENT,
        h: Int = WRAP_CONTENT,
        weight: Float = 0f,
        gap: Int = 0,
    ) {
        addView(
            v,
            LinearLayout.LayoutParams(w, h, weight).apply {
                if (orientation == LinearLayout.HORIZONTAL) leftMargin = gap.dp
                else topMargin = gap.dp
            },
        )
    }

    fun field(hintText: String, value: String = "") =
        EditText(this).apply {
            hint = hintText
            setText(value)
            textSize = 16f
            setSingleLine()
            setTextColor(onSurface)
            setHintTextColor(onSurfaceVariant)
            background = bg(surfaceContainerHigh, 14, outlineVariant, 1)
            pad(16, 12)
        }

    private var unregisterBack: (() -> Unit)? = null

    internal var openingBox: Rect? = null
    private var returnToCard: (() -> Unit)? = null

    internal fun View.openOnClick(action: () -> Unit) {
        setOnClickListener {
            val previous = openingBox
            openingBox = screenBox()
            try {
                action()
            } finally {
                openingBox = previous
            }
        }
    }

    private fun backToGallery() {
        val reverse = returnToCard
        if (reverse != null) reverse() else gallery()
    }

    internal var actions: Actions? = null
    private var browsing = listOf<Entry>()

    internal fun openActions(anchor: View): Actions {
        enableBack()
        return Actions(this, anchor).also { actions = it }
    }

    internal fun finishActions() {
        actions = null
        if (current == null) {
            unregisterBack?.invoke()
            unregisterBack = null
        }
    }

    private fun enableBack() {
        if (Build.VERSION.SDK_INT >= 33 && unregisterBack == null) {
            val callback =
                android.window.OnBackInvokedCallback { actions?.close() ?: backToGallery() }
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                callback,
            )
            unregisterBack = { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(callback) }
        }
    }

    override fun onCreate(state: Bundle?) {
        com.google.android.material.color.DynamicColors.applyToActivityIfAvailable(this)
        super.onCreate(state)
        root.setOnApplyWindowInsetsListener { v, i ->
            v.setPadding(
                i.systemWindowInsetLeft,
                i.systemWindowInsetTop,
                i.systemWindowInsetRight,
                i.systemWindowInsetBottom,
            )
            i
        }
        window.statusBarColor = surfaceBg
        window.navigationBarColor = surfaceBg
        setContentView(
            FrameLayout(this).apply {
                setBackgroundColor(surfaceBg)
                addView(sky)
                addView(root)
            }
        )
        cfg = options()
        items = library()
        query = state?.getString("query").orEmpty()
        category = state?.getString("category") ?: "Все"
        scrollOffset = state?.getInt("offset") ?: 0
        position = state?.getInt("position") ?: 0
        val entry = items.find { it.path == state?.getString("current") }
        if (entry == null) gallery() else preview(entry)
    }

    override fun onSaveInstanceState(b: Bundle) {
        super.onSaveInstanceState(b)
        b.putString("query", query)
        b.putString("category", category)
        b.putInt("position", position)
        b.putInt("offset", scrollOffset)
        b.putString("current", current?.path)
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        sky.running = current == null && menuDepth == 0
        play()
    }

    override fun onPause() {
        sky.running = false
        resumed = false
        player.pause(retain = true)
        super.onPause()
    }

    override fun onDestroy() {
        player.close()
        executor.shutdownNow()
        super.onDestroy()
    }

    // Some manufacturers still dispatch the legacy callback on API 33+.
    @Deprecated("Legacy Android back navigation")
    @android.annotation.SuppressLint("GestureBackNavigation")
    override fun onBackPressed() {
        if (actions != null) actions?.close()
        else if (current != null) backToGallery() else super.onBackPressed()
    }

    fun refresh() {
        items = library()
        current?.let { preview(items.firstOrNull { e -> e.path == it.path } ?: it) } ?: gallery()
    }

    private fun ripple(entry: Entry): Boolean =
        entry.path == "Shaders/Simple.frag" &&
            cfg.optBoolean(entry.path + ":adapt", true) &&
            !cfg.has(entry.path + ":t0") &&
            cfg.optInt(entry.path + ":r16", 10) == 10 &&
            !prefs.contains("edit:" + entry.path) &&
            !prefs.contains("edit:Shaders/Simple_bufferA.frag")

    private fun resetPreview() {
        returnToCard = null
        unregisterBack?.invoke()
        unregisterBack = null
        current = null
        sky.running = resumed && menuDepth == 0
        sky.setLayerType(View.LAYER_TYPE_NONE, null)
        status = null
        applyButton = null
        actions = null
    }

    fun gallery(animate: Boolean = true) {
        resetPreview()
        root.removeAllViews()
        val page = col()
        root.addView(page)
        if (animate) page.arrive(12.dp)
        val searchRow =
            row().apply {
                background = bg(surfaceContainerHigh, 28)
                setPadding(16.dp, 0, 8.dp, 0)
            }
        val search =
            field("Поиск по названию или автору", query).apply {
                background = null
                setPadding(0, 0, 0, 0)
                setCompoundDrawables(
                    Glyph(Symbol.SEARCH, onSurfaceVariant).apply { setBounds(0, 0, 24.dp, 24.dp) },
                    null,
                    null,
                    null,
                )
                compoundDrawablePadding = 16.dp
                imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
                setOnEditorActionListener { _, _, _ ->
                    getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                        ?.hideSoftInputFromWindow(windowToken, 0)
                    clearFocus()
                    true
                }
            }
        val clearBtn =
            icon(Symbol.CLOSE, "Очистить поиск", diameter = 40, ink = onSurfaceVariant, fill = Color.TRANSPARENT, size = 20) {
                search.setText("")
            }.apply { visibility = if (query.isNotEmpty()) View.VISIBLE else View.GONE }
        searchRow.add(search, 0, MATCH_PARENT, 1f)
        searchRow.add(clearBtn, 40.dp, 40.dp)
        page.add(
            col().apply {
                setPadding(16.dp, 12.dp, 16.dp, 4.dp)
                add(searchRow, MATCH_PARENT, 56.dp)
            }
        )
        val chips = row().apply { pad(16, 10) }
        val indicator = Selection(this, chips)
        val strip =
            HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                addView(indicator.frame)
            }
        page.add(strip)
        val actionInset = 16.dp
        val actionSize = 56
        val bottomClearance = actionSize.dp + 2 * actionInset
        val grid =
            GridView(this).apply {
                numColumns = maxOf(2, resources.configuration.screenWidthDp / 175)
                horizontalSpacing = 12.dp
                verticalSpacing = 12.dp
                setPadding(16.dp, 4.dp, 16.dp, bottomClearance)
                isVerticalScrollBarEnabled = false
                clipToPadding = false
            }
        val stage: FrameLayout = FrameLayout(this)
        page.add(stage, MATCH_PARENT, 0, 1f)
        stage.addView(grid, MATCH_PARENT, MATCH_PARENT)
        val empty = label("Здесь пока пусто", 15, onSurfaceVariant).apply { gravity = Gravity.CENTER }
        stage.addView(empty, MATCH_PARENT, MATCH_PARENT)
        grid.emptyView = empty
        val thumb = GalleryScroll(this, grid)
        stage.addView(
            thumb,
            FrameLayout.LayoutParams(36.dp, MATCH_PARENT, Gravity.END).apply {
                bottomMargin = bottomClearance
            },
        )
        grid.setOnScrollListener(
            object : AbsListView.OnScrollListener {
                override fun onScrollStateChanged(v: AbsListView, state: Int) {}

                override fun onScroll(v: AbsListView, first: Int, count: Int, total: Int) {
                    thumb.invalidate()
                }
            }
        )
        // Material 3 rounded-square (16dp) Floating Action Buttons.
        fun fab(symbol: Symbol, desc: String, fill: Int, ink: Int, iconSize: Int, side: Int, click: () -> Unit): ImageButton {
            return ImageButton(this).apply {
                contentDescription = desc
                scaleType = ImageView.ScaleType.FIT_CENTER
                pad((actionSize - iconSize) / 2)
                setImageDrawable(Glyph(symbol, ink))
                elevation = 6.dp.toFloat()
                background =
                    android.graphics.drawable.RippleDrawable(
                        android.content.res.ColorStateList.valueOf((ink and 0x00ffffff) or 0x2e000000),
                        bg(fill, 16),
                        bg(0xffffffff.toInt(), 16),
                    )
                elastic()
                openOnClick(click)
                stage.addView(
                    this,
                    FrameLayout.LayoutParams(actionSize.dp, actionSize.dp, Gravity.BOTTOM or side)
                        .apply { setMargins(actionInset, 0, actionInset, actionInset) },
                )
            }
        }
        fab(Symbol.SETTINGS, "Настройки", surfaceContainerHigh, onSurface, 24, Gravity.START) {
            settings()
        }
        fab(Symbol.ADD, "Импорт", primaryContainer, onPrimaryContainer, 28, Gravity.END) {
            importMenu()
        }

        val catNames =
            mapOf(
                "3D" to "3D Модели",
                "Abstract" to "Абстракция",
                "Raymarching" to "Реймаршинг",
                "Nature" to "Природа",
                "Noise" to "Шум",
                "Space" to "Космос",
                "Fractal" to "Фракталы",
                "Window Reactive" to "Окна",
                "Retro" to "Ретро",
                "Geometric" to "Геометрия",
            )
        val categories =
            listOf("Все") +
                (if (items.any { it.path.isScene() }) listOf("3D") else emptyList()) +
                listOf("★ Избранное", "Плейлист", "Мои", "Аудио", "Буферы") +
                catNames.keys.filter { it != "3D" }
        if (category !in categories) category = "Все"
        class Tile {
            val card = glassCard()
            val cover = FrameLayout(this@MainActivity)
            val image =
                ImageView(this@MainActivity).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
            val star = icon(Symbol.STAR, "В избранное", 48, fill = Color.TRANSPARENT, size = 22) {}
            val badge = label("", 11, white, true)
            val title = label("", 15, white, true)
            val author = label("", 12, muted)

            init {
                card.tag = this
                card.elastic()
                cover.addView(image, MATCH_PARENT, MATCH_PARENT)
                star.background =
                    android.graphics.drawable.InsetDrawable(
                        bg((surfaceContainerHighest and 0x00ffffff) or 0xcc000000.toInt(), 24),
                        6.dp,
                    )
                star.pad(14)
                cover.addView(
                    star,
                    FrameLayout.LayoutParams(48.dp, 48.dp, Gravity.TOP or Gravity.END),
                )
                badge.pad(10, 4)
                cover.addView(
                    badge,
                    FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM).apply {
                        leftMargin = 8.dp
                        bottomMargin = 8.dp
                    },
                )
                card.add(
                    cover,
                    MATCH_PARENT,
                    (grid.columnWidth * .74f).toInt().coerceAtLeast(90.dp),
                )
                val text = col().apply { pad(13, 10) }
                for (line in listOf(title, author)) {
                    line.maxLines = 1
                    line.ellipsize = TextUtils.TruncateAt.END
                    text.add(line, gap = if (line === title) 0 else 3)
                }
                card.add(text)
                card.setOnTouchListener { view, event ->
                    actions?.takeIf { it.anchor === view }?.drag(event)
                    false
                }
            }
        }
        var filtered = listOf<Entry>()
        val adapter =
            object : BaseAdapter() {
                override fun getCount() = filtered.size

                override fun getItem(i: Int) = filtered[i]

                override fun getItemId(i: Int) = i.toLong()

                override fun getView(i: Int, old: View?, parent: ViewGroup): View {
                    val entry = getItem(i)
                    val tile = old?.tag as? Tile ?: Tile()
                    val card = tile.card
                    val image = tile.image
                    val height = (grid.columnWidth * .74f).toInt().coerceAtLeast(90.dp)
                    if (tile.cover.layoutParams.height != height)
                        tile.cover.layoutParams.height = height
                    val key =
                        when {
                            ripple(entry) -> "Android/Simple.png"
                            entry.path in
                                listOf(
                                    "Shaders/Crazy_Waves.frag",
                                    "Shaders/mouse3.frag",
                                    "Shaders/Satellite_Eye.frag",
                                ) && cfg.optBoolean(entry.path + ":adapt", true) ->
                                "Android/" +
                                    entry.path.substringAfterLast('/').removeSuffix(".frag") +
                                    ".png"
                            else -> entry.thumb
                        }
                    if (image.tag != key) {
                        image.tag = key
                        val hit = cache.get(key)
                        image.setImageBitmap(hit)
                        if (key.isBlank()) image.setImageResource(R.drawable.icon)
                        else if (hit == null)
                            executor.execute {
                                val bitmap =
                                    cache.get(key)
                                        ?: runCatching {
                                                openResource(key).use {
                                                    BitmapFactory.decodeStream(it)
                                                }
                                            }
                                            .getOrNull()
                                            ?.also { cache.put(key, it) }
                                runOnUiThread {
                                    if (image.tag == key) {
                                        if (bitmap == null) image.setImageResource(R.drawable.icon)
                                        else image.setImageBitmap(bitmap)
                                    }
                                }
                            }
                    }
                    val fav = entry.path in favorites
                    fun favorite() {
                        toggleFavorite(entry)
                        if (category == "★ Избранное") gallery() else notifyDataSetChanged()
                    }
                    tile.star.contentDescription =
                        if (fav) "Убрать из избранного" else "В избранное"
                    tile.star.setImageDrawable(Glyph(Symbol.STAR, if (fav) mint else white, fav))
                    tile.star.setOnClickListener { favorite() }
                    val isActive = entry.path == prefs.getString("active", "")
                    val badge =
                        when {
                            isActive -> "Выбрано"
                            entry.path.isScene() -> "3D"
                            entry.audio -> "Аудио"
                            entry.buffers -> "Буферы"
                            else -> ""
                        }
                    tile.badge.text = badge
                    tile.badge.setTextColor(if (isActive) onPrimaryContainer else onSurface)
                    tile.badge.background =
                        bg(
                            if (isActive) primaryContainer
                            else (surfaceContainerHighest and 0x00ffffff) or 0xe6000000.toInt(),
                            8,
                        )
                    tile.badge.visibility = if (badge.isBlank()) View.GONE else View.VISIBLE
                    tile.title.text = entry.name
                    tile.author.text =
                        if (ripple(entry)) "Рябь · замена"
                        else entry.author.ifBlank { catNames[entry.category] ?: entry.category }
                    card.setOnLongClickListener {
                        grid.requestDisallowInterceptTouchEvent(true)
                        val fan = openActions(card)
                        val inList = entry.path in playlist
                        fan.add(
                            icon(
                                Symbol.STAR,
                                tile.star.contentDescription.toString(),
                                52,
                                if (fav) mint else white,
                                0xff283749.toInt(),
                            ) {}
                        ) {
                            favorite()
                        }
                        fan.add(icon(Symbol.PLAY, "Открыть", 52, 0xff09241e.toInt(), mint) {}) {
                            card.performClick()
                        }
                        fan.add(
                            icon(
                                if (inList) Symbol.CLOSE else Symbol.ADD,
                                if (inList) "Убрать из плейлиста" else "В плейлист",
                                52,
                                white,
                                0xff283749.toInt(),
                            ) {}
                        ) {
                            togglePlaylist(entry)
                            if (category == "Плейлист") gallery()
                        }
                        true
                    }
                    card.setOnClickListener {
                        getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                            ?.hideSoftInputFromWindow(search.windowToken, 0)
                        scrollOffset =
                            (grid.getChildAt(0)?.top ?: grid.paddingTop) - grid.paddingTop
                        position = grid.firstVisiblePosition
                        browsing = filtered
                        preview(entry, card.screenBox())
                    }
                    return card
                }
            }
        grid.adapter = adapter
        fun filter() {
            val fav = favorites
            val list = playlist
            filtered =
                items.filter { e ->
                    (query.isBlank() ||
                        e.name.contains(query, true) ||
                        e.author.contains(query, true)) &&
                        when (category) {
                            "Все" -> true
                            "★ Избранное" -> e.path in fav
                            "Плейлист" -> e.path in list
                            "Мои" -> e.category == "Мои" || e.path.isScene()
                            "Аудио" -> e.audio
                            "Буферы" -> e.buffers
                            else -> e.category == category
                        }
                }
            if (category == "Плейлист") filtered = filtered.sortedBy { list.indexOf(it.path) }
            adapter.notifyDataSetChanged()
            // GridView ignores AbsListView.setSelectionFromTop before its
            // first layout. Restore the row once columns have been measured.
            val index = position.coerceIn(0, (filtered.size - 1).coerceAtLeast(0))
            val offset = scrollOffset
            grid.post {
                grid.setSelection(index)
                if (index > 0 || offset != 0) {
                    grid.viewTreeObserver.addOnPreDrawListener(
                        object : ViewTreeObserver.OnPreDrawListener {
                            override fun onPreDraw(): Boolean {
                                grid.viewTreeObserver.removeOnPreDrawListener(this)
                                val target = grid.getChildAt(index - grid.firstVisiblePosition)
                                if (target != null)
                                    grid.scrollListBy(target.top - grid.paddingTop - offset)
                                return true
                            }
                        }
                    )
                }
            }
        }
        fun categoriesView() {
            chips.removeAllViews()
            categories.forEach { c ->
                chips.add(
                    button(catNames[c] ?: c.removePrefix("★ "), c == category) {
                            if (category == c) return@button
                            val active = chips.getChildAt(categories.indexOf(c))
                            indicator.select(categories.indexOf(c))
                            strip.smoothScrollTo((active.left + active.right - strip.width) / 2, 0)
                            category = c
                            scrollOffset = 0
                            position = 0
                            filter()
                            grid.animate().cancel()
                            grid.translationY = 12.dp.toFloat()
                            grid.alpha = 0.85f
                            grid
                                .animate()
                                .translationY(0f)
                                .alpha(1f)
                                .setDuration(300)
                                .setInterpolator(m3EmphasizedDecel)
                                .start()
                        }
                        .apply {
                            minHeight = 32.dp
                            textSize = 14f
                            pad(16, 6)
                        },
                    WRAP_CONTENT,
                    gap = if (chips.childCount == 0) 0 else 8,
                )
            }
        }
        categoriesView()
        indicator.select(categories.indexOf(category))
        filter()
        strip.post {
            strip.scrollTo(
                (chips.getChildAt(categories.indexOf(category).coerceAtLeast(0))?.left ?: 0) -
                    18.dp,
                0,
            )
        }
        search.addTextChangedListener(
            object : TextWatcher {
                override fun beforeTextChanged(
                    s: CharSequence?,
                    start: Int,
                    count: Int,
                    after: Int,
                ) {}

                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    query = s.toString().trim()
                    clearBtn.visibility = if (query.isNotEmpty()) View.VISIBLE else View.GONE
                    scrollOffset = 0
                    position = 0
                    filter()
                }

                override fun afterTextChanged(s: Editable?) {}
            }
        )
    }

    fun toggleFavorite(e: Entry) {
        val f = favorites
        prefs.edit().putStringSet("favorites", if (e.path in f) f - e.path else f + e.path).apply()
    }

    fun play() {
        val s = surface ?: return
        val e = current ?: return
        if (resumed && !paused && s.isValid) {
            applyButton?.isEnabled = false
            status?.text = "Загрузка • " + e.name
            status?.visibility = View.VISIBLE
            player.start(s, e.path, cfg)
        }
    }

    fun preview(entry: Entry, origin: Rect? = null) {
        enableBack()
        actions = null
        returnToCard = null
        val backdrop =
            if (
                origin != null &&
                    current == null &&
                    android.animation.ValueAnimator.areAnimatorsEnabled()
            )
                root.getChildAt(0)
            else null
        if (backdrop == null) root.removeAllViews()
        current = entry
        sky.running = false
        // The aurora is static behind the live preview. Retain one rendered
        // frame rather than evaluating its fragment shader at video rate.
        sky.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        paused = false
        val page = col().apply { setBackgroundColor(surfaceBg) }
        root.addView(page)
        val header =
            row().apply {
                setBackgroundColor(surfaceBg)
                pad(8, 8)
                minimumHeight = 64.dp
            }
        header.add(icon(Symbol.BACK, "Назад", fill = Color.TRANSPARENT, ink = onSurface) { backToGallery() }, 48.dp, 48.dp)
        val title = col()
        title.add(
            label(entry.name, 20, onSurface, true).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
        )
        val subtitle =
            when (entry.path) {
                "Shaders/Simple.frag" ->
                    if (ripple(entry)) "Рябь · альтернативный Buffer A" else "fish · вход iChannel0"
                "Shaders/mouse3.frag",
                "Shaders/Satellite_Eye.frag" -> "См. настройки текстур"
                else -> entry.author.ifBlank { entry.category }
            }
        title.add(label(subtitle, 12, onSurfaceVariant).apply { maxLines = 2 })
        header.add(title, 0, WRAP_CONTENT, 1f, 8)
        val star = icon(Symbol.STAR, "Избранное", fill = Color.TRANSPARENT) {}
        fun updateStar() {
            val fav = entry.path in favorites
            star.contentDescription = if (fav) "Убрать из избранного" else "В избранное"
            star.setImageDrawable(Glyph(Symbol.STAR, if (fav) primary else onSurfaceVariant, fav))
        }
        updateStar()
        star.setOnClickListener {
            toggleFavorite(entry)
            updateStar()
        }
        header.add(star, 48.dp, 48.dp)
        page.add(header)
        page.add(View(this).apply { setBackgroundColor(outlineVariant) }, MATCH_PARENT, 1.dp)
        val stage = FrameLayout(this)
        val cover =
            if (backdrop != null)
                cache.get(entry.thumb)?.let { image ->
                    ImageView(this).apply {
                        setImageBitmap(image)
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    }
                }
            else null
        val view =
            object : TextureView(this) {
                override fun onTouchEvent(event: MotionEvent): Boolean {
                    player.touch(event, width, height)
                    if (event.actionMasked == MotionEvent.ACTION_UP) performClick()
                    return true
                }

                override fun performClick(): Boolean = super.performClick()
            }
        view.surfaceTextureListener =
            object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(t: SurfaceTexture, w: Int, h: Int) {
                    surface = Surface(t)
                    play()
                }

                override fun onSurfaceTextureSizeChanged(t: SurfaceTexture, w: Int, h: Int) {
                    if (entry.path.isScene()) player.resizePreview(w, h) else play()
                }

                private var firstFrame = true

                override fun onSurfaceTextureUpdated(t: SurfaceTexture) {
                    if (!firstFrame) return
                    firstFrame = false
                    cover
                        ?.animate()
                        ?.alpha(0f)
                        ?.setDuration(170)
                        ?.withEndAction {
                            cover.setImageDrawable(null)
                            cover.visibility = View.GONE
                        }
                        ?.start()
                }

                override fun onSurfaceTextureDestroyed(t: SurfaceTexture): Boolean {
                    player.pause(retain = current != null)
                    surface?.release()
                    surface = null
                    return true
                }
            }
        if (cover == null) stage.addView(view)
        else
            stage.addView(
                FrameLayout(this).apply {
                    addView(view)
                    addView(cover)
                }
            )
        val stats =
            label("Компиляция…", 12, onSurface, true).apply {
                pad(12, 6)
                background = bg((surfaceContainerHigh and 0x00ffffff) or 0xe0000000.toInt(), 16, outlineVariant, 1)
                maxLines = 12
            }
        status = stats
        stage.addView(
            stats,
            FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
                leftMargin = 12.dp
                topMargin = 12.dp
            },
        )
        transport(
            stage,
            {
                paused = !paused
                if (paused) player.pause(retain = true) else play()
                paused
            },
        ) { direction ->
            val list = browsing.takeIf { entry in it && it.size > 1 } ?: items
            if (list.size > 1)
                preview(list[(list.indexOf(entry) + direction + list.size) % list.size])
        }
        if (entry.path.isScene()) {
            player.previewLockOverride = false
            val modeBtn =
                button("⌂ Главный") {}
                    .apply {
                        textSize = 13f
                        minHeight = 40.dp
                        pad(16, 6)
                        elevation = 3.dp.toFloat()
                        background =
                            android.graphics.drawable.RippleDrawable(
                                android.content.res.ColorStateList.valueOf(rippleColor),
                                bg((surfaceContainerHigh and 0x00ffffff) or 0xeb000000.toInt(), 20, outlineVariant, 1),
                                bg(0xffffffff.toInt(), 20),
                            )
                        setTextColor(onSurface)
                    }
            modeBtn.setOnClickListener {
                val nextLock = !(player.previewLockOverride ?: false)
                player.previewLockOverride = nextLock
                modeBtn.text = if (nextLock) "🔒 Блокировка" else "⌂ Главный"
                modeBtn.setTextColor(if (nextLock) onPrimaryContainer else onSurface)
                modeBtn.background =
                    android.graphics.drawable.RippleDrawable(
                        android.content.res.ColorStateList.valueOf(rippleColor),
                        bg(
                            if (nextLock) primaryContainer
                            else (surfaceContainerHigh and 0x00ffffff) or 0xeb000000.toInt(),
                            20,
                            if (nextLock) Color.TRANSPARENT else outlineVariant,
                            if (nextLock) 0 else 1,
                        ),
                        bg(0xffffffff.toInt(), 20),
                    )
            }
            stage.addView(
                modeBtn,
                FrameLayout.LayoutParams(
                        WRAP_CONTENT,
                        WRAP_CONTENT,
                        Gravity.START or Gravity.BOTTOM,
                    )
                    .apply {
                        leftMargin = 16.dp
                        bottomMargin = 48.dp
                    },
            )
        } else {
            player.previewLockOverride = null
        }
        fun moveControls(lift: Float, duration: Long) {
            for (i in 2 until stage.childCount) {
                val control = stage.getChildAt(i)
                control.animate().cancel()
                if (duration == 0L) control.translationY = -lift
                else
                    control
                        .animate()
                        .translationY(-lift)
                        .setDuration(duration)
                        .setInterpolator(containerEase)
                        .start()
            }
        }
        val tweaksDrawer =
            buildTweaksPanel(entry, ::moveControls) {
                if (entry.path.isScene()) player.updateOptions(cfg) else play()
            }
        val tweaksHolder = FrameLayout(this)
        tweaksHolder.addView(tweaksDrawer, MATCH_PARENT, WRAP_CONTENT)
        // Reserve just the collapsed sheet header height so EGL never resizes during expand/collapse.
        val viewport =
            object : FrameLayout(this) {
                override fun onMeasure(widthSpec: Int, heightSpec: Int) {
                    val panel = tweaksHolder.getChildAt(0) as LinearLayout
                    val stageParams = stage.layoutParams as FrameLayout.LayoutParams
                    stageParams.bottomMargin =
                        if (panel.visibility == View.GONE) 0
                        else {
                            val heading = panel.getChildAt(0)
                            heading.measure(
                                MeasureSpec.makeMeasureSpec(
                                    MeasureSpec.getSize(widthSpec).coerceAtLeast(0),
                                    MeasureSpec.EXACTLY,
                                ),
                                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
                            )
                            (heading.measuredHeight - 28.dp).coerceAtLeast(0)
                        }
                    super.onMeasure(widthSpec, heightSpec)
                }
            }
        viewport.addView(stage, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        viewport.addView(
            tweaksHolder,
            FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM),
        )
        page.add(viewport, MATCH_PARENT, 0, 1f)
        val controls =
            col().apply {
                setBackgroundColor(surfaceContainerLow)
                setPadding(16.dp, 12.dp, 16.dp, 14.dp)
            }
        page.add(View(this).apply { setBackgroundColor(outlineVariant) }, MATCH_PARENT, 1.dp)
        val tools = row()
        tools.add(
            button("Настройки") { settings() }.apply { minHeight = 42.dp; pad(16, 8) },
            0,
            WRAP_CONTENT,
            1f,
        )
        if (entry.path.isScene())
            tools.add(
                outlinedButton("Сцена") {
                        sceneSettings {
                            tweaksHolder.removeAllViews()
                            tweaksHolder.addView(
                                buildTweaksPanel(entry, ::moveControls) { player.updateOptions(cfg) },
                                MATCH_PARENT,
                                WRAP_CONTENT,
                            )
                        }
                    }
                    .apply { minHeight = 42.dp; pad(16, 8) },
                WRAP_CONTENT,
                gap = 8,
            )
        else
            tools.add(
                outlinedButton("Код") { editCode(entry) }.apply { minHeight = 42.dp; pad(16, 8) },
                WRAP_CONTENT,
                gap = 8,
            )
        tools.add(
            outlinedButton("Ещё") { more(entry) }.apply { minHeight = 42.dp; pad(16, 8) },
            WRAP_CONTENT,
            gap = 8,
        )
        controls.add(tools)
        val apply =
            button("Установить обои", true) {
                prefs
                    .edit()
                    .putString("active", entry.path)
                    .putLong("apply", System.nanoTime())
                    .apply()
                val component = ComponentName(this, Wallpaper::class.java)
                val intent =
                    Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                        .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, component)
                runCatching { startActivity(intent) }
                    .recoverCatching {
                        startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
                    }
                    .onFailure { toast("Откройте живые обои в настройках Android") }
            }
        applyButton = apply
        apply.isEnabled = false
        controls.add(apply, MATCH_PARENT, 48.dp, gap = 10)
        controls.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        header.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        page.add(controls)
        if (backdrop != null && origin != null) {
            backdrop.importantForAccessibility =
                View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            page.isClickable = true
            val beforeFavorites = favorites
            val beforeList = playlist
            val beforeActive = prefs.getString("active", "")
            val transition =
                ContainerMotion(page, origin, 0f, backdrop = backdrop) {
                    backdrop.visibility = View.INVISIBLE
                }
            transition.open()
            returnToCard = {
                backdrop.visibility = View.VISIBLE
                transition.close {
                    if (page.parent === root) {
                        if (
                            beforeFavorites != favorites ||
                                beforeList != playlist ||
                                beforeActive != prefs.getString("active", "")
                        )
                            gallery(animate = false)
                        else {
                            resetPreview()
                            backdrop.alpha = 1f
                            backdrop.importantForAccessibility =
                                View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                            root.removeView(page)
                        }
                    }
                }
            }
        } else {
            header.arrive(-16.dp)
            tools.arrive(20.dp, 32)
            apply.arrive(24.dp, 64)
        }
    }

    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        if (result == RESULT_OK && data != null) receive(request, data)
    }

    override fun onRequestPermissionsResult(
        request: Int,
        permissions: Array<out String>,
        results: IntArray,
    ) {
        super.onRequestPermissionsResult(request, permissions, results)
        if (request == 90) {
            if (results.firstOrNull() != PackageManager.PERMISSION_GRANTED) {
                cfg.put("audio", false)
                saveOptions()
                toast("Аудиореакция отключена")
            } else play()
        }
    }
}
