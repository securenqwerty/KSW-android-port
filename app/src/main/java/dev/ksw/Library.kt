package dev.ksw

import android.content.Context
import android.graphics.*
import java.io.File
import org.json.*

const val DEFAULT = "Shaders/Auroras.frag"
val suffix = listOf("_bufferA", "_bufferB", "_bufferC", "_bufferD", "", "_common")
val passes = listOf("Buffer A", "Buffer B", "Buffer C", "Buffer D", "Image", "Common")
val routing =
    linkedMapOf(
        -1 to "Нет",
        0 to "Текстура 0",
        1 to "Текстура 1",
        2 to "Текстура 2",
        3 to "Текстура 3",
        10 to "Buffer A",
        11 to "Buffer B",
        12 to "Buffer C",
        13 to "Buffer D",
        20 to "Аудио",
    )
val rangePattern =
    Regex("""(?m)^(\s*const\s+(float|int)\s+(\w+)\s*=\s*)([-.\d]+)(\s*;.*?@range\(([^)]+)\).*)$""")

data class Entry(
    val path: String,
    val name: String,
    val author: String,
    val category: String,
    val thumb: String = "",
    val audio: Boolean = false,
    val buffers: Boolean = false,
)

val Context.prefs
    get() = getSharedPreferences("ksw", Context.MODE_PRIVATE)

fun Context.options() = JSONObject(prefs.getString("options", "{}")!!)

fun Context.library(): List<Entry> {
    val index =
        JSONObject(assets.open("shader_index.json").bufferedReader().use { it.readText() })
            .getJSONArray("shaders")
    val scene =
        if (hasScene)
            listOf(
                Entry(
                    PHEONY_PATH,
                    "Pheony 3D",
                    "3D Модель · OpenGL ES 3.0",
                    "3D",
                    "Models/pheony_thumb.png",
                )
            )
        else emptyList()
    return characterList() +
        scene +
        List(index.length()) {
            val o = index.getJSONObject(it)
            Entry(
                o.getString("shaderPath"),
                o.getString("name"),
                o.optString("author"),
                o.optString("category"),
                o.optString("thumbnailPath"),
                o.optBoolean("needsAudio"),
                o.optBoolean("hasBuffers"),
            )
        } +
        Entry("Shaders/Nebula_Fall.frag", "Nebula Fall", "q8itz", "Space") +
        prefs.getStringSet("custom", emptySet())!!.map {
            Entry(it, prefs.getString("name:$it", it)!!, "", "Мои")
        }
}

fun Context.source(path: String): Array<String> {
    require(path.startsWith("Shaders/") && ".." !in path)
    val base = path.removeSuffix(".frag")
    return Array(6) { i ->
        val name = base + suffix[i] + ".frag"
        prefs.getString("edit:$name", null)
            ?: runCatching { openResource(name).bufferedReader().use { it.readText() } }
                .getOrDefault("")
    }
}

fun Context.saveSource(path: String, name: String, code: Array<String>) {
    require(code[4].isNotBlank())
    val editor = prefs.edit()
    if (path.startsWith("Shaders/user-")) {
        editor
            .putStringSet("custom", prefs.getStringSet("custom", emptySet())!! + path)
            .putString("name:$path", name)
    }
    code.forEachIndexed { i, v ->
        val name = path.removeSuffix(".frag") + suffix[i] + ".frag"
        editor.putString("edit:" + name, v)
        if (path.startsWith("Shaders/user-") && !prefs.contains("base:" + name))
            editor.putString("base:" + name, v)
    }
    editor.putLong("revision", System.nanoTime()).apply()
}

val adaptations =
    mapOf(
        "Shaders/3D_Clouds.frag" to "Коэффициент шума передаётся без повторного округления в GLSL.",
        "Shaders/Crazy_Waves.frag" to "Обнуление цвета перед сложением устраняет чёрный экран.",
        "Shaders/Emissive_Ikura.frag" to
            "Начальные значения цвета и расстояния заданы явно для разных GPU.",
        "Shaders/Seascape.frag" to "Расчёт точки луча для неба убирает чёрные пятна у горизонта.",
        "Shaders/Text.frag" to
            "При высоте менее 256 пикселей используется исходный атлас, чтобы буквы не исчезали.",
        "Shaders/Satellite_Eye.frag" to "Рельеф учитывает реальный размер текстуры шума KDE.",
        "Shaders/mouse3.frag" to "Включены три текстурных канала с путями из ранней версии KDE.",
        "Shaders/Simple.frag" to
            "Оригинальный Buffer A от fish не найден. Включена альтернативная анимация «Рябь». Своя текстура 0 или код Buffer A заменят её.",
    )

class Shader(
    val context: Context,
    val path: String,
    val cfg: JSONObject,
    desktop: Boolean = false,
) {
    val code = context.source(path)
    val routes = IntArray(20) { if (it >= 16) it - 16 else -1 }
    val textures = Array(4) { "" }
    var limit = 0

    init {
        // The shipped shaders remain byte-identical in assets. Limit fixes for
        // undefined GLSL to their specific original sources.
        val adapt = !desktop && cfg.optBoolean("$path:adapt", true)
        if (
            adapt &&
                path == "Shaders/Simple.frag" &&
                code[0].isBlank() &&
                !context.prefs.contains("edit:$path") &&
                !cfg.has("$path:t0")
        ) {
            code[0] =
                context.assets.open("Android/Ripple.glsl").bufferedReader().use { it.readText() }
        }
        if (adapt && !context.prefs.contains("edit:$path"))
            code[4] =
                when (path) {
                    "Shaders/3D_Clouds.frag" ->
                        "uniform highp float kswCloudFactor;\n" +
                            code[4].replace("114514.1919", "kswCloudFactor")
                    "Shaders/Satellite_Eye.frag" ->
                        code[4].replace("/256.0,0.0)", "/vec2(textureSize(iChannel0,0)),0.0)")
                    "Shaders/Crazy_Waves.frag" ->
                        code[4]
                            .replace("float w,t = iTime;", "o = vec4(0.); float w,t = iTime;")
                            .replace(
                                "1. / (2e2*abs(cos(t)) * i.y)",
                                "1. / max(1e-6, 2e2*abs(cos(t)*i.y))",
                            )
                            .replace("1.9,1);", "1.9,1); o.a = 1.;")
                    "Shaders/Emissive_Ikura.frag" ->
                        code[4]
                            .replace("float t;", "float t=0.;")
                            .replace("vec3 col;", "vec3 col=vec3(0.);")
                    "Shaders/Seascape.frag" ->
                        code[4]
                            .replace(
                                "if(hx > 0.0) return tx;",
                                "if(hx > 0.0) { p=ori+dir*tx; return tx; }",
                            )
                            .replace("smoothstep(0.0,-0.02,dir.y)", "smoothstep(0.0,0.02,-dir.y)")
                            .replace("pow(color,vec3(0.65))", "pow(max(color,vec3(0.)),vec3(0.65))")
                    // Implicit mip selection can average the SDF atlas to blank at low scales.
                    "Shaders/Text.frag" ->
                        code[4]
                            .replace(
                                "texture(iChannel0, getUVText(p/falloff))",
                                "iResolution.y < 256. ? textureLod(iChannel0, getUVText(p/falloff), 0.) : texture(iChannel0, getUVText(p/falloff))",
                            )
                            .replace(
                                "smoothstep(0.02, 0.0, max(0., font.a-0.47))",
                                "smoothstep(0., 0.02, 0.02-max(0., font.a-0.47))",
                            )
                    else -> code[4]
                }
        val head = code[4].lineSequence().take(60).joinToString("\n")
        limit =
            cfg.optInt("limit", 0).takeIf { it > 0 }
                ?: Regex("""(?i)@sim-max-height\s*:?\s*(\d+)""")
                    .find(head)
                    ?.groupValues
                    ?.get(1)
                    ?.toIntOrNull()
                ?: 0
        val directive = Regex("""(?im)^\s*//\s*@channels?\s*:?\s*([^\r\n]+)""")
        for (p in 0..4) {
            if (p < 4 && code[p].isNotBlank()) routes[4 * p] = 10 + p
            if (p == 4 && code[0].isNotBlank()) routes[16] = 10
            val match =
                directive.find(
                    if (p == 4) head else code[p].lineSequence().take(60).joinToString("\n")
                ) ?: directive.find(head)
            match
                ?.groupValues
                ?.get(1)
                ?.lowercase()
                ?.trim()
                ?.split(Regex("[,\\s]+"))
                ?.take(4)
                ?.forEachIndexed { j, t ->
                    routes[p * 4 + j] =
                        when {
                            t in listOf("music", "audio", "fft") -> 20
                            t == "self" -> 10 + p % 4
                            t.matches(Regex("(buffer)?[a-d]")) -> 10 + (t.last() - 'a')
                            t.matches(Regex("(tex|texture|image)[0-3]")) -> t.last() - '0'
                            else -> t.toIntOrNull() ?: -1
                        }
                }
        }
        routes.indices.forEach { routes[it] = cfg.optInt("$path:r$it", routes[it]) }
        for (j in 0..3) {
            val declared =
                Regex("""(?im)^\s*//\s*@texture$j\s*:?\s*([^\r\n]+)""")
                    .find(head)
                    ?.groupValues
                    ?.get(1)
                    ?.trim()
            // Match a clean KDE setup. Never inject noise just because iChannel0
            // occurs in a comment, an audio pass, or a refraction shader.
            val fallback =
                if (!adapt) ""
                else
                    when (path) {
                        "Shaders/mouse3.frag" ->
                            listOf(
                                "Resources/Shadertoy_Pebbles.png",
                                "Resources/Shadertoy_Organic_2.jpg",
                                "Resources/Shadertoy_Organic_2.jpg",
                                "",
                            )[j]
                        "Shaders/Satellite_Eye.frag" ->
                            if (j == 0) "Resources/Shadertoy_Gray_Noise_Medium.png" else ""
                        else -> ""
                    }
            textures[j] = cfg.optString("$path:t$j", declared ?: fallback)
        }
        for (pattern in listOf(switchPattern, colorPattern)) {
            code[4] =
                pattern.replace(code[4]) { m ->
                    val g = m.groupValues
                    g[1] + cfg.optString("$path:v" + g[2], g[3]) + g[4]
                }
        }
        code[4] =
            rangePattern.replace(code[4]) { m ->
                val g = m.groupValues
                g[1] + cfg.optString("$path:v" + g[3], g[4]) + g[5]
            }
    }

    fun image(slot: Int): Bitmap? {
        val name = textures[slot]
        if (name.isBlank()) return null
        return runCatching {
                val input =
                    if (name.startsWith("local-") && '/' !in name)
                        File(context.filesDir, name).inputStream()
                    else context.assets.open(name)
                val b =
                    input.use {
                        BitmapFactory.decodeStream(
                            it,
                            null,
                            BitmapFactory.Options().apply {
                                inPremultiplied = false
                                inMutable = true
                            },
                        )!!
                    }
                // Native.start flips the mutable bitmap during texture upload.
                b
            }
            .getOrNull()
    }
}

fun shadertoy(json: JSONObject): Pair<String, Array<String>> {
    val root = json.optJSONObject("Shader") ?: json
    val list = root.getJSONArray("renderpass")
    val code = Array(6) { "" }
    val buffers = mutableMapOf<String, String>()
    val indices =
        IntArray(list.length()) { i ->
            val p = list.getJSONObject(i)
            when (p.getString("type")) {
                "image" -> 4
                "common" -> 5
                "buffer" -> {
                    val n =
                        p.optString("name")
                            .uppercase()
                            .lastOrNull()
                            ?.let { it - 'A' }
                            ?.takeIf { it in 0..3 } ?: buffers.size
                    require(n in 0..3)
                    buffers[p.getJSONArray("outputs").getJSONObject(0).getString("id")] =
                        "buffer" + "ABCD"[n]
                    n
                }
                else -> error("Поддерживаются только Image, Common и Buffer A–D")
            }
        }
    indices.forEachIndexed { i, n ->
        val pass = list.getJSONObject(i)
        val routes = Array(4) { "none" }
        val inputs = pass.optJSONArray("inputs") ?: JSONArray()
        for (j in 0 until inputs.length()) {
            val input = inputs.getJSONObject(j)
            val slot = input.getInt("channel")
            routes[slot] =
                when (input.optString("ctype", input.optString("type"))) {
                    "buffer" -> buffers.getValue(input.getString("id"))
                    "music",
                    "musicstream",
                    "mic" -> "audio"
                    "texture" -> "tex$slot"
                    else -> error("Неподдерживаемый тип входа Shadertoy")
                }
        }
        code[n] = "// @channels " + routes.joinToString(", ") + "\n" + pass.getString("code")
    }
    return (root.optJSONObject("info")?.optString("name") ?: "Shadertoy") to code
}

val switchPattern =
    Regex("""(?m)^(\s*const\s+bool\s+(\w+)\s*=\s*)(true|false)(\s*;.*?@label\("([^"]+)"\).*)$""")
val colorPattern =
    Regex(
        """(?m)^(\s*const\s+vec3\s+(\w+)\s*=\s*vec3\()([.\d,\s]+)(\)\s*;.*?@color.*?@label\("([^"]+)"\).*)$"""
    )

// KDE v1 stores shaderPath/shaderCode. v2 keeps an additional shaderConfig.
fun Context.readKde(root: JSONObject): Pair<Array<String>, JSONObject> {
    val config = root.optJSONObject("shaderConfig") ?: root
    val path =
        config
            .optString("selectedShaderPath", root.optString("shaderPath"))
            .substringAfterLast("Shaders/")
    val code = if (path.isNotBlank() && ".." !in path) source("Shaders/$path") else Array(6) { "" }
    config
        .optString("selectedShaderCode", root.optString("shaderCode"))
        .takeIf { it.isNotBlank() }
        ?.let { code[4] = it }
    config.optString("commonCode").takeIf { it.isNotBlank() }?.let { code[5] = it }
    val opts = JSONObject()
    for (i in 0..4) {
        val prefix = if (i == 4) "image" else "buffer" + "ABCD"[i]
        if (i != 4) {
            config.optString(prefix + "Code").takeIf { it.isNotBlank() }?.let { code[i] = it }
            if (!config.optBoolean("useBuffer" + "ABCD"[i], true)) code[i] = ""
            val channel = "iChannel$i"
            val texture =
                config.optString(
                    channel,
                    root.optJSONObject("channels")?.optString("channel$i") ?: "",
                )
            if (!config.optBoolean(channel + "Enabled", true)) opts.put(":t$i", "")
            else if (texture.isNotEmpty()) {
                val file = texture.substringAfterLast('/')
                for (dir in listOf("Resources", "Shaders")) if (file in assets.list(dir).orEmpty())
                    opts.put(":t$i", "$dir/$file")
            }
        }
        for (j in 0..3) {
            val r = config.optInt(prefix + "Channel$j", -99)
            if (r in routing) opts.put(":r" + (4 * i + j), r)
        }
    }
    opts.put(
        "speed",
        (config.optDouble("shaderSpeed", root.optDouble("speed", 1.0)) * 100)
            .toInt()
            .coerceIn(0, 300),
    )
    opts.put("scale", (config.optDouble("resolutionScale", .5) * 100).toInt().coerceIn(10, 100))
    opts.put("bias", (config.optDouble("mouseBias", 1.0) * 100).toInt().coerceIn(0, 300))
    opts.put("gain", (config.optDouble("audioSensitivity", 40.0) * 2.5).toInt().coerceIn(0, 500))
    opts.put("fps", config.optInt("targetFps", 30).coerceIn(1, 120))
    opts.put("audio", config.optBoolean("audioEnabled", false))
    opts.put("touch", config.optBoolean("mouseEnabled", true))
    opts.put("window", config.optBoolean("windowsEnabled", true))
    opts.put("dither", config.optBoolean("dither"))
    opts.put("limit", config.optInt("bufferSimulationMaxHeight", 0))
    return code to opts
}

fun Shader.kdeConfig(): JSONObject {
    val out =
        JSONObject()
            .put("selectedShaderCode", code[4])
            .put("selectedShaderPath", "")
            .put("commonCode", code[5])
    out.put("configVersion", 2)
    out.put("audioChannel", routes.slice(16..19).indexOf(20).coerceAtLeast(0))
    out.put("shaderSpeed", cfg.optInt("speed", 100) / 100.0)
        .put("resolutionScale", cfg.optInt("scale", 50) / 100.0)
    out.put("mouseEnabled", cfg.optBoolean("touch", true))
        .put("windowsEnabled", cfg.optBoolean("window", true))
    out.put("audioEnabled", cfg.optBoolean("audio"))
        .put("audioSensitivity", cfg.optInt("gain", 100) * .4)
    out.put("mouseBias", cfg.optInt("bias", 100) / 100.0).put("targetFps", cfg.optInt("fps", 30))
    out.put("dither", cfg.optBoolean("dither")).put("bufferSimulationMaxHeight", limit)
    for (i in 0..4) {
        val prefix = if (i == 4) "image" else "buffer" + "ABCD"[i]
        if (i != 4) {
            out.put(prefix + "Code", code[i]).put("useBuffer" + "ABCD"[i], code[i].isNotBlank())
            val file = textures[i].takeUnless { it.startsWith("local-") }.orEmpty()
            out.put("iChannel$i", file).put("iChannel${i}Enabled", file.isNotEmpty())
        }
        for (j in 0..3) out.put(prefix + "Channel$j", routes[4 * i + j])
    }
    return out
}
