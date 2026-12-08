package com.aiappbuilder.mobile.data.editor

/** In-memory text of one open file with undo/redo. Holds whole-text snapshots, bounded by count and total size. */
class EditorBuffer(initial: String, private val maxSteps: Int = 100, private val maxChars: Long = 6_000_000L) {
    var text: String = initial
        private set
    var savedText: String = initial
        private set

    private val undoStack = ArrayDeque<String>()
    private val redoStack = ArrayDeque<String>()
    private var undoChars = 0L

    val isDirty: Boolean get() = text != savedText
    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    private var lastCoalesced = false

    /** [coalesce] = true merges quick typing into the previous undo step. */
    fun edit(newText: String, coalesce: Boolean = false) {
        if (newText == text) return
        if (!(coalesce && lastCoalesced)) pushUndo(text)
        lastCoalesced = coalesce
        redoStack.clear()
        text = newText
    }

    fun undo(): Boolean {
        lastCoalesced = false
        val prev = undoStack.removeLastOrNull() ?: return false
        undoChars -= prev.length
        redoStack.addLast(text)
        text = prev
        return true
    }

    fun redo(): Boolean {
        lastCoalesced = false
        val next = redoStack.removeLastOrNull() ?: return false
        pushUndo(text)
        text = next
        return true
    }

    fun markSaved() { savedText = text }

    /** Replaces text from outside (e.g. restored version) while keeping it undoable. */
    fun replaceAll(newText: String) = edit(newText)

    private fun pushUndo(value: String) {
        undoStack.addLast(value)
        undoChars += value.length
        while (undoStack.size > maxSteps || (undoChars > maxChars && undoStack.size > 1)) {
            undoChars -= undoStack.removeFirst().length
        }
    }
}
