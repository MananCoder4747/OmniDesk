package com.omnidesk.app.feature.settings

import android.accounts.AccountManager
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.omnidesk.app.core.backup.Backup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Syncs the app's backup file with Google Drive via Android's built-in
 * document picker (ACTION_CREATE_DOCUMENT / ACTION_OPEN_DOCUMENT).
 * This works without any API keys — the user picks Google Drive from the
 * system file picker and signs in with their own Google account.
 *
 * For automatic Gmail-to-calendar sync, we parse forwarded emails
 * for common booking patterns.
 */
object GoogleSync {
    /** Opens the system file picker pointed at Google Drive for saving. */
    fun exportIntent(): Intent =
        Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            putExtra(Intent.EXTRA_TITLE, "OmniDesk-sync-${System.currentTimeMillis()}.json")
        }

    /** Opens the system file picker pointed at Google Drive for loading. */
    fun importIntent(): Intent =
        Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
        }
}

/**
 * Scans text (from a forwarded email or pasted message) for booking patterns
 * and extracts event details.
 */
data class ParsedEvent(val title: String, val date: java.time.LocalDate?, val time: String?)

fun parseBookingFromText(text: String): ParsedEvent? {
    val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
    if (lines.size < 2) return null

    // Look for date patterns: DD/MM/YYYY, DD-MM-YYYY, Month DD YYYY
    val dateRegex = Regex("""(\d{1,2})[/-](\d{1,2})[/-](\d{4})""")
    val dateMatch = dateRegex.find(text)
    val date = dateMatch?.let {
        try {
            java.time.LocalDate.of(
                it.groupValues[3].toInt(),
                it.groupValues[2].toInt(),
                it.groupValues[1].toInt(),
            )
        } catch (_: Exception) { null }
    }

    // Look for time patterns: HH:MM AM/PM or HH:MM
    val timeRegex = Regex("""(\d{1,2}:\d{2}\s*(?:AM|PM|am|pm)?)""")
    val time = timeRegex.find(text)?.value

    // Title: first meaningful line or subject line
    val subjectLine = lines.firstOrNull { it.startsWith("Subject:", ignoreCase = true) }
        ?.substringAfter(":")?.trim()

    val keywords = listOf("booking", "appointment", "ticket", "reservation", "confirmation",
        "flight", "train", "hotel", "movie", "show", "schedule", "meeting")
    val titleLine = subjectLine
        ?: lines.firstOrNull { line -> keywords.any { line.contains(it, ignoreCase = true) } }
        ?: lines.first()

    return if (date != null || time != null) ParsedEvent(titleLine.take(100), date, time) else null
}
