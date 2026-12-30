package dev.ksw

// Compatibility with the original, pinned 3D pack.
const val PHEONY_PATH = "Shaders/Pheony_3D.frag"

val PHEONY_TEXTURES =
    arrayOf(
        "Models/Pheony_Body_N.webp",
        "Models/Pheony_Body_D.webp",
        "Models/Pheony_Hair_N.webp",
        "Models/Pheony_Hair_D.webp",
        "Models/Pheony_Weapon_N.webp",
        "Models/Pheony_Weapon_D.webp",
        "Models/Pheony_Face_D.webp",
    )

fun android.content.Context.pheonyClips(): List<String> {
    val names =
        openResource("Models/animations.json").bufferedReader().use {
            org.json.JSONArray(it.readText())
        }
    return List(names.length()) { names.getString(it) }
}
