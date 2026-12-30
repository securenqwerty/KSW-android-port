package dev.ksw

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

// One immutable snapshot shared by preview and wallpaper. No periodic wakeups.
internal object DeviceStats {
    val uniform = Regex("""\b(iThermal|iBattery|iSystem)\b""")
    private val executor = Executors.newSingleThreadExecutor()
    private val next = AtomicLong()
    private fun empty() = floatArrayOf(-273f,-273f,-273f,-1f, -1f,-273f,-1f,0f, -1f,-1f,-1f,-1f)
    @Volatile private var sample = empty()

    fun copy(ctx: Context, frame: FloatArray) {
        sample.copyInto(frame, 26)
        val now = SystemClock.elapsedRealtime()
        val deadline = next.get()
        if (now < deadline || !next.compareAndSet(deadline, Long.MAX_VALUE)) return
        val app = ctx.applicationContext
        executor.execute {
            try {
                sample = read(app)
            } finally {
                next.set(SystemClock.elapsedRealtime() + 2000)
            }
        }
    }

    // Android normally hides thermal zones. Never infer CPU temperature from an unnamed zone.
    private val zones by lazy {
        val types = Regex("""^(cpu|gpu|skin)(?:[0-9_-].*|$)""")
        File("/sys/class/thermal").listFiles().orEmpty().mapNotNull { dir ->
            if (!dir.name.startsWith("thermal_zone")) return@mapNotNull null
            val type = runCatching { File(dir,"type").readText().trim().lowercase() }.getOrNull()
                ?: return@mapNotNull null
            val kind = types.matchEntire(type)?.groupValues?.get(1) ?: return@mapNotNull null
            if ("limit" in type || "trip" in type) return@mapNotNull null
            File(dir,"temp") to listOf("cpu","gpu","skin").indexOf(kind)
        }
    }

    private fun read(ctx: Context): FloatArray {
        val a = empty()
        runCatching {
            for ((file, i) in zones) {
                val raw = runCatching { file.readText().trim().toFloat() }.getOrNull() ?: continue
                val c = if (kotlin.math.abs(raw) >= 1000) raw / 1000f else raw
                if (c in -40f..150f) a[i] = maxOf(a[i], c)
            }
        }
        runCatching {
            val pm = ctx.getSystemService(PowerManager::class.java)!!
            a[11] = if (pm.isPowerSaveMode) 1f else 0f
            if (Build.VERSION.SDK_INT >= 29) a[3] = pm.currentThermalStatus.toFloat()
        }
        runCatching {
            val b = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return@runCatching
            val level = b.getIntExtra(BatteryManager.EXTRA_LEVEL,-1)
            val scale = b.getIntExtra(BatteryManager.EXTRA_SCALE,0)
            if (scale > 0 && level in 0..scale) a[4] = level.toFloat()/scale
            val t = b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
            if (t in -500..1200) a[5] = t / 10f
            val mv = b.getIntExtra(BatteryManager.EXTRA_VOLTAGE,0)
            if (mv > 0) a[6] = mv / 1000f
            a[7] = b.getIntExtra(BatteryManager.EXTRA_PLUGGED,0).toFloat()
        }
        runCatching {
            val ua = ctx.getSystemService(BatteryManager::class.java)!!
                .getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
            if (ua in -30000000..30000000) a[8] = kotlin.math.abs(ua / 1000000f)
        }
        runCatching {
            val info = ActivityManager.MemoryInfo()
            ctx.getSystemService(ActivityManager::class.java)!!.getMemoryInfo(info)
            a[9] = info.availMem / 1073741824f
            a[10] = info.totalMem / 1073741824f
        }
        return a
    }
}
