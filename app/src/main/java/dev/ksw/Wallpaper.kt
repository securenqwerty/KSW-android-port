package dev.ksw

import android.content.*
import android.os.*
import android.service.wallpaper.WallpaperService
import android.view.*

class Wallpaper : WallpaperService() {
    override fun onCreateEngine() = Live()

    inner class Live : Engine(), SharedPreferences.OnSharedPreferenceChangeListener {
        private val main = Handler(Looper.getMainLooper())
        private val player =
            Player(this@Wallpaper) { if (it.startsWith("Ошибка")) android.util.Log.e("KSW", it) }
        private var ready = false
        private var shown = false
        private var selected = prefs.getString("active", DEFAULT)!!
        private var running: String? = null
        private var next = 0L
        private val rotate = Runnable { refresh() }
        private val screen =
            object : BroadcastReceiver() {
                override fun onReceive(c: Context, i: Intent) {
                    refresh()
                }
            }

        override fun onCreate(holder: SurfaceHolder) {
            super.onCreate(holder)
            setTouchEventsEnabled(true)
            setOffsetNotificationsEnabled(true)
            prefs.registerOnSharedPreferenceChangeListener(this)
            registerReceiver(
                screen,
                IntentFilter().apply {
                    addAction(Intent.ACTION_SCREEN_OFF)
                    addAction(Intent.ACTION_SCREEN_ON)
                },
            )
        }

        private fun refresh() {
            main.removeCallbacks(rotate)
            if (!shown || !ready || !getSystemService(PowerManager::class.java).isInteractive) {
                running = null
                player.pause(retain = true)
                return
            }
            val cfg = options()
            val minutes = cfg.optInt("minutes", 0)
            if (minutes > 0) {
                val now = SystemClock.elapsedRealtime()
                if (next in 1..now) {
                    val list =
                        when (cfg.optInt("source", 0)) {
                            1 -> prefs.getStringSet("favorites", emptySet())!!.sorted()
                            2 -> library().map { it.path }
                            else ->
                                org.json.JSONArray(prefs.getString("playlist", "[]")).let { a ->
                                    List(a.length()) { a.getString(it) }
                                }
                        }
                    if (list.isNotEmpty())
                        selected =
                            if (cfg.optBoolean("shuffle"))
                                list.filterNot { it == selected }.randomOrNull() ?: list.first()
                            else list[(list.indexOf(selected) + 1) % list.size]
                }
                if (next <= now) next = now + minutes * 60000L
                main.postDelayed(rotate, next - now)
            }
            if (selected.isCharacter() && !modelFolder(selected).isDirectory) selected = DEFAULT
            if (selected == PHEONY_PATH && !hasScene) selected = DEFAULT
            val key =
                if (selected.isScene())
                    "$selected\nMODEL${sceneVersion}\n${cfg.optBoolean("metrics")}"
                else selected + "\n" + cfg + "\n" + prefs.getLong("revision", 0)
            if (running != key) {
                running = key
                player.start(surfaceHolder.surface, selected, cfg)
            } else if (selected.isScene()) {
                player.updateOptions(cfg)
            }
        }

        override fun onSharedPreferenceChanged(p: SharedPreferences, key: String?) {
            if (key in listOf("active", "options", "revision", "apply")) {
                selected = prefs.getString("active", DEFAULT)!!
                next = 0
                main.removeCallbacks(rotate)
                main.post(rotate)
            }
        }

        override fun onSurfaceChanged(h: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(h, format, width, height)
            if (running != null) player.pause(retain = true)
            running = null
            ready = true
            refresh()
        }

        override fun onSurfaceDestroyed(h: SurfaceHolder) {
            ready = false
            refresh()
            super.onSurfaceDestroyed(h)
        }

        override fun onVisibilityChanged(visible: Boolean) {
            shown = visible
            refresh()
        }

        override fun onOffsetsChanged(x: Float, y: Float, dx: Float, dy: Float, px: Int, py: Int) =
            player.offsets(x, y, dx)

        override fun onTouchEvent(e: MotionEvent) =
            player.touch(e, surfaceHolder.surfaceFrame.width(), surfaceHolder.surfaceFrame.height())

        override fun onDestroy() {
            main.removeCallbacksAndMessages(null)
            unregisterReceiver(screen)
            prefs.unregisterOnSharedPreferenceChangeListener(this)
            player.close()
            super.onDestroy()
        }
    }
}
