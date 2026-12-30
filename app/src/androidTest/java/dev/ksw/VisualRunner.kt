package dev.ksw

import android.app.Instrumentation
import android.graphics.PixelFormat
import android.media.ImageReader
import android.opengl.GLES30
import android.os.Bundle
import android.util.Log
import java.io.File
import java.nio.ByteBuffer
import org.json.JSONArray
import org.json.JSONObject

/** Build with -PvisualTest. Render the same shader, inputs and view size as reference.py. */
class VisualRunner : Instrumentation() {
    private lateinit var opts: Bundle

    override fun onCreate(arguments: Bundle) {
        opts = arguments
        start()
    }

    override fun onStart() {
        if (opts.getString("characters") == "yes") {
            val temp = File(targetContext.cacheDir, "character-test")
            val ctx =
                object : android.content.ContextWrapper(targetContext) {
                    override fun getNoBackupFilesDir(): File = temp
                }
            temp.deleteRecursively()
            temp.mkdirs()
            try {
                val paths = mutableListOf<String>()
                for (name in listOf("robot", "pheony8")) {
                    ctx.cacheDir.resolve("$name.zip").inputStream().use {
                        ctx.installScene(it) { key -> paths.add(key) }
                    }
                }
                check(ctx.characterList().size == 2 && paths.distinct().size == 2)
                val (one, two) = paths
                check(ctx.modelClips(one).size == 2 && ctx.modelClips(two).size == 78)
                val cfg =
                    JSONObject()
                        .put(one.scenePrefix() + "bgColor", 42)
                        .put(two.scenePrefix() + "bgColor", 76)
                val zip = temp.resolve("roundtrip.zip")
                zip.outputStream().use { ctx.exportCharacter(one, it, cfg) }
                check(ctx.modelFolder(one).deleteRecursively())
                val saved =
                    zip.inputStream().use { ctx.installScene(it) { key -> check(key == one) } }
                check(
                    saved?.getInt("bgColor") == 42 &&
                        saved.length() == 1 &&
                        ctx.characterList().size == 2
                )
                check(ctx.source(one)[4].contains("mainImage"))
                check(ctx.modelFolder(two).isDirectory)
                val folder = ctx.modelFolder(two)
                val clips = ctx.modelClips(two)
                val tex =
                    ctx.modelTextures(two)
                        .map { android.graphics.BitmapFactory.decodeFile(folder.resolve(it).path) }
                        .toTypedArray()
                ImageReader.newInstance(240, 400, PixelFormat.RGBA_8888, 3).use { reader ->
                    val handle =
                        Native.startModel(
                            reader.surface,
                            folder.resolve("model.kswm").mapModel(),
                            tex,
                            false,
                        )
                    try {
                        val script = SceneScript(ctx.source(two)[4], two.scenePrefix())
                        ctx.cacheDir
                            .resolve("scene11.json")
                            .writeText(Shader(ctx, two, cfg).desktopPreset("Studio").toString())
                        val merged = script.defaults(cfg)
                        val params =
                            SceneConfig.buildParams(merged, two.scenePrefix()) +
                                script.values(merged)
                        if (script.program().isNotEmpty()) {
                            Native.sceneProgram(handle, script.program(), script.routes(clips), script.settleClips(clips))
                            check(params.size > 40 && script.controls.first().name == "haloSize")
                            check("kswShift" !in Portable.desktop(script.source))
                        }
                        check(params[32] == 2f && params[39] == 1f)
                        val state = FloatArray(26)
                        state[0] = .033f
                        state[1] = 30f
                        for ((i, level) in listOf(0, 2, 4, 0).withIndex()) {
                            params[32] = level.toFloat()
                            params[38] = 0f
                            state[15] = if (i > 1) 1f else 0f
                            check(
                                Native.frameModel(handle, state, params, clips.indexOf("Walk_Loop"))
                            )
                            check(params[38] == 1f)
                            check(GLES30.glGetError() == GLES30.GL_NO_ERROR)
                            var frame = reader.acquireNextImage()
                            for (attempt in 1..100) {
                                if (frame != null) break
                                Thread.sleep(10)
                                frame = reader.acquireNextImage()
                            }
                            requireNotNull(frame).use { image ->
                                val data = image.planes[0].buffer
                                check(
                                    (0 until data.limit() step 64).any {
                                        (data.get(it).toInt() and 255) > 90
                                    }
                                )
                            }
                        }
                    } finally {
                        Native.stop(handle)
                    }
                }
                val fixture = "Shaders/user-test-" + java.util.UUID.randomUUID() + ".frag"
                val src = Array(6) { "" }
                src[0] = "void mainImage(out vec4 c,in vec2 p){c=vec4(iAccel.x);}"
                src[5] = "float k(){return 0.4;}"
                src[4] =
                    """const float gain = 1.0; // @range(0.1,2.0,0.1)
void mainImage(out vec4 c,in vec2 p){
#ifdef KSW_ANDROID
c=vec4(iGyro,1.);
#else
c=vec4(k()*gain);
#endif
}"""
                val store = ctx.prefs
                val ed = store.edit()
                suffix.forEachIndexed { i, tag ->
                    ed.putString("edit:" + fixture.removeSuffix(".frag") + tag + ".frag", src[i])
                }
                ed.apply()
                try {
                    val desktop = Shader(ctx, fixture, JSONObject()).desktopPreset("Aurora")
                    ctx.cacheDir.resolve("desktop11.json").writeText(desktop.toString())
                    val (code, options) = ctx.readKde(desktop)
                    check("iGyro" !in code[4] && "k()*gain" in code[4] && "iAccel" !in code[0])
                    check(code[5] == src[5] && options.getInt(":r16") == 10)
                    check(ctx.source(fixture).contentEquals(src))
                    check(ShaderTweaks.mergeCurrent("", src[4]).single().name == "gain")
                } finally {
                    val remove = store.edit()
                    suffix.forEach {
                        remove.remove("edit:" + fixture.removeSuffix(".frag") + it + ".frag")
                    }
                    remove.apply()
                }
                val invalid = java.nio.ByteBuffer.allocateDirect(256)
                invalid.put("KSWM".toByteArray()).putInt(0x04000000).putInt(-1)
                check(!Native.checkCharacter(invalid, 0, 1))
            } finally {
                temp.deleteRecursively()
            }
            finish(
                -1,
                Bundle().apply {
                    putString(
                        "summary",
                        "Two characters, settings, roundtrip, invalid model, MSAA, camera, scene GLSL and KDE roundtrip OK",
                    )
                },
            )
            return
        }
        if (opts.getString("pack") == "yes") {
            val temp = File(targetContext.cacheDir, "pack-test")
            val ctx =
                object : android.content.ContextWrapper(targetContext) {
                    override fun getNoBackupFilesDir(): File = temp
                }
            temp.deleteRecursively()
            temp.mkdirs()
            try {
                check(!ctx.hasScene && ctx.library().none { it.path == PHEONY_PATH })
                val src = File(ctx.cacheDir, "Pheony.zip")
                src.inputStream().use { check(ctx.installScene(it) == null) }
                check(ctx.hasScene && ctx.library().count { it.path == PHEONY_PATH } == 1)
                check(
                    ctx.pheonyClips().size == 78 && ctx.source(PHEONY_PATH)[4].contains("mainImage")
                )
                val settings =
                    JSONObject()
                        .put("pheony:homePool", JSONArray(listOf("Idle_AFK", "Idle_Loop")))
                        .put("pheony:lockCamFocal", 73)
                        .put("pheony:bgColor", -123)
                        .put("fps", 20)
                val copy = File(temp, "export.zip")
                copy.outputStream().use { ctx.exportScene(it, settings) }
                check(ctx.sceneDir.deleteRecursively())
                val restored = copy.inputStream().use { ctx.installScene(it)!! }
                check(
                    !restored.has("fps") &&
                        restored.getInt("pheony:lockCamFocal") == 73 &&
                        restored.getJSONArray("pheony:homePool").length() == 2 &&
                        restored.getInt("pheony:bgColor") == -123
                )
                val cut =
                    src.inputStream().use {
                        val b = ByteArray(4096)
                        it.read(b)
                        b
                    }
                check(runCatching { ctx.installScene(cut.inputStream()) }.isFailure)
                check(ctx.hasScene && ctx.pheonyClips().size == 78)
            } finally {
                temp.deleteRecursively()
            }
            finish(
                -1,
                Bundle().apply {
                    putString(
                        "summary",
                        "Pack import/export, restore and truncated ZIP rejection OK",
                    )
                },
            )
            return
        }
        if (opts.getString("pheony") == "yes") {
            val names = targetContext.pheonyClips()
            check(names.size == 78 && names.distinct().size == 78)
            val config =
                JSONObject()
                    .put("pheony:homeRandom", true)
                    .put("pheony:homeInterval", 5)
                    .put("pheony:homePool", JSONArray(listOf(names[0], names[77])))
                    .put("pheony:lockRandom", true)
                    .put("pheony:lockPool", JSONArray(listOf(names[65])))
            val player = ScenePlayback()
            player.configure(config, names)
            val first = player.frame(false, 0f)
            check(first == 0 || first == 77)
            check(player.frame(false, 4f) == first)
            player.configure(config, names)
            check(player.frame(false, 1.1f) == 77 - first)
            repeat(5) { check(player.frame(true, 20f) == 65) }
            config.put("pheony:homeRandom", false).put("pheony:homeClip", names[74])
            config.put("pheony:lockPool", JSONArray())
            player.configure(config, names)
            check(
                player.frame(false, 0f) == 74 && player.frame(true, 0f) == names.indexOf("Idle_AFK")
            )
            SceneConfig.putCam(
                config,
                "pheony:lockCam",
                SceneConfig.DEFAULT_LOCK_CAM.copy(focalMm = 80f),
            )
            val params = SceneConfig.buildParams(JSONObject(config.toString()))
            check(params[9] == 80f && params[16] == SceneConfig.DEFAULT_HOME_CAM.focalMm)
            finish(
                -1,
                Bundle().apply {
                    putString("summary", "Pheony pools, interval, fallback and camera settings OK")
                },
            )
            return
        }
        if (opts.getString("resume") == "yes") {
            checkResume()
            finish(
                -1,
                Bundle().apply {
                    putString("summary", "Time, frame number, feedback and resize OK")
                },
            )
            return
        }
        val ctx = targetContext
        val folder = File(ctx.filesDir, "visual")
        val paths = JSONArray(File(folder, "paths.json").readText())
        val cases = folder.listFiles()!!.filter { it.extension == "done" }.sortedBy { it.name }
        val filter = opts.getString("ids", "").split(',').mapNotNull { it.toIntOrNull() }
        val output = File(folder, opts.getString("output", "mobile")).apply { mkdirs() }
        var ok = 0
        var errors = 0
        for (case in cases) {
            val key = case.nameWithoutExtension
            val (index, w, h, scale) = key.split('-').map { it.toInt() }
            if (filter.isNotEmpty() && index !in filter) continue
            val result = File(output, "$key.raw")
            if (result.exists()) continue
            val path = paths.getString(index)
            Log.i("VisualKSW", "start $key $path")
            try {
                val shader =
                    Shader(
                        ctx,
                        path,
                        JSONObject().put("$path:adapt", opts.getString("adapt") != "off"),
                    )
                val inputs = Array(4) { shader.image(it) }
                val sequence = JSONArray(case.readText())
                val state = FloatArray(27)
                state[0] = 1f / 30
                state[1] = 30f
                state[19] = 1f
                state[21] = 44100f
                state[22] = 1f
                val rgba = ByteBuffer.allocateDirect(w * h * 4)
                val bytes = ByteArray(rgba.capacity())
                val tmp = File(output, "$key.part")
                ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2).use { reader ->
                    val session =
                        Native.start(
                            reader.surface,
                            shader.code,
                            shader.routes,
                            inputs,
                            scale / 100f,
                            shader.limit,
                            false,
                            false,
                        )
                    try {
                        if (ok == 0)
                            Log.i("VisualKSW", "GL " + GLES30.glGetString(GLES30.GL_RENDERER))
                        tmp.outputStream().use { stream ->
                            for (i in 0 until sequence.length()) {
                                val row = sequence.getJSONArray(i)
                                state[26] = row.getDouble(0).toFloat()
                                state[2] = row.getDouble(1).toFloat()
                                state[3] = row.getDouble(2).toFloat()
                                state[24] = row.optDouble(5, state[2].toDouble()).toFloat()
                                state[25] = row.optDouble(6, state[3].toDouble()).toFloat()
                                state[4] = row.getInt(3) * state[2]
                                state[5] = row.getInt(3) * state[3]
                                val audio = File(folder, "$key-$i.audio")
                                val sound = if (audio.isFile) audio.readBytes() else ByteArray(1024)
                                check(sound.size == 1024)
                                check(Native.frame(session, state, sound)) { "GL error at $i" }
                                if (row.getInt(4) != 0) {
                                    rgba.clear()
                                    GLES30.glReadPixels(
                                        0,
                                        0,
                                        w,
                                        h,
                                        GLES30.GL_RGBA,
                                        GLES30.GL_UNSIGNED_BYTE,
                                        rgba,
                                    )
                                    check(GLES30.glGetError() == 0)
                                    rgba.rewind()
                                    rgba.get(bytes)
                                    stream.write(bytes)
                                }
                            }
                        }
                    } finally {
                        Native.stop(session)
                        inputs.forEach { it?.recycle() }
                    }
                }
                check(tmp.renameTo(result))
                ok++
            } catch (t: Exception) {
                Log.e("VisualKSW", key, t)
                File(output, "$key.error").writeText(t.stackTraceToString())
                errors++
            }
        }
        finish(
            if (errors == 0) -1 else 0,
            Bundle().apply { putString("summary", "$ok OK, $errors failed") },
        )
    }
}
