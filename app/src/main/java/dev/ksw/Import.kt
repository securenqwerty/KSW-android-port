package dev.ksw

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import java.io.*
import java.net.URL
import java.util.UUID
import javax.net.ssl.HttpsURLConnection
import org.json.*

internal fun InputStream.limited(max: Int = 2_000_000): ByteArray = use { stream ->
    val bytes = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val n = stream.read(buffer)
        if (n < 0) break
        require(bytes.size() + n <= max) { "Слишком большой файл" }
        bytes.write(buffer, 0, n)
    }
    bytes.toByteArray()
}

private fun MainActivity.runIo(task: () -> Unit) {
    executor.execute {
        runCatching(task).onFailure { e -> runOnUiThread { toast(e.message ?: "Ошибка чтения") } }
    }
}

private fun presetTextures(preset: JSONObject?): Set<String> =
    if (preset == null) emptySet()
    else
        buildSet {
            preset.keys().forEach { k ->
                val v = preset.optString(k)
                if (k.startsWith(":t") && v.startsWith("local-") && '/' !in v) add(v)
            }
        }

private fun MainActivity.deleteUnusedTextures(candidates: Set<String>) {
    if (candidates.isEmpty()) return
    val referenced = buildSet {
        cfg.keys().forEach { k ->
            val v = cfg.optString(k)
            if (v.startsWith("local-") && '/' !in v) add(v)
        }
    }
    candidates.forEach { name ->
        if (name.startsWith("local-") && '/' !in name && name !in referenced) {
            File(filesDir, name).delete()
        }
    }
}

private fun MainActivity.findUserShaders(name: String): List<Entry> {
    val target = name.trim()
    return prefs
        .getStringSet("custom", emptySet())!!
        .map { Entry(it, prefs.getString("name:$it", it)!!, "", "Мои") }
        .filter { it.name.trim().equals(target, ignoreCase = true) }
}

private fun MainActivity.commitShader(
    path: String,
    name: String,
    code: Array<String>,
    preset: JSONObject? = null,
    linked: Uri? = null,
    overwriteExisting: Boolean = false,
) {
    val oldTextures =
        if (overwriteExisting)
            buildSet {
                cfg.keys().forEach { k ->
                    if (k.startsWith("$path:t")) {
                        val v = cfg.optString(k)
                        if (v.startsWith("local-") && '/' !in v) add(v)
                    }
                }
            }
        else emptySet()
    val editor = prefs.edit()
    if (linked != null) editor.putString("watch:$path", linked.toString())
    else if (overwriteExisting) unlink(path)
    if (overwriteExisting) {
        code.forEachIndexed { i, v ->
            val passPath = path.removeSuffix(".frag") + suffix[i] + ".frag"
            editor.putString("base:$passPath", v)
        }
        cfg.keys().asSequence().toList().filter { it.startsWith("$path:v") }.forEach {
            cfg.remove(it)
        }
    }
    editor.apply()
    saveSource(path, name, code)
    preset?.let { p -> p.keys().forEach { k -> cfg.put(if (k.startsWith(":")) path + k else k, p.get(k)) } }
    if (preset != null || overwriteExisting) saveOptions()
    if (overwriteExisting) deleteUnusedTextures(oldTextures)
    items = library()
    if (overwriteExisting) toast("Шейдер «$name» обновлён")
    preview(items.first { it.path == path })
}

private fun MainActivity.promptNewShaderName(
    initialName: String,
    code: Array<String>,
    preset: JSONObject?,
    linked: Uri?,
) {
    val nameInput =
        field("Название").apply {
            setText(initialName)
            setSelection(text.length)
        }
    val box = col()
    box.add(label("Придумайте другое название для отдельной копии.", 14, muted))
    box.add(nameInput, gap = 10)
    var consumed = false
    val d =
        dialog("Новое название", box, confirm = "Создать") {
            val next = nameInput.text.toString().trim()
            require(next.isNotEmpty()) { "Введите название" }
            require(findUserShaders(next).isEmpty()) { "Шейдер с таким названием уже есть" }
            consumed = true
            commitShader(
                "Shaders/user-" + UUID.randomUUID() + ".frag",
                next,
                code,
                preset,
                linked,
                overwriteExisting = false,
            )
        }
    d.setOnDismissListener { if (!consumed) deleteUnusedTextures(presetTextures(preset)) }
}

private fun MainActivity.addShader(
    name: String,
    code: Array<String>,
    preset: JSONObject? = null,
    linked: Uri? = null,
) {
    val cleanName = name.trim().ifBlank { "Мой шейдер" }
    require("mainImage" in code[4]) { "Нет функции mainImage в Image" }
    runOnUiThread {
        val matches = findUserShaders(cleanName)
        if (matches.isEmpty()) {
            commitShader(
                "Shaders/user-" + UUID.randomUUID() + ".frag",
                cleanName,
                code,
                preset,
                linked,
                overwriteExisting = false,
            )
            return@runOnUiThread
        }
        val existing = matches.firstOrNull { it.path == current?.path } ?: matches.first()
        var consumed = false
        val body = col()
        lateinit var sheet: android.app.Dialog
        body.add(
            label(
                "Шейдер «${existing.name}» уже есть в «Мои». Обновить существующий или создать отдельный?",
                14,
                muted,
            )
        )
        listOf("Обновить существующий", "Создать отдельный").forEachIndexed { idx, caption ->
            val line =
                row().apply {
                    pad(16, 12)
                    minimumHeight = 56.dp
                    background =
                        android.graphics.drawable.RippleDrawable(
                            android.content.res.ColorStateList.valueOf(rippleColor),
                            bg(
                                if (idx == 0) secondaryContainer else surfaceContainer,
                                16,
                                if (idx == 0) android.graphics.Color.TRANSPARENT
                                else outlineVariant,
                                if (idx == 0) 0 else 1,
                            ),
                            bg(0xffffffff.toInt(), 16),
                        )
                    elastic()
                    openOnClick {
                        consumed = true
                        sheet.dismiss()
                        if (idx == 0) {
                            commitShader(
                                existing.path,
                                existing.name,
                                code,
                                preset,
                                linked,
                                overwriteExisting = true,
                            )
                        } else {
                            promptNewShaderName(cleanName, code, preset, linked)
                        }
                    }
                }
            line.add(
                label(
                    caption,
                    16,
                    if (idx == 0) onSecondaryContainer else onSurface,
                    idx == 0,
                ),
                0,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                1f,
            )
            line.add(
                android.widget.ImageView(this).apply {
                    setImageDrawable(
                        Glyph(
                            Symbol.NEXT,
                            if (idx == 0) onSecondaryContainer else onSurfaceVariant,
                        )
                    )
                },
                20.dp,
                20.dp,
                gap = 6,
            )
            body.add(line, gap = if (idx == 0) 12 else 8)
        }
        sheet = dialog("Шейдер уже есть", body)
        sheet.setOnDismissListener { if (!consumed) deleteUnusedTextures(presetTextures(preset)) }
    }
}

private fun MainActivity.importShadertoy(initialId: String = "") {
    val box = col()
    val url = field("Ссылка или ID Shadertoy").apply { setText(initialId) }
    val key = field("Ключ API Shadertoy").apply { inputType = 129 }
    box.add(url)
    box.add(key, gap = 8)
    box.add(
        label(
            "Для загрузки нужен личный ключ API. Он не сохраняется. Внешние текстуры назначаются отдельно через «Ещё».",
            14,
            muted,
        ),
        gap = 8,
    )
    dialog("Shadertoy", box) {
        val id = url.text.toString().substringBefore('?').trimEnd('/').substringAfterLast('/')
        val token = key.text.toString()
        require(id.matches(Regex("[a-zA-Z0-9]{6}")) && token.isNotBlank()) { "Проверьте ID и ключ" }
        runIo {
            val connection =
                URL("https://www.shadertoy.com/api/v1/shaders/$id?key=" + Uri.encode(token))
                    .openConnection() as HttpsURLConnection
            connection.connectTimeout = 10000
            connection.readTimeout = 15000
            connection.instanceFollowRedirects = false
            val json =
                try {
                    runCatching { JSONObject(String(connection.inputStream.limited())) }.getOrNull()
                } finally {
                    connection.disconnect()
                }
            val (name, code) =
                shadertoy(json ?: error("Не удалось получить шейдер. Проверьте доступ к API."))
            if (id == "3dsGzs") {
                require(code[0].isNotBlank()) { "В ответе Shadertoy нет Buffer A" }
            }
            addShader(name, code)
        }
    }
}

fun MainActivity.importMenu() {
    val menu =
        arrayOf(
            "Файлы .frag, .glsl, JSON или ZIP",
            "Shadertoy по ссылке",
            "Вставить GLSL",
            "Связать файл .frag с автообновлением",
        )
    fun choose(i: Int) {
        when (i) {
            0 ->
                startActivityForResult(
                    Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        type = "*/*"
                        addCategory(Intent.CATEGORY_OPENABLE)
                        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                    },
                    10,
                )
            1 -> importShadertoy()
            3 ->
                startActivityForResult(
                    Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        type = "*/*"
                        addCategory(Intent.CATEGORY_OPENABLE)
                        addFlags(
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                        )
                    },
                    12,
                )
            else -> {
                val name = field("Название")
                val source =
                    field("void mainImage…").apply {
                        setSingleLine(false)
                        minLines = 8
                        maxLines = 16
                    }
                dialog(
                    "Новый шейдер",
                    col().apply {
                        add(name)
                        add(source, gap = 10)
                    },
                ) {
                    addShader(
                        name.text.toString().ifBlank { "Мой шейдер" },
                        Array(6) { if (it == 4) source.text.toString() else "" },
                    )
                }
            }
        }
    }
    menuSheet("Импорт", menu) { choose(it) }
}

internal fun MainActivity.togglePlaylist(e: Entry) {
    val list = if (e.path in playlist) playlist - e.path else playlist + e.path
    prefs.edit().putString("playlist", JSONArray(list).toString()).apply()
    toast("В плейлисте • ${list.size}")
}

fun MainActivity.more(e: Entry) {
    val scene = e.path.isScene()
    val custom = scene || e.path.startsWith("Shaders/user-")
    val menu =
        arrayOf(
            if (e.path in playlist) "Убрать из плейлиста" else "В плейлист",
            if (scene) "Экспорт сцены ZIP" else "Текстуры",
            *if (scene) emptyArray<String>() else arrayOf("Экспорт пресета JSON"),
            if (custom) "Удалить шейдер" else "Восстановить оригинал",
            "Об авторах",
            *if (e.path == "Shaders/Simple.frag") arrayOf("Импортировать 3dsGzs из Shadertoy")
            else emptyArray(),
        )
    val exportMenu =
        when {
            !scene -> menu + "Экспорт для KDE"
            source(e.path)[4].contains("// @ksw-scene ") -> menu + "Экспорт фона для KDE"
            else -> menu
        }
    menuSheet(e.name, exportMenu) { i ->
        if (i == menu.size) {
            if (Shader(this, e.path, cfg).textures.any { it.startsWith("local-") }) {
                toast("Для KDE замените локальные текстуры на ресурсы KDE или отключите их")
                return@menuSheet
            }
            startActivityForResult(
                Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    type = "application/json"
                    putExtra(Intent.EXTRA_TITLE, e.name + ".kde.json")
                    addCategory(Intent.CATEGORY_OPENABLE)
                },
                14,
            )
            return@menuSheet
        }
        if (scene && i == 1) {
            startActivityForResult(
                Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    type = "application/zip"
                    putExtra(
                        Intent.EXTRA_TITLE,
                        if (e.path.isCharacter()) e.name.replace("/", "-") + ".ksw.zip"
                        else "Pheony-3D.ksw.zip",
                    )
                    addCategory(Intent.CATEGORY_OPENABLE)
                },
                13,
            )
            return@menuSheet
        }
        when (if (scene && i >= 2) i + 1 else i) {
            0 -> togglePlaylist(e)
            1 -> {
                val model = Shader(this, e.path, cfg)
                menuSheet(
                    "Текстуры",
                    Array(4) {
                        "$it  ·  " + model.textures[it].substringAfterLast('/').ifBlank { "Нет" }
                    },
                ) { slot ->
                    val names =
                        listOf("Из файла…", "Отключить", "Авто") +
                            assets.list("Resources").orEmpty().filter {
                                it.endsWith("png") || it.endsWith("jpg")
                            }
                    menuSheet("Текстура $slot", names.toTypedArray()) { n ->
                        val key = e.path + ":t$slot"
                        if (n == 0)
                            startActivityForResult(
                                Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                                    type = "image/*"
                                    addCategory(Intent.CATEGORY_OPENABLE)
                                },
                                20 + slot,
                            )
                        else {
                            if (n == 2) cfg.remove(key)
                            else cfg.put(key, if (n == 1) "" else "Resources/" + names[n])
                            saveOptions()
                        }
                    }
                }
            }
            2 ->
                startActivityForResult(
                    Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                        type = "application/json"
                        putExtra(Intent.EXTRA_TITLE, e.name + ".json")
                        addCategory(Intent.CATEGORY_OPENABLE)
                    },
                    11,
                )
            3 ->
                dialog(
                    menu[i],
                    label(
                        if (scene)
                            "Будут удалены модель и настройки сцены. Чтобы сохранить их, сначала экспортируйте ZIP."
                        else "Локальные правки будут потеряны."
                    ),
                    confirm = if (custom) "Удалить" else "Восстановить",
                ) {
                    if (scene)
                        check(modelFolder(e.path).deleteRecursively()) {
                            "Не удалось удалить сцену"
                        }
                    val editor = prefs.edit()
                    suffix.forEach {
                        val passPath = e.path.removeSuffix(".frag") + it + ".frag"
                        editor.remove("edit:" + passPath).remove("base:" + passPath)
                    }
                    cfg.keys()
                        .asSequence()
                        .toList()
                        .filter {
                            it.startsWith(e.path + ":") ||
                                (scene && it.startsWith(e.path.scenePrefix()))
                        }
                        .forEach { cfg.remove(it) }
                    if (custom) {
                        unlink(e.path)
                        editor
                            .putStringSet(
                                "custom",
                                prefs.getStringSet("custom", emptySet())!! - e.path,
                            )
                            .remove("base:" + e.path)
                            .remove("name:" + e.path)
                        editor
                            .putStringSet("favorites", favorites - e.path)
                            .putString("playlist", JSONArray(playlist - e.path).toString())
                        if (prefs.getString("active", "") == e.path)
                            editor.putString("active", DEFAULT)
                        current = null
                    }
                    editor.putLong("revision", System.nanoTime()).apply()
                    saveOptions()
                    refresh()
                }

            5 -> importShadertoy("3dsGzs")
            else ->
                dialog(
                    "Shader Wallpaper",
                    label(
                        "KDE Shader Wallpaper • y4my4my4m и соавторы\ngithub.com/y4my4my4m/kde-shader-wallpaper\n\n" +
                            e.name +
                            " • " +
                            e.author +
                            "\n\nЛицензии шейдеров указаны в исходном коде.\n\n" +
                            assets.open("LICENSE").bufferedReader().use { it.readText() },
                        14,
                    ),
                )
        }
    }
}

private fun MainActivity.texture(data: ByteArray): String {
    val options = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    android.graphics.BitmapFactory.decodeByteArray(data, 0, data.size, options)
    require(
        options.outWidth in 1..4096 &&
            options.outHeight in 1..4096 &&
            options.outWidth * options.outHeight <= 4194304
    ) {
        "Допустимо до 4 Мп"
    }
    val name = "local-" + UUID.randomUUID()
    File(filesDir, name).writeBytes(data)
    return name
}

fun MainActivity.receive(request: Int, intent: Intent) {
    val clip = intent.clipData
    val uris =
        if (clip != null) List(clip.itemCount) { clip.getItemAt(it).uri }
        else listOfNotNull(intent.data)
    if (uris.isEmpty() || uris.any { it.scheme != "content" }) return
    val e = current
    val options = JSONObject(cfg.toString())
    runIo {
        val uri = uris.first()
        when {
            request in 20..23 && e != null -> {
                val name = texture(contentResolver.openInputStream(uri)!!.limited(6_000_000))
                runOnUiThread {
                    cfg.put(e.path + ":t" + (request - 20), name)
                    saveOptions()
                }
            }
            request == 13 && e != null -> {
                runOnUiThread { toast("Экспорт сцены…") }
                contentResolver.openOutputStream(uri, "wt")!!.use {
                    if (e.path.isCharacter()) exportCharacter(e.path, it, options)
                    else exportScene(it, options)
                }
                runOnUiThread { toast("Сцена и настройки экспортированы") }
            }
            request == 14 && e != null -> {
                val json = Shader(this, e.path, options).desktopPreset(e.name)
                contentResolver.openOutputStream(uri, "wt")!!.bufferedWriter().use {
                    it.write(json.toString(2))
                }
                runOnUiThread { toast("Пресет KDE сохранён") }
            }
            request == 11 && e != null -> {
                val preset = JSONObject()
                options.keys().forEach { k ->
                    if (k.startsWith(e.path + ":") || ':' !in k) {
                        val key = k.removePrefix(e.path)
                        val v = options.get(k)
                        if (
                            key.startsWith(":t") &&
                                v.toString().startsWith("local-") &&
                                '/' !in v.toString()
                        )
                            preset.put(
                                key,
                                "data:" +
                                    Base64.encodeToString(
                                        File(filesDir, v.toString()).readBytes(),
                                        Base64.NO_WRAP,
                                    ),
                            )
                        else preset.put(key, v)
                    }
                }
                val json =
                    JSONObject()
                        .put("shaderConfig", Shader(this, e.path, options).kdeConfig())
                        .put("version", 2)
                        .put("ksw", 1)
                        .put("name", e.name)
                        .put("code", JSONArray(source(e.path).toList()))
                        .put("settings", preset)
                contentResolver.openOutputStream(uri, "wt")!!.bufferedWriter().use {
                    it.write(json.toString(2))
                }
                runOnUiThread { toast("Пресет сохранён") }
            }
            request == 10 || request == 12 -> {
                require(uris.size <= 6) { "Выберите один шейдер с его буферами" }
                val files =
                    uris.associate { u ->
                        val name =
                            contentResolver
                                .query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                                ?.use { if (it.moveToFirst()) it.getString(0) else null }
                                ?: "Image.frag"
                        name to
                            contentResolver.openInputStream(u)!!.buffered().use { input ->
                                if (request == 10 && uris.size == 1) {
                                    input.mark(4)
                                    val archive =
                                        input.read() == 80 &&
                                            input.read() == 75 &&
                                            input.read() == 3 &&
                                            input.read() == 4
                                    input.reset()
                                    if (archive) {
                                        runOnUiThread { toast("Проверка и установка сцены…") }
                                        var installed = PHEONY_PATH
                                        val settings = installScene(input) { installed = it }
                                        val prefix = installed.scenePrefix()
                                        runOnUiThread {
                                            if (settings != null) {
                                                cfg.keys()
                                                    .asSequence()
                                                    .toList()
                                                    .filter { it.startsWith(prefix) }
                                                    .forEach { cfg.remove(it) }
                                                settings.keys().forEach {
                                                    cfg.put(
                                                        if (installed.isCharacter()) prefix + it
                                                        else it,
                                                        settings.get(it),
                                                    )
                                                }
                                                prefs
                                                    .edit()
                                                    .putString("options", cfg.toString())
                                                    .apply()
                                            }
                                            prefs
                                                .edit()
                                                .putLong("revision", System.nanoTime())
                                                .apply()
                                            items = library()
                                            preview(items.first { it.path == installed })
                                        }
                                        return@runIo
                                    }
                                }
                                String(
                                    input.limited(
                                        if (name.endsWith(".json", true)) 36_000_000 else 2_000_000
                                    )
                                )
                            }
                    }
                if (files.keys.first().endsWith(".json", true)) {
                    val text = files.values.first().trim()
                    val root =
                        if (text.startsWith("[")) JSONArray(text).getJSONObject(0)
                        else JSONObject(text)
                    if (root.optInt("ksw") == 1) {
                        val preset = root.getJSONObject("settings")
                        val allowed =
                            setOf(
                                "scale",
                                "bias",
                                "speed",
                                "fps",
                                "limit",
                                "dither",
                                "hdr",
                                "gain",
                                "window",
                                "parallax",
                                "tilt",
                                "touch",
                                "still",
                            )
                        preset.keys().asSequence().toList().forEach { k ->
                            if (k.startsWith(":t") && preset.optString(k).startsWith("data:"))
                                preset.put(
                                    k,
                                    texture(
                                        Base64.decode(preset.getString(k).drop(5), Base64.DEFAULT)
                                    ),
                                )
                            else if (
                                k !in allowed &&
                                    !k.matches(Regex(":(adapt|r[0-9]+|t[0-3]|v[a-zA-Z0-9_]+)"))
                            )
                                preset.remove(k)
                        }
                        addShader(
                            root.getString("name"),
                            Array(6) { root.getJSONArray("code").getString(it) },
                            preset,
                        )
                    } else if (
                        root.has("shaderConfig") || root.has("shaderPath") || root.has("shaderCode")
                    ) {
                        val (code, preset) = readKde(root)
                        addShader(root.optString("name", "KDE"), code, preset)
                    } else {
                        val (name, code) = shadertoy(root)
                        addShader(name, code)
                    }
                } else {
                    val base =
                        files.keys
                            .map { it.substringBeforeLast('.') }
                            .singleOrNull { n ->
                                suffix.none { it.isNotEmpty() && n.endsWith(it, true) }
                            } ?: error("Нужен один основной файл .frag")
                    val code =
                        Array(6) { i ->
                            files.entries
                                .firstOrNull {
                                    it.key.substringBeforeLast('.').equals(base + suffix[i], true)
                                }
                                ?.value
                                .orEmpty()
                        }
                    if (request == 12) {
                        require("mainImage" in code[4]) { "Выберите основной файл шейдера" }
                        contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION,
                        )
                        addShader(base, code, linked = uri)
                    } else addShader(base, code)
                }
            }
        }
    }
}

fun MainActivity.unlink(path: String) {
    val uri = prefs.getString("watch:$path", null) ?: return
    prefs.edit().remove("watch:$path").apply()
    if (prefs.all.none { it.key.startsWith("watch:") && it.value == uri }) {
        runCatching {
            contentResolver.releasePersistableUriPermission(
                Uri.parse(uri),
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
    }
}
