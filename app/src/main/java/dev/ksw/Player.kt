package dev.ksw

import android.app.KeyguardManager
import android.content.Context
import android.graphics.Bitmap
import android.hardware.*
import android.media.audiofx.Visualizer
import android.os.*
import android.view.*
import kotlin.math.*
import org.json.JSONObject

object Native {
    init {
        System.loadLibrary("ksw")
    }

    external fun start(
        surface: Surface,
        code: Array<String>,
        routes: IntArray,
        images: Array<Bitmap?>,
        scale: Float,
        limit: Int,
        hdr: Boolean,
        metrics: Boolean,
    ): Long

    external fun frame(handle: Long, data: FloatArray, audio: ByteArray): Boolean

    external fun attach(handle: Long, surface: Surface): Boolean

    external fun detach(handle: Long)

    external fun stop(handle: Long)

    external fun checkCharacter(data: java.nio.ByteBuffer, images: Int, clips: Int): Boolean

    external fun startModel(
        surface: Surface,
        model: java.nio.ByteBuffer,
        images: Array<Bitmap?>,
        metrics: Boolean,
    ): Long

    external fun resizeModel(handle: Long, width: Int, height: Int)

    external fun sequence(handle: Long, locked: Boolean, ids: IntArray, repeatFrom: Int)

    external fun sceneProgram(
        handle: Long,
        source: String,
        routes: IntArray,
        settleClips: IntArray?,
    )

    external fun frameModel(
        handle: Long,
        data: FloatArray,
        params: FloatArray,
        animation: Int,
    ): Boolean

    external fun modelOrbit(handle: Long, yawDeg: Float, pitchDeg: Float)
}

// Each preview or wallpaper engine owns its render thread and EGL context.
class Player(private val ctx: Context, private val report: (String) -> Unit) : SensorEventListener {
    private val thread = HandlerThread("KSW").apply { start() }
    private val worker = Handler(thread.looper)
    private val sensors = ctx.getSystemService(SensorManager::class.java)!!
    private val lock = ctx.getSystemService(KeyguardManager::class.java)!!
    private val input =
        FloatArray(38).apply {
            this[2] = .5f
            this[3] = .5f
            this[17] = .5f
            this[19] = 1f
            this[24] = .25f
            this[25] = .75f
        }
    private var needsStats = false
    private val frameInput = FloatArray(input.size)
    private var draggingWindow = false
    private var grabX = 0f
    private var grabY = 0f
    private var handle = 0L
    private var visualizer: Visualizer? = null
    private val audio = ByteArray(1024)
    private val fft = ByteArray(1024)
    private val wave = ByteArray(1024)
    private var stamp = 0L
    private var frames = 0
    private var locked = false
    private var lastReportPending = true
    private var graph = ""
    private var warning = ""
    private var settings = JSONObject()
    @Volatile private var generation = 0
    private var observer: android.database.ContentObserver? = null

    private fun watch(surface: Surface, path: String, cfg: JSONObject, ticket: Int) {
        val uri =
            ctx.prefs.getString("watch:$path", null)?.let { android.net.Uri.parse(it) } ?: return
        fun reload() {
            if (generation != ticket) return
            val text =
                runCatching { String(ctx.contentResolver.openInputStream(uri)!!.limited()) }
                    .getOrNull() ?: return
            if ("mainImage" in text && text != ctx.prefs.getString("edit:$path", null)) {
                ctx.prefs.edit().putString("edit:$path", text).apply()
            }
        }
        reload()
        val listener =
            object : android.database.ContentObserver(worker) {
                override fun onChange(selfChange: Boolean) {
                    if (ticket == generation) start(surface, path, cfg)
                }
            }
        runCatching {
            ctx.contentResolver.registerContentObserver(uri, false, listener)
            observer = listener
        }
    }

    private var sessionKey = ""
    private var needsSensors = false
    private var needsAudio = false
    private var attached = false
    private var isModel = false
    private var sceneScript = SceneScript("", "")
    private var flightEndNs = 0L
    private var renderedLock: Boolean? = null
    private var modelParams = FloatArray(40)
    private var modelPrefix = "pheony:"
    private var clips = emptyList<String>()
    private val animationPlayer = ScenePlayback()
    @Volatile
    var previewLockOverride: Boolean? = null
        set(value) {
            field = value
            worker.post { if (isModel && attached && settings.optBoolean("still")) restartClock() }
        }

    private val clock = FrameClock()
    private var vsync: Choreographer? = null
    private val frameCallback =
        Choreographer.FrameCallback { timestamp ->
            if (attached && handle != 0L) {
                val fps = settings.optInt("fps", 30).coerceIn(1, 120)
                val rate = if (isModel && timestamp < flightEndNs) max(60, fps) else fps
                val step = clock.advance(timestamp, rate)
                if (step == 0L) scheduleFrame() else tick(timestamp, step / 1_000_000_000f)
            }
        }

    private fun scheduleFrame() {
        val clock = vsync ?: Choreographer.getInstance().also { vsync = it }
        clock.postFrameCallback(frameCallback)
    }

    private fun restartClock() {
        vsync?.removeFrameCallback(frameCallback)
        clock.reset()
        scheduleFrame()
    }

    private var orbitYaw = 0f
    private var orbitPitch = 0f
    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var touchingModel = false

    fun resizePreview(width: Int, height: Int) {
        val ticket = generation
        worker.post {
            if (generation == ticket && isModel && attached && handle != 0L) {
                Native.resizeModel(handle, width, height)
                if (settings.optBoolean("still")) restartClock()
            }
        }
    }

    fun updateOptions(options: JSONObject) {
        val cfg = JSONObject(options.toString())
        worker.post {
            val wasStill = settings.optBoolean("still")
            settings = cfg
            if (isModel) {
                applyModelCfg(cfg)
                if (handle != 0L) updateSequences(cfg)
                if (attached && (wasStill || cfg.optBoolean("still"))) restartClock()
            }
        }
    }

    private fun applyModelCfg(cfg: JSONObject) {
        val merged = sceneScript.defaults(cfg)
        modelParams = SceneConfig.buildParams(merged, modelPrefix) + sceneScript.values(merged)
        animationPlayer.configure(merged, clips, modelPrefix)
    }

    private fun updateSequences(cfg: JSONObject) {
        if (!sceneScript.supportsSequence) return
        val merged = sceneScript.defaults(cfg)
        for (locked in listOf(false, true)) {
            val key = modelPrefix + if (locked) "lock" else "home"
            val list = merged.optJSONArray(key + "Steps")
            val ids =
                if (list != null && merged.optBoolean(key + "Sequence"))
                    (0 until minOf(64, list.length()))
                        .map { clips.indexOf(list.optString(it)) }
                        .filter { it >= 0 }
                        .toIntArray()
                else intArrayOf()
            val from = merged.optInt(key + "LoopFrom", -1).takeIf { it in ids.indices } ?: -1
            Native.sequence(handle, locked, ids, from)
        }
    }

    private fun suspendInputs() {
        observer?.let { ctx.contentResolver.unregisterContentObserver(it) }
        observer = null
        vsync?.removeFrameCallback(frameCallback)
        sensors.unregisterListener(this)
        visualizer?.release()
        visualizer = null
    }

    private fun release() {
        suspendInputs()
        if (handle != 0L) Native.stop(handle)
        attached = false
        sessionKey = ""
        handle = 0
    }

    @Synchronized
    fun pause(retain: Boolean = false) {
        generation++
        worker.post {
            if (retain && settings.optBoolean("keepState", true) && handle != 0L) {
                suspendInputs()
                if (attached) Native.detach(handle)
                attached = false
            } else release()
        }
    }

    fun close() {
        pause()
        thread.quitSafely()
    }

    @Synchronized
    fun start(surface: Surface, path: String, options: JSONObject) {
        val ticket = ++generation
        val cfg = JSONObject(options.toString())
        worker.post {
            if (ticket != generation || !surface.isValid) return@post
            try {
                val started = SystemClock.uptimeMillis()
                val wantModel = path.isScene()
                val key =
                    if (wantModel) "$path\nMODEL${ctx.sceneVersion}\n${cfg.optBoolean("metrics")}"
                    else path + "\n" + cfg + "\n" + ctx.prefs.getLong("revision", 0)
                val linked = !wantModel && ctx.prefs.contains("watch:$path")
                val resume = !linked && handle != 0L && key == sessionKey && !attached
                val reattached = if (resume && !attached) Native.attach(handle, surface) else resume
                settings = cfg
                graph = ""
                if (wantModel) {
                    modelPrefix = path.scenePrefix()
                    sceneScript = SceneScript(ctx.source(path)[4], modelPrefix)
                    clips = ctx.modelClips(path)
                    applyModelCfg(cfg)
                }
                if (!reattached) {
                    release()
                    isModel = wantModel
                    if (wantModel) {
                        needsStats = sceneScript.scripted && DeviceStats.uniform.containsMatchIn(sceneScript.program())
                        needsSensors = true
                        needsAudio = false
                        val opts =
                            android.graphics.BitmapFactory.Options().apply {
                                inPremultiplied = false
                                inPreferredConfig = Bitmap.Config.ARGB_8888
                            }
                        val folder = ctx.modelFolder(path)
                        val images =
                            ctx.modelTextures(path)
                                .map { name ->
                                    requireNotNull(
                                        android.graphics.BitmapFactory.decodeFile(
                                            folder.resolve(name).path,
                                            opts,
                                        )
                                    )
                                }
                                .toTypedArray<Bitmap?>()
                        handle =
                            try {
                                Native.startModel(
                                    surface,
                                    folder
                                        .resolve(
                                            if (path.isCharacter()) "model.kswm"
                                            else "Models/pheony.kswm"
                                        )
                                        .mapModel(),
                                    images,
                                    cfg.optBoolean("metrics"),
                                )
                            } finally {
                                images.forEach { it?.recycle() }
                            }
                        if (sceneScript.scripted)
                            Native.sceneProgram(
                                handle,
                                sceneScript.program(),
                                sceneScript.routes(clips),
                                sceneScript.settleClips(clips),
                            )
                        renderedLock = null
                        flightEndNs = 0
                        warning = ""
                        sessionKey = key
                    } else {
                        watch(surface, path, cfg, ticket)
                        val shader = Shader(ctx, path, cfg)
                        needsSensors =
                            cfg.optBoolean("tilt") ||
                                shader.code.any { it.contains(Regex("iGyro|iAccel|iOrientation")) }
                        needsStats = shader.code.any { DeviceStats.uniform.containsMatchIn(it) }
                        needsAudio = 20 in shader.routes
                        val images = Array(4) { shader.image(it) }
                        handle =
                            Native.start(
                                surface,
                                shader.code,
                                shader.routes,
                                images,
                                cfg.optInt("scale", 50).coerceIn(10, 100) / 100f,
                                shader.limit,
                                cfg.optBoolean("hdr"),
                                cfg.optBoolean("metrics"),
                            )
                        warning =
                            if (
                                images.indices.any {
                                    images[it] == null && shader.textures[it].isNotBlank()
                                }
                            )
                                "Текстура недоступна"
                            else ""
                        sessionKey = key
                    }
                }
                if (isModel) updateSequences(cfg)
                attached = true
                android.util.Log.d(
                    "KSW",
                    "Renderer " +
                        (if (reattached) "resumed" else "created") +
                        " in " +
                        (SystemClock.uptimeMillis() - started) +
                        " ms",
                )
                // A queued pause owns detachment. Releasing here would discard
                // feedback during a rapid screen on/off sequence.
                if (ticket != generation) return@post
                draggingWindow = false
                input[4] = 0f
                input[5] = 0f
                input.fill(0f, 6, 15)
                if (needsSensors) {
                    listOf(
                            sensors.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
                                ?: sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR),
                            sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE),
                            sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER),
                        )
                        .filterNotNull()
                        .forEach {
                            sensors.registerListener(
                                this,
                                it,
                                SensorManager.SENSOR_DELAY_GAME,
                                worker,
                            )
                        }
                }
                if (!reattached) {
                    locked = previewLockOverride ?: lock.isKeyguardLocked
                    input[15] = if (locked) 1f else 0f
                    input[16] = if (locked) 0f else 1000f
                }
                input[20] = if (cfg.optBoolean("dither")) 1f else 0f
                input[21] = 44100f
                input[22] = if (cfg.optBoolean("window", true)) 1f else 0f
                audio.fill(0)
                audio.fill(128.toByte(), 512)
                if (needsAudio) {
                    if (cfg.optBoolean("audio"))
                        runCatching {
                                val v = Visualizer(0)
                                visualizer = v
                                check(v.setCaptureSize(1024) == Visualizer.SUCCESS)
                                check(v.setEnabled(true) == Visualizer.SUCCESS)
                                input[21] = v.samplingRate / 1000f
                            }
                            .onFailure {
                                visualizer?.release()
                                visualizer = null
                                warning = "Системное аудио недоступно"
                            }
                    else warning = "Аудио выключено"
                }
                lastReportPending = true
                frames = 0
                stamp = SystemClock.uptimeMillis()
                restartClock()
            } catch (e: Exception) {
                release()
                report("Ошибка • " + e.message)
            }
        }
    }

    private fun sound() {
        val v = visualizer ?: return
        runCatching {
                check(v.getFft(fft) == 0 && v.getWaveForm(wave) == 0)
                val gain = settings.optInt("gain", 100) / 100f
                for (i in 0..511) {
                    val mag =
                        hypot(fft[2 * i].toFloat(), if (i == 0) 0f else fft[2 * i + 1].toFloat())
                    audio[i] = (mag * gain * 4).toInt().coerceIn(0, 255).toByte()
                    audio[512 + i] = wave[2 * i]
                }
            }
            .onFailure {
                v.release()
                visualizer = null
                warning = "Нет доступа к звуку"
            }
    }

    private fun tick(presentationNs: Long, dt: Float) {
        val now = SystemClock.uptimeMillis()
        val period = 1000f / settings.optInt("fps", 30).coerceIn(1, 120)
        val a = input.copyInto(frameInput)
        if (needsStats) DeviceStats.copy(ctx, a)
        a[0] = dt * settings.optInt("speed", 100) / 100f
        a[1] = 1f / dt
        if (!settings.optBoolean("touch", true)) {
            a[2] = .5f
            a[3] = .5f
            a[4] = 0f
            a[5] = 0f
        }
        if (settings.optBoolean("tilt") && a[4] <= 0f) {
            a[2] = .5f + a[13] * .45f
            a[3] = .5f + a[12] * .4f
            a[4] = .5f
            a[5] = .5f
        }
        val bias = settings.optInt("bias", 100) / 100f
        a[2] = .5f + (a[2] - .5f) * bias
        a[3] = .5f + (a[3] - .5f) * bias
        a[2] = (a[2] + (a[17] - .5f) * settings.optInt("parallax", 0) / 100f).coerceIn(0f, 1f)
        a[3] = a[3].coerceIn(0f, 1f)
        val keyguard = previewLockOverride ?: lock.isKeyguardLocked
        if (locked && !keyguard) input[16] = 0f
        locked = keyguard
        input[15] += ((if (locked) 1f else 0f) - input[15]) * min(1f, dt * 6)
        input[16] = if (locked) 0f else input[16] + dt
        a[15] = if (isModel) (if (locked) 1f else 0f) else input[15]
        a[16] = input[16]
        val ok =
            if (isModel) {
                if (
                    renderedLock != null && renderedLock != locked && !settings.optBoolean("still")
                ) {
                    flightEndNs = presentationNs + (modelParams[17] * 1e9).toLong()
                }
                renderedLock = locked
                if (!touchingModel) {
                    val decay = exp(-dt * 2.5f)
                    orbitYaw *= decay
                    orbitPitch *= decay
                    Native.modelOrbit(handle, orbitYaw, orbitPitch)
                }
                a[24] = animationPlayer.endMode(locked).toFloat()
                a[25] = if (settings.optBoolean("still")) 1f else 0f
                val requested = animationPlayer.frame(locked, a[0])
                modelParams[38] = if (animationPlayer.automatic) 1f else 0f
                Native.frameModel(handle, a, modelParams, requested).also {
                    animationPlayer.waiting = modelParams[38] > 0f
                }
            } else {
                sound()
                Native.frame(handle, a, audio)
            }
        if (!ok) {
            release()
            report("Ошибка EGL")
            return
        }
        if (lastReportPending) {
            report(if (settings.optBoolean("still")) "Статичный кадр" else warning)
            lastReportPending = false
        }
        frames++
        if (now - stamp >= 1000) {
            val fps = frames * 1000f / (now - stamp)
            val lines = mutableListOf(warning)
            if (settings.optBoolean("showFps", true))
                lines += "%.1f FPS  ·  %.1f мс".format(fps, 1000 / fps)
            if (settings.optBoolean("metrics")) {
                val battery = ctx.getSystemService(BatteryManager::class.java)
                val current =
                    battery?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
                        ?: Int.MIN_VALUE
                val voltage =
                    ctx.registerReceiver(
                            null,
                            android.content.IntentFilter(
                                android.content.Intent.ACTION_BATTERY_CHANGED
                            ),
                        )
                        ?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
                if (current != Int.MIN_VALUE && current < 0 && voltage > 0)
                    lines += "Устройство ≈ %.2f Вт".format(-current.toDouble() * voltage / 1e9)
                if (a[23] >= 0) lines += "GPU %.2f мс".format(a[23])
                graph =
                    (graph + "▁▂▃▄▅▆▇█"[(fps * period * .008f).toInt().coerceIn(0, 7)]).takeLast(22)
                lines += "FPS  $graph"
            }
            report(lines.filter { it.isNotBlank() }.joinToString("\n"))
            frames = 0
            stamp = now
        }
        if (!settings.optBoolean("still")) {
            scheduleFrame()
        } else if (!isModel) release()
    }

    fun touch(e: MotionEvent, w: Int, h: Int) {
        val x = e.x / w.coerceAtLeast(1)
        val y = 1 - e.y / h.coerceAtLeast(1)
        val action = e.actionMasked
        worker.post {
            input[2] = x
            input[3] = y
            if (action == MotionEvent.ACTION_DOWN) {
                if (isModel && settings.optBoolean("touch", true)) {
                    touchingModel = true
                    lastTouchX = x
                    lastTouchY = y
                }
                // A window locked to iMouse makes every desktop click hit a
                // window. Keep the two independent unless grabbed inside.
                grabX = x - input[24]
                grabY = y - input[25]
                draggingWindow =
                    settings.optBoolean("touch", true) && abs(grabX) <= .18f && abs(grabY) <= .09f
                input[4] = max(.001f, x)
                input[5] = max(.001f, y)
            }
            if (isModel && touchingModel && action == MotionEvent.ACTION_MOVE) {
                orbitYaw = (orbitYaw + (x - lastTouchX) * 65f).coerceIn(-65f, 65f)
                orbitPitch = (orbitPitch + (y - lastTouchY) * 45f).coerceIn(-35f, 35f)
                lastTouchX = x
                lastTouchY = y
                if (handle != 0L) Native.modelOrbit(handle, orbitYaw, orbitPitch)
            }
            if (draggingWindow && action == MotionEvent.ACTION_MOVE) {
                input[24] = (x - grabX).coerceIn(.18f, .82f)
                input[25] = (y - grabY).coerceIn(.09f, .91f)
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                touchingModel = false
                draggingWindow = false
                input[4] = -abs(input[4])
                input[5] = -abs(input[5])
            }
        }
    }

    fun offsets(x: Float, y: Float, step: Float) {
        worker.post {
            input[17] = x
            input[18] = y
            input[19] = if (step > 0) 1 + round(1 / step) else 1f
        }
    }

    override fun onAccuracyChanged(s: Sensor?, a: Int) {}

    override fun onSensorChanged(e: SensorEvent) {
        val start =
            when (e.sensor.type) {
                Sensor.TYPE_GYROSCOPE -> 6
                Sensor.TYPE_ACCELEROMETER -> 9
                else -> 12
            }
        val v =
            if (start == 12) {
                val matrix = FloatArray(9)
                SensorManager.getRotationMatrixFromVector(matrix, e.values)
                val angles = SensorManager.getOrientation(matrix, FloatArray(3))
                floatArrayOf(angles[1], angles[2], angles[0])
            } else e.values
        repeat(3) { input[start + it] += (v[it] - input[start + it]) * .25f }
    }
}
