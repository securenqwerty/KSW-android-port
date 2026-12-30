package dev.ksw

import android.content.res.ColorStateList
import android.graphics.Rect
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.*
import androidx.core.widget.doAfterTextChanged
import org.json.JSONObject

internal fun MainActivity.clipStepper(center: View, go: (Int) -> Unit) =
    row().apply {
        fun arrow(direction: Int) =
            icon(
                    Symbol.NEXT,
                    if (direction < 0) "Предыдущая анимация" else "Следующая анимация",
                    ink = mint,
                ) {
                    go(direction)
                }
                .apply { if (direction < 0) rotation = 180f }
        add(arrow(-1), 48.dp, 48.dp)
        add(center, 0, WRAP_CONTENT, 1f, 6)
        add(arrow(1), 48.dp, 48.dp, gap = 6)
    }

// Preview a copy of the draft. Browsing never edits the shuffle pool or the sequence.
internal fun MainActivity.pickClip(
    parent: View,
    names: List<String>,
    key: String,
    draft: JSONObject,
    initial: String,
    pool: Set<String>? = null,
    confirm: String = "Выбрать",
    commit: (Set<String>) -> Unit,
) {
    val selected = pool?.toMutableSet() ?: mutableSetOf(initial)
    var cursor = names.indexOf(initial).coerceAtLeast(0)
    val list = col()
    val search = field("Поиск анимации")
    val title =
        label("", 14, white, true).apply {
            gravity = Gravity.CENTER
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
    val counter = label("", 12, mint).apply { gravity = Gravity.CENTER }
    val center =
        col().apply {
            add(title)
            add(counter)
        }
    var visible = names.indices.toList()
    val rows = mutableListOf<CompoundButton>()
    val empty = label("Нет совпадений", 14, muted).apply { pad(4, 12) }
    fun preview(index: Int) {
        val sample =
            JSONObject(draft.toString())
                .put(key + "Sequence", false)
                .put(key + "Random", false)
                .put(key + "Repeat", true)
                .put(key + "Clip", names[index])
        player.updateOptions(sample)
    }
    fun show(index: Int, reveal: Boolean = false) {
        val old = cursor
        cursor = index
        if (pool == null) rows.getOrNull(old)?.isChecked = false
        if (pool == null && index >= 0) {
            selected.clear()
            selected.add(names[index])
            rows[index].isChecked = true
        }
        rows.getOrNull(old)?.background = null
        val active = rows.getOrNull(index)
        active?.background = bg(secondaryContainer, 12)
        title.text = names.getOrNull(index)?.replace('_', ' ') ?: "Нет совпадений"
        val pos = visible.indexOf(index) + 1
        counter.text =
            "$pos / ${visible.size}" + if (pool != null) "  ·  Выбрано ${selected.size}" else ""
        if (active != null) {
            preview(index)
            if (reveal)
                active.post {
                    if (index == cursor)
                        active.requestRectangleOnScreen(
                            Rect(0, 0, active.width, active.height),
                            true,
                        )
                }
        }
    }
    val header =
        clipStepper(center) { dir ->
            if (visible.isNotEmpty()) {
                val at = visible.indexOf(cursor)
                show(visible[(at + dir + visible.size) % visible.size], true)
            }
        }
    names.forEachIndexed { i, name ->
        val item: CompoundButton = if (pool == null) RadioButton(this) else CheckBox(this)
        item.apply {
            text = name.replace('_', ' ')
            isChecked = name in selected
            setTextColor(white)
            minHeight = 48.dp
            buttonTintList = ColorStateList.valueOf(mint)
            setOnClickListener {
                if (pool != null) {
                    if (isChecked) selected.add(name) else selected.remove(name)
                }
                show(i)
            }
        }
        rows.add(item)
        list.add(item, MATCH_PARENT, WRAP_CONTENT)
    }
    list.add(empty)
    empty.visibility = View.GONE
    search.doAfterTextChanged { text ->
        val query = text.toString().replace('_', ' ').trim()
        visible = names.indices.filter { rows[it].text.contains(query, true) }
        rows.forEach {
            it.visibility = if (it.text.contains(query, true)) View.VISIBLE else View.GONE
        }
        empty.visibility = if (visible.isEmpty()) View.VISIBLE else View.GONE
        for (i in listOf(0, 2)) header.getChildAt(i).apply {
            isEnabled = visible.size > 1
            alpha = if (isEnabled) 1f else 0.4f
        }
        show(if (cursor in visible) cursor else visible.firstOrNull() ?: -1, true)
    }
    val behind = parent.rootView
    val picker =
        dialog("Анимации", list, confirm, compact = true, heading = header, pinned = search) {
            require(selected.isNotEmpty()) { "Выберите хотя бы одну анимацию" }
            require(pool != null || cursor >= 0) { "Нет совпадений" }
            commit(selected)
        }
    behind.alpha = 0f
    picker.setOnDismissListener {
        behind.alpha = 1f
        if (parent.isAttachedToWindow) player.updateOptions(draft)
    }
    show(cursor, true)
}
