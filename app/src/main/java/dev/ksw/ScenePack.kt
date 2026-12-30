package dev.ksw

import android.content.Context
import java.io.*
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.json.*

private val Context.updatedScene
    get() = File(noBackupFilesDir, "pheony-v2")
private val Context.originalScene
    get() = File(noBackupFilesDir, "pheony-v1")
internal val Context.sceneVersion
    get() = if (updatedScene.isDirectory) 2 else 1
internal val Context.sceneDir
    get() = if (sceneVersion == 2) updatedScene else originalScene
internal val Context.hasScene
    get() = File(sceneDir, PHEONY_PATH).isFile

internal fun Context.openResource(path: String): InputStream =
    if (path == PHEONY_PATH || path.startsWith("Models/")) File(sceneDir, path).inputStream()
    else characterResource(path)?.inputStream() ?: assets.open(path)

private fun Context.sceneFiles(version: Int) =
    resources
        .openRawResource(if (version == 2) R.raw.scene_files else R.raw.scene_files_v1)
        .bufferedReader()
        .use { JSONObject(it.readText()) }

internal fun validateSettings(settings: JSONObject, character: Boolean = false) {
    for (key in settings.keys()) {
        require(
            if (character) key.matches(Regex("[a-zA-Z0-9_]{1,64}"))
            else key.startsWith("pheony:") && key.length < 64
        )
        when (val v = settings.get(key)) {
            is Boolean -> Unit
            is Number ->
                require(v.toDouble().isFinite() && kotlin.math.abs(v.toDouble()) <= 4294967296.0)
            is String -> require(v.length <= 128)
            is JSONArray ->
                require(
                    v.length() <= 512 &&
                        (0 until v.length()).all {
                            v.get(it) is String && v.getString(it).length <= 128
                        }
                )
            else -> error("Некорректные настройки сцены")
        }
    }
}

// Legacy scenes use pinned assets. Generic packs have a fixed schema and native preflight.
@Synchronized
internal fun Context.installScene(
    input: InputStream,
    onInstalled: (String) -> Unit = {},
): JSONObject? {
    lateinit var index: JSONObject
    val remaining = mutableSetOf<String>()
    val stage = File(noBackupFilesDir, "pheony-staging")
    stage.deleteRecursively()
    check(stage.mkdirs())
    try {
        var manifest: JSONObject? = null
        val buffer = ByteArray(65536)
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val name = zip.nextEntry?.name ?: break
                if (name == "scene.json") {
                    require(manifest == null)
                    val stream = ByteArrayOutputStream()
                    while (true) {
                        val n = zip.read(buffer)
                        if (n < 0) break
                        require(stream.size() + n <= 524288)
                        stream.write(buffer, 0, n)
                    }
                    val meta = JSONObject(stream.toString("UTF-8"))
                    require(
                        meta.optString("scene") == "character" ||
                            (meta.optString("scene") == "pheony" && meta.optInt("version") in 1..2)
                    ) {
                        "Несовместимая версия сцены"
                    }
                    manifest = meta
                    index =
                        if (meta.optString("scene") == "character") characterFiles(meta)
                        else sceneFiles(meta.getInt("version"))
                    remaining.addAll(index.keys().asSequence())
                    continue
                }
                require(manifest != null && remaining.remove(name)) {
                    "Неизвестный файл в пакете сцены"
                }
                val info = index.getJSONArray(name)
                val dest = File(stage, name)
                dest.parentFile!!.mkdirs()
                val digest = MessageDigest.getInstance("SHA-256")
                var left = info.getInt(0)
                dest.outputStream().buffered().use { out ->
                    while (true) {
                        val n = zip.read(buffer)
                        if (n < 0) break
                        left -= n
                        require(left >= 0) { "Превышен размер файла сцены" }
                        digest.update(buffer, 0, n)
                        out.write(buffer, 0, n)
                    }
                }
                val hash = digest.digest().joinToString("") { "%02x".format(it) }
                require(left == 0 && hash == info.getString(1)) {
                    "Данные сцены повреждены или несовместимы"
                }
            }
        }
        val meta = requireNotNull(manifest) { "Отсутствует scene.json" }
        require(remaining.isEmpty()) { "Неполный пакет сцены" }
        val settings = meta.optJSONObject("settings")
        if (meta.optString("scene") == "character") {
            settings?.let { validateSettings(it, true) }
            onInstalled(commitCharacter(stage, meta))
            return settings
        }
        settings?.let { validateSettings(it) }
        val version = meta.getInt("version")
        if (!hasScene || version > sceneVersion) {
            val dest = if (version == 2) updatedScene else originalScene
            if (dest.exists()) check(dest.deleteRecursively())
            check(stage.renameTo(dest)) { "Не удалось установить сцену" }
            if (version == 2) originalScene.deleteRecursively()
        }
        onInstalled(PHEONY_PATH)
        return settings
    } finally {
        stage.deleteRecursively()
    }
}

@Synchronized
internal fun Context.exportScene(output: OutputStream, options: JSONObject) {
    val settings = JSONObject()
    options.keys().forEach { if (it.startsWith("pheony:")) settings.put(it, options.get(it)) }
    validateSettings(settings)
    val version = sceneVersion
    val meta = JSONObject().put("scene", "pheony").put("version", version).put("settings", settings)
    ZipOutputStream(output.buffered()).use { zip ->
        zip.setLevel(3)
        zip.putNextEntry(ZipEntry("scene.json"))
        zip.write(meta.toString().toByteArray())
        zip.closeEntry()
        for (name in sceneFiles(version).keys()) {
            zip.putNextEntry(ZipEntry(name))
            openResource(name).use { it.copyTo(zip, 65536) }
            zip.closeEntry()
        }
    }
}
