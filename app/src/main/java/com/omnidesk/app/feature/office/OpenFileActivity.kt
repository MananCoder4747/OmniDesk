package com.omnidesk.app.feature.office

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import com.omnidesk.app.MainActivity
import com.omnidesk.app.core.database.AppDatabase
import com.omnidesk.app.feature.office.data.DocumentEntity
import com.omnidesk.app.feature.office.data.DocumentType
import com.omnidesk.app.feature.office.domain.parseDocxToRichDoc
import com.omnidesk.app.feature.office.domain.parseXlsxToSheet
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@AndroidEntryPoint
class OpenFileActivity : ComponentActivity() {
    @Inject lateinit var database: AppDatabase

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri: Uri? = intent.data
        if (uri == null) { finish(); return }

        val mime = contentResolver.getType(uri).orEmpty()
        val isSheet = mime.contains("spreadsheet") || mime.contains("excel") || mime.contains("csv")

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val content = if (isSheet) {
                    contentResolver.openInputStream(uri)?.use { parseXlsxToSheet(it) }?.serialize()
                } else {
                    contentResolver.openInputStream(uri)?.use { parseDocxToRichDoc(it) }?.serialize()
                } ?: throw IllegalStateException("Cannot read file")

                val id = database.documentDao().insert(
                    DocumentEntity(
                        name = "Imported file",
                        type = if (isSheet) DocumentType.SHEET else DocumentType.DOC,
                        content = content,
                        updatedAt = System.currentTimeMillis(),
                    )
                )
                withContext(Dispatchers.Main) {
                    startActivity(Intent(this@OpenFileActivity, MainActivity::class.java))
                    finish()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@OpenFileActivity, "Could not open this file", Toast.LENGTH_SHORT).show()
                    finish()
                }
            }
        }
    }
}
