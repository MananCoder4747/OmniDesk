package com.omnidesk.app.core.backup

import androidx.room3.Dao
import androidx.room3.Transaction
import androidx.room3.Query
import com.omnidesk.app.feature.khata.data.ExpenseEntity
import com.omnidesk.app.feature.khata.data.LedgerEntryEntity
import com.omnidesk.app.feature.khata.data.MemberEntity
import com.omnidesk.app.feature.khata.data.PaymentEntity
import com.omnidesk.app.feature.khata.data.ShareEntity
import com.omnidesk.app.feature.khata.data.TripEntity
import com.omnidesk.app.feature.notes.data.NoteEntity
import com.omnidesk.app.feature.office.data.DocumentEntity
import androidx.room3.Insert
import com.omnidesk.app.feature.khata.domain.LedgerType
import com.omnidesk.app.feature.calendar.data.EventEntity
import com.omnidesk.app.feature.office.data.DocumentType
import org.json.JSONArray
import org.json.JSONObject

@Dao
interface BackupDao {
    @Query("SELECT * FROM ledger_entries") suspend fun entries(): List<LedgerEntryEntity>
    @Query("SELECT * FROM payments") suspend fun payments(): List<PaymentEntity>
    @Query("SELECT * FROM trips") suspend fun trips(): List<TripEntity>
    @Query("SELECT * FROM trip_members") suspend fun members(): List<MemberEntity>
    @Query("SELECT * FROM trip_expenses") suspend fun expenses(): List<ExpenseEntity>
    @Query("SELECT * FROM expense_shares") suspend fun shares(): List<ShareEntity>
    @Query("SELECT * FROM notes") suspend fun notes(): List<NoteEntity>
    @Query("SELECT * FROM documents") suspend fun documents(): List<DocumentEntity>
    @Query("SELECT * FROM calendar_events") suspend fun events(): List<EventEntity>

    @Insert suspend fun insertEntries(rows: List<LedgerEntryEntity>)
    @Insert suspend fun insertPayments(rows: List<PaymentEntity>)
    @Insert suspend fun insertTrips(rows: List<TripEntity>)
    @Insert suspend fun insertMembers(rows: List<MemberEntity>)
    @Insert suspend fun insertExpenses(rows: List<ExpenseEntity>)
    @Insert suspend fun insertShares(rows: List<ShareEntity>)
    @Insert suspend fun insertNotes(rows: List<NoteEntity>)
    @Insert suspend fun insertDocuments(rows: List<DocumentEntity>)
    @Insert suspend fun insertEvents(rows: List<EventEntity>)

    // Deleting a parent also removes its children.
    @Query("DELETE FROM ledger_entries") suspend fun clearEntries()
    @Query("DELETE FROM trips") suspend fun clearTrips()
    @Query("DELETE FROM notes") suspend fun clearNotes()
    @Query("DELETE FROM documents") suspend fun clearDocuments()
    @Query("DELETE FROM calendar_events") suspend fun clearEvents()

    @Transaction
    suspend fun read(tables: List<String>): JSONObject {
        fun <T> array(rows: List<T>, map: JSONObject.(T) -> Unit) =
            JSONArray().also { out -> rows.forEach { row -> out.put(JSONObject().apply { map(row) }) } }
        val result = JSONObject()
        result.put("ledger_entries", array(entries()) {
            put("id", it.id); put("person", it.person); put("type", it.type.name); put("amount", it.amountMinor)
            put("date", it.dateEpochDay); it.dueEpochDay?.let { due -> put("due", due) }; put("note", it.note)
        })
        result.put("payments", array(payments()) {
            put("id", it.id); put("entry", it.entryId); put("amount", it.amountMinor); put("date", it.dateEpochDay)
            put("note", it.note)
        })
        result.put("trips", array(trips()) { put("id", it.id); put("name", it.name); put("created", it.createdEpochDay) })
        result.put("trip_members", array(members()) { put("id", it.id); put("trip", it.tripId); put("name", it.name) })
        result.put("trip_expenses", array(expenses()) {
            put("id", it.id); put("trip", it.tripId); put("title", it.title); put("amount", it.amountMinor)
            put("paidBy", it.paidById); put("date", it.dateEpochDay); put("settlement", it.isSettlement)
        })
        result.put("expense_shares", array(shares()) {
            put("expense", it.expenseId); put("member", it.memberId); put("amount", it.amountMinor)
        })
        result.put("notes", array(notes()) {
            put("id", it.id); put("title", it.title); put("body", it.body); put("category", it.category)
            put("pinned", it.pinned); put("checklist", it.isChecklist); put("updated", it.updatedAt)
            put("color", it.color); put("archived", it.archived)
        })
        result.put("documents", array(documents()) {
            put("id", it.id); put("name", it.name); put("type", it.type.name); put("content", it.content)
            put("updated", it.updatedAt)
        })
        result.put("calendar_events", array(events()) {
            put("id", it.id); put("title", it.title); put("description", it.description)
            put("date", it.dateEpochDay); put("hour", it.timeHour); put("minute", it.timeMinute)
            put("reminder", it.reminder); put("color", it.color)
        })
        check(tables.all(result::has))
        return result
    }

    @Transaction
    suspend fun replace(tables: List<String>, data: JSONObject) {
        require(tables.all(data::has)) { "The backup is incomplete" }
        fun <T> rows(table: String, map: (JSONObject) -> T): List<T> {
            val array = data.getJSONArray(table)
            return (0 until array.length()).map { map(array.getJSONObject(it)) }
        }
        clearEntries(); clearTrips(); clearNotes(); clearDocuments(); clearEvents()
        insertEntries(rows("ledger_entries") {
            LedgerEntryEntity(
                it.getLong("id"), it.getString("person"), LedgerType.valueOf(it.getString("type")),
                it.getLong("amount"), it.getLong("date"), if (it.has("due")) it.getLong("due") else null,
                it.getString("note"),
            )
        })
        insertPayments(rows("payments") {
            PaymentEntity(it.getLong("id"), it.getLong("entry"), it.getLong("amount"), it.getLong("date"), it.getString("note"))
        })
        insertTrips(rows("trips") { TripEntity(it.getLong("id"), it.getString("name"), it.getLong("created")) })
        insertMembers(rows("trip_members") { MemberEntity(it.getLong("id"), it.getLong("trip"), it.getString("name")) })
        insertExpenses(rows("trip_expenses") {
            ExpenseEntity(
                it.getLong("id"), it.getLong("trip"), it.getString("title"), it.getLong("amount"),
                it.getLong("paidBy"), it.getLong("date"), it.getBoolean("settlement"),
            )
        })
        insertShares(rows("expense_shares") {
            ShareEntity(it.getLong("expense"), it.getLong("member"), it.getLong("amount"))
        })
        insertNotes(rows("notes") {
            NoteEntity(
                it.getLong("id"), it.getString("title"), it.getString("body"), it.getString("category"),
                it.getBoolean("pinned"), it.getBoolean("checklist"), it.getLong("updated"),
                it.optInt("color", 0), it.optBoolean("archived", false),
            )
        })
        insertDocuments(rows("documents") {
            DocumentEntity(
                it.getLong("id"), it.getString("name"), DocumentType.valueOf(it.getString("type")),
                it.getString("content"), it.getLong("updated"),
            )
        })
        if (data.has("calendar_events")) {
            insertEvents(rows("calendar_events") {
                EventEntity(
                    it.getLong("id"), it.getString("title"), it.getString("description"),
                    it.getLong("date"), it.getInt("hour"), it.getInt("minute"),
                    it.getBoolean("reminder"), it.optInt("color", 0),
                )
            })
        }
    }
}
