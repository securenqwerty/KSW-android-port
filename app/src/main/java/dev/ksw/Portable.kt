package dev.ksw

import android.graphics.Color
import org.json.JSONObject

// Use ordinary GLSL conditional compilation. Leave unrelated directives intact.
internal object Portable {
    private val directive = Regex("""^\s*#\s*(ifdef|ifndef|if|elif|else|endif)\b(.*)$""")
    private val mobile = Regex("""\b(iThermal|iBattery|iSystem|iGyro|iAccel|iOrientation|iLockScreen|iUnlocked)\b""")

    fun desktop(source: String): String {
        val result = mutableListOf<String>()
        val levels = mutableListOf<Boolean?>()
        for (line in source.lines()) {
            val m = directive.matchEntire(line)
            if (m != null) {
                val op = m.groupValues[1]
                val arg = m.groupValues[2].substringBefore("//").trim()
                when (op) {
                    "ifdef",
                    "ifndef",
                    "if" -> {
                        val select =
                            when {
                                op == "ifdef" && arg == "KSW_ANDROID" -> false
                                op == "ifndef" && arg == "KSW_ANDROID" -> true
                                op == "if" &&
                                    arg.replace(" ", "") in
                                        listOf("defined(KSW_ANDROID)", "KSW_ANDROID") -> false
                                else -> null
                            }
                        levels.add(select)
                        if (select != null) continue
                    }
                    "else" -> levels.lastOrNull()?.let { levels[levels.lastIndex] = !it }
                    "elif" ->
                        require(levels.lastOrNull() == null) {
                            "Для KSW_ANDROID используйте #else вместо #elif"
                        }
                    "endif" ->
                        if (levels.isNotEmpty() && levels.removeAt(levels.lastIndex) != null)
                            continue
                }
                if (op == "else" && levels.lastOrNull() != null) continue
            }
            if (
                false in levels ||
                    line.trimStart().startsWith("// @ksw-scene ") ||
                    line.trimStart().startsWith("// @model ")
            )
                continue
            result +=
                mobile.replace(line) {
                    when (it.value) {
                        "iThermal" -> "vec4(-273.,-273.,-273.,-1.)"
                        "iBattery" -> "vec4(-1.,-273.,-1.,0.)"
                        "iSystem" -> "vec4(-1.)"
                        "iUnlocked",
                        "iLockScreen" -> "(0.0)"
                        else -> "vec3(0.0)"
                    }
                }
        }
        require(levels.none { it != null }) { "Незакрытый блок KSW_ANDROID" }
        return result.joinToString("\n")
    }
}

internal fun Shader.desktopPreset(name: String): JSONObject {
    require(textures.none { it.startsWith("local-") }) {
        "Для KDE замените локальные текстуры на ресурсы KDE или отключите их"
    }
    val out = kdeConfig()
    val original = Shader(context, path, cfg, desktop = true).code
    if (path.isCharacter()) {
        val scene = SceneScript(original[4], path.scenePrefix())
        original[4] = scene.baked(cfg)
    }
    for ((i, key) in
        listOf(
                "bufferACode",
                "bufferBCode",
                "bufferCCode",
                "bufferDCode",
                "selectedShaderCode",
                "commonCode",
            )
            .withIndex()) {
        val text = Portable.desktop(original[i])
        out.put(key, text)
        if (i < 4) out.put("useBuffer" + "ABCD"[i], text.isNotBlank())
    }
    require(out.getString("selectedShaderCode").isNotBlank()) { "Нет кода для KDE" }
    val result =
        JSONObject()
            .put("name", name)
            .put("version", 2)
            .put("shaderConfig", out)
            .put("shaderPath", "")
            .put("shaderCode", out.getString("selectedShaderCode"))
            .put("speed", out.getDouble("shaderSpeed"))
    for (key in
        listOf(
            "targetFps",
            "resolutionScale",
            "mouseEnabled",
            "mouseBias",
            "audioEnabled",
            "audioChannel",
            "audioSensitivity",
        )) result.put(key, out.get(key))
    return result
}

// A package owns the defaults, presentation and optional transition graph.
// Only declarative data and GLSL cross the package boundary.
internal class SceneScript(val source: String, val scope: String) {
    private val marker = "// @ksw-scene "
    private val meta =
        source
            .lineSequence()
            .map { it.trim() }
            .firstOrNull { it.startsWith(marker) }
            ?.let { JSONObject(it.removePrefix(marker)) }
    val scripted
        get() = meta != null

    val controls = if (meta != null) ShaderTweaks.parse(source) else emptyList()

    init {
        require(
            controls.all {
                it.name.length <= 60 && it.min.isFinite() && it.max.isFinite() && it.min <= it.max
            }
        ) {
            "Неверное имя или диапазон параметра"
        }
        require(controls.size <= 64) { "В сцене допускается до 64 параметров" }
        require(meta == null || meta.getInt("version") == 1) { "Неизвестная версия сцены" }
    }

    fun enabled(name: String) =
        meta?.optJSONArray("features")?.let { list ->
            (0 until list.length()).any { list.optString(it) == name }
        } ?: true

    fun defaults(cfg: JSONObject): JSONObject {
        if (meta == null) return cfg
        val out = JSONObject(cfg.toString())
        val def = meta.optJSONObject("defaults")
        if (def != null)
            for (key in def.keys()) {
                require(key.matches(Regex("[A-Za-z0-9_]{1,64}")))
                if (!out.has(scope + key)) out.put(scope + key, def.get(key))
            }
        for (c in controls) {
            if (out.has(scope + c.name)) continue
            val v = c.defaultValue
            if (v is DoubleArray) {
                if (c.kind == "color")
                    out.put(
                        scope + c.name,
                        Color.rgb(
                            v[0].toFloat().coerceIn(0f, 1f),
                            v[1].toFloat().coerceIn(0f, 1f),
                            v[2].toFloat().coerceIn(0f, 1f),
                        ),
                    )
            } else out.put(scope + c.name, v)
        }
        return out
    }

    fun program(): String {
        if (meta == null) return ""
        val lines = source.lines().toMutableList()
        controls.forEachIndexed { i, c ->
            val u = "kswValues[$i]"
            val expr =
                when (c.kind) {
                    "bool" -> "($u.x > 0.5)"
                    "int",
                    "define-int" -> "int($u.x)"
                    "color",
                    "vec3" -> u
                    else -> "$u.x"
                }
            val line = lines[c.line]
            val suffix = if (line.contains(';')) line.substringAfter(';') else ""
            lines[c.line] = "#define ${c.name} ($expr)\n$suffix"
        }
        return lines.joinToString("\n")
    }

    fun values(cfg: JSONObject): FloatArray {
        val data = FloatArray(controls.size * 3)
        controls.forEachIndexed { i, c ->
            val key = scope + c.name
            val offset = 3 * i
            when (c.kind) {
                "color" -> {
                    val rgb = cfg.optInt(key)
                    data[offset] = Color.red(rgb) / 255f
                    data[offset + 1] = Color.green(rgb) / 255f
                    data[offset + 2] = Color.blue(rgb) / 255f
                }
                "vec3" ->
                    repeat(3) {
                        data[offset + it] =
                            cfg.optDouble(key + "_" + it, (c.defaultValue as DoubleArray)[it])
                                .toFloat()
                    }
                "bool" -> data[offset] = if (cfg.optBoolean(key)) 1f else 0f
                else -> data[offset] = cfg.optDouble(key, 0.0).toFloat()
            }
        }
        return data
    }

    fun baked(cfg: JSONObject): String {
        val raw = values(defaults(cfg))
        return ShaderTweaks.rewrite(
            source,
            controls.mapIndexed { i, c ->
                val x = raw[3 * i]
                val value: Any =
                    when (c.kind) {
                        "bool" -> x > .5f
                        "color",
                        "vec3" -> DoubleArray(3) { raw[3 * i + it].toDouble() }
                        "int",
                        "define-int" -> x.toInt()
                        else -> x.toDouble()
                    }
                c.copy(value = value)
            },
        )
    }

    fun settleClips(names: List<String>): IntArray? {
        val list = meta?.optJSONArray("settleClips") ?: return null
        return IntArray(list.length()) { i ->
            val name = list.getString(i)
            names.indexOf(name).also { require(it >= 0) { "Не найден клип $name" } }
        }
    }

    val supportsSequence: Boolean
        get() = meta?.has("features") == true && enabled("sequence")

    fun hasCompleteGraph(names: List<String>): Boolean =
        listOf("next", "entry", "exit").all { field ->
            val map = meta?.optJSONObject(field)
            map != null && names.all { map.optString(it).isNotEmpty() }
        }

    fun routes(names: List<String>): IntArray {
        if (meta == null) return intArrayOf()
        val ids = names.withIndex().associate { it.value to it.index }
        val links = mutableListOf<Int>()
        for (field in listOf("next", "entry", "exit")) {
            val graph = meta.optJSONObject(field)
            names.forEach { from ->
                val dst = graph?.optString(from).orEmpty()
                links +=
                    if (dst.isEmpty()) -2
                    else if (dst == "-") -1 else requireNotNull(ids[dst]) { "Не найден клип $dst" }
            }
        }
        meta.optJSONArray("via")?.let { routes ->
            repeat(routes.length()) { i ->
                val row = routes.getJSONArray(i)
                require(row.length() == 3)
                repeat(3) { j ->
                    links += requireNotNull(ids[row.getString(j)]) { "Не найден клип в via" }
                }
            }
        }
        return links.toIntArray()
    }
}
