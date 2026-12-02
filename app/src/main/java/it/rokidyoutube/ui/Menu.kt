package it.rokidyoutube.ui

import it.rokidyoutube.input.MenuAction

enum class Screen { HOME, PAUSE, QUEUE, HISTORY, DISPLAY, PLAYBACK, PHONE, INFO, MESSAGE, DOWNLOADS, DOWNLOAD }

/** One menu row. Rows that are not [enabled] are shown but cannot be selected. */
data class Row(val id: String, val label: String, val value: String = "", val enabled: Boolean = true)

data class Page(
    val title: String,
    val rows: List<Row>,
    val lines: List<String> = emptyList(),
    val hint: String = "",
    /** Large lines below the title (the address to open on the phone). */
    val banner: List<String> = emptyList(),
    /** "Display" page: the video stays clearly visible behind, so the effect shows right away. */
    val seeThrough: Boolean = false,
)

sealed class MenuEffect {
    object None : MenuEffect()
    data class Select(val id: String) : MenuEffect()
    /** BACK from the first page (during a video: resume; on the home page: quit). */
    object RootBack : MenuEffect()
    /** Menu/Start button: close everything. */
    object Close : MenuEffect()
}

/** Stack of pages and the selected row in each one. No Android dependencies. */
class MenuController {
    private val stack = ArrayDeque<Screen>()
    private val selection = HashMap<Screen, Int>()

    val screen: Screen? get() = stack.lastOrNull()
    val isOpen get() = stack.isNotEmpty()
    val depth get() = stack.size

    fun open(root: Screen) {
        stack.clear()
        stack.addLast(root)
        selection[root] = 0
    }

    fun push(s: Screen) {
        stack.addLast(s)
        selection[s] = 0
    }

    fun pop() {
        if (stack.size > 1) stack.removeLast()
    }

    fun close() = stack.clear()

    fun selected(rows: List<Row>): Int {
        val s = screen ?: return 0
        if (rows.isEmpty()) return 0
        var i = (selection[s] ?: 0).coerceIn(0, rows.size - 1)
        if (!rows[i].enabled) i = firstEnabled(rows, i, 1) ?: i
        return i
    }

    fun select(id: String, rows: List<Row>) {
        val s = screen ?: return
        val i = rows.indexOfFirst { it.id == id }
        if (i >= 0) selection[s] = i
    }

    fun handle(action: MenuAction, rows: List<Row>): MenuEffect {
        val s = screen ?: return MenuEffect.None
        val current = selected(rows)
        return when (action) {
            MenuAction.NEXT, MenuAction.PREV -> {
                val step = if (action == MenuAction.NEXT) 1 else -1
                firstEnabled(rows, current + step, step)?.let { selection[s] = it }
                MenuEffect.None
            }
            MenuAction.SELECT -> rows.getOrNull(current)?.takeIf { it.enabled }?.let { MenuEffect.Select(it.id) } ?: MenuEffect.None
            MenuAction.BACK -> if (stack.size > 1) {
                stack.removeLast()
                MenuEffect.None
            } else {
                MenuEffect.RootBack
            }
            MenuAction.CLOSE -> MenuEffect.Close
        }
    }

    /** First selectable row starting from [from] in direction [step], wrapping around. */
    private fun firstEnabled(rows: List<Row>, from: Int, step: Int): Int? {
        if (rows.isEmpty()) return null
        var i = Math.floorMod(from, rows.size)
        repeat(rows.size) {
            if (rows[i].enabled) return i
            i = Math.floorMod(i + step, rows.size)
        }
        return null
    }
}
