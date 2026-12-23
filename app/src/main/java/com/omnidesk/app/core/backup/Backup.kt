package com.omnidesk.app.core.backup

import android.content.Context
import android.net.Uri
import com.omnidesk.app.core.database.AppDatabase
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** One JSON file holding every row of every table. */
class Backup @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: AppDatabase,
) {
    // Parents come before children so that foreign keys are satisfied on restore.
    private val tables = listOf(
        "ledger_entries", "payments", "trips", "trip_members", "trip_expenses",
        "expense_shares", "notes", "documents", "calendar_events",
    )

    suspend fun export(uri: Uri) = withContext(Dispatchers.IO) {
        val data = database.backupDao().read(tables)
        context.contentResolver.openOutputStream(uri, "wt").use {
            requireNotNull(it).write(JSONObject().put("version", 1).put("tables", data).toString().toByteArray())
        }
    }

    /** Replaces everything. The whole restore is one transaction, so a bad file changes nothing. */
    suspend fun restore(uri: Uri) = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(uri).use { requireNotNull(it).readBytes().decodeToString() }
        val root = JSONObject(text)
        require(root.getInt("version") == 1) { "Not an OmniDesk backup" }
        database.backupDao().replace(tables, root.getJSONObject("tables"))
    }
}
