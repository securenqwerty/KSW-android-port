package dev.ksw

import android.content.Context
import android.graphics.BitmapFactory
import java.io.File
import java.io.OutputStream
import java.nio.channels.FileChannel
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.json.JSONArray
import org.json.JSONObject

private val characterPath = Regex("""Shaders/character-([0-9a-f]{32})\.frag""")
private val coverPath = Regex("""Characters/([0-9a-f]{32})/cover\.png""")

internal fun String.isCharacter() = characterPath.matches(this)

internal fun String.isScene() = this == PHEONY_PATH || isCharacter()

internal fun String.scenePrefix() = if (this == PHEONY_PATH) "pheony:" else "$this:"

private val Context.characters
    get() = File(noBackupFilesDir, "characters")

private fun fileKey(id: String) = "Shaders/character-$id.frag"

internal fun Context.modelFolder(path: String): File {
    if (path == PHEONY_PATH) return sceneDir
    return File(characters, requireNotNull(characterPath.matchEntire(path)).groupValues[1])
}

internal fun Context.characterResource(path: String): File? {
    if (path.isCharacter()) return File(modelFolder(path), "scene.frag")
    val id = coverPath.matchEntire(path)?.groupValues?.get(1) ?: return null
    return File(characters, "$id/cover.png")
}

private fun File.metadata() = JSONObject(resolve("scene.json").readText())

internal fun Context.characterList(): List<Entry> =
    characters
        .listFiles()
        .orEmpty()
        .filter { it.isDirectory && fileKey(it.name).isCharacter() }
        .mapNotNull { folder ->
            runCatching {
                    val meta = folder.metadata()
                    Entry(
                        fileKey(folder.name),
                        meta.getString("name"),
                        "3D · Анимации — " + meta.getJSONArray("clips").length(),
                        "3D",
                        "Characters/${folder.name}/cover.png",
                    )
                }
                .getOrNull()
        }
        .sortedBy { it.name }

private fun JSONArray.strings() = List(length()) { getString(it) }

internal fun Context.modelClips(path: String) =
    if (path == PHEONY_PATH) pheonyClips()
    else modelFolder(path).metadata().getJSONArray("clips").strings()

internal fun Context.modelTextures(path: String) =
    if (path == PHEONY_PATH) PHEONY_TEXTURES.toList()
    else modelFolder(path).metadata().getJSONArray("textures").strings()

internal fun File.mapModel() =
    inputStream().channel.use { it.map(FileChannel.MapMode.READ_ONLY, 0, it.size()) }

// Validate the closed set of filenames before extracting any ZIP entry.
internal fun characterFiles(meta: JSONObject): JSONObject {
    require(meta.getInt("version") == 1 && meta.getString("name").length in 1..80)
    val clips = meta.getJSONArray("clips").strings()
    require(
        clips.size in 1..512 &&
            clips.distinct().size == clips.size &&
            clips.all { it.length in 1..128 }
    )
    val textures = meta.getJSONArray("textures").strings()
    require(textures.size <= 32 && textures == List(textures.size) { "tex$it.webp" })
    val index = meta.getJSONObject("files")
    val names = textures + listOf("scene.frag", "cover.png", "model.kswm")
    require(index.length() == names.size)
    for (name in names) {
        val info = index.getJSONArray(name)
        val limit =
            when (name) {
                "model.kswm" -> 128 * 1024 * 1024
                "scene.frag" -> 16384
                else -> 4 * 1024 * 1024
            }
        require(
            info.getLong(0) in 1L..limit.toLong() &&
                info.getString(1).matches(Regex("[a-f0-9]{64}"))
        )
    }
    return index
}

internal fun Context.commitCharacter(stage: File, meta: JSONObject): String {
    val script = SceneScript(stage.resolve("scene.frag").readText(), "")
    validateSettings(script.defaults(JSONObject()), true)
    script.routes(meta.getJSONArray("clips").strings())
    val textures = meta.getJSONArray("textures").strings()
    var pixels = 0L
    for (file in textures + "cover.png") {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(stage.resolve(file).path, opts)
        require(opts.outWidth in 1..1024 && opts.outHeight in 1..1024)
        pixels += opts.outWidth * opts.outHeight
    }
    require(pixels <= 18_000_000)
    require(
        Native.checkCharacter(
            stage.resolve("model.kswm").mapModel(),
            textures.size,
            meta.getJSONArray("clips").length(),
        )
    ) {
        "Модель не прошла проверку KSWM"
    }
    val index = meta.getJSONObject("files")
    val hashes =
        index.keys().asSequence().sorted().joinToString("") { index.getJSONArray(it).getString(1) }
    val id =
        MessageDigest.getInstance("SHA-256").digest(hashes.toByteArray()).take(16).joinToString(
            ""
        ) {
            "%02x".format(it)
        }
    val key = fileKey(id)
    stage.resolve("scene.json").writeText(meta.toString())
    characters.mkdirs()
    val dest = modelFolder(key)
    if (!dest.exists()) check(stage.renameTo(dest)) { "Не удалось сохранить персонажа" }
    return key
}

internal fun Context.exportCharacter(path: String, output: OutputStream, cfg: JSONObject) {
    val dir = modelFolder(path)
    val meta = dir.metadata()
    val prefix = path.scenePrefix()
    val settings = JSONObject()
    cfg.keys().forEach {
        if (it.startsWith(prefix)) settings.put(it.removePrefix(prefix), cfg.get(it))
    }
    meta.put("settings", settings)
    ZipOutputStream(output.buffered()).use { zip ->
        zip.setLevel(3)
        zip.putNextEntry(ZipEntry("scene.json"))
        zip.write(meta.toString().toByteArray())
        zip.closeEntry()
        for (name in characterFiles(meta).keys()) {
            zip.putNextEntry(ZipEntry(name))
            dir.resolve(name).inputStream().use { it.copyTo(zip, 65536) }
            zip.closeEntry()
        }
    }
}
