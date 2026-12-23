package com.omnidesk.app.feature.notes.domain

data class Note(
    val id: Long = 0,
    val title: String = "",
    val body: String = "",
    val category: String = "",
    val pinned: Boolean = false,
    val isChecklist: Boolean = false,
    val updatedAt: Long = 0,
    val color: Int = 0,
    val archived: Boolean = false,
)

data class CheckItem(val done: Boolean, val text: String)

/** A checklist is stored in the note body as one "[x] text" or "[ ] text" per line, so search covers it. */
fun parseChecklist(body: String): List<CheckItem> =
    if (body.isEmpty()) emptyList() else body.split('\n').map {
        when {
            it.startsWith("[x] ") -> CheckItem(true, it.drop(4))
            it.startsWith("[ ] ") -> CheckItem(false, it.drop(4))
            else -> CheckItem(false, it)
        }
    }

fun formatChecklist(items: List<CheckItem>): String =
    items.joinToString("\n") { (if (it.done) "[x] " else "[ ] ") + it.text }

/** Turns a checklist body back into plain text. */
fun plainText(body: String): String = parseChecklist(body).joinToString("\n") { it.text }
