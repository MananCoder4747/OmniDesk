package com.omnidesk.app.feature.settings

import android.Manifest
import android.net.Uri
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.omnidesk.app.core.backup.Backup
import com.omnidesk.app.core.reminder.Reminders
import com.omnidesk.app.feature.settings.parseBookingFromText
import com.omnidesk.app.ui.components.BackButton
import androidx.compose.runtime.saveable.rememberSaveable
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.launch

@HiltViewModel
class SettingsViewModel @Inject constructor(private val backup: Backup) : ViewModel() {
    var message by mutableStateOf("")

    private fun run(success: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            message = try {
                block()
                success
            } catch (e: Exception) {
                "Failed. Nothing was changed."
            }
        }
    }

    fun export(uri: Uri?) {
        if (uri != null) run("Backup saved") { backup.export(uri) }
    }

    fun restore(uri: Uri) = run("Backup restored") { backup.restore(uri) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var lock by remember { mutableStateOf(AppLock.isOn(context)) }
    var reminders by remember { mutableStateOf(Reminders.isOn(context)) }
    var restoreFrom by remember { mutableStateOf<Uri?>(null) }

    val export = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"), viewModel::export,
    )
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { restoreFrom = it }
    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        reminders = granted
        Reminders.set(context, granted)
        if (!granted) viewModel.message = "Allow notifications to get reminders."
    }

    Scaffold(topBar = { TopAppBar(title = { Text("Settings") }, navigationIcon = { BackButton(onBack) }) }) { inner ->
        Column(
            Modifier.fillMaxSize().padding(inner).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ListItem(
                headlineContent = { Text("App lock") },
                supportingContent = { Text("Fingerprint, face or screen lock") },
                trailingContent = {
                    Switch(lock, { wanted ->
                        // Authenticate both to turn it on and to turn it off.
                        activity?.let {
                            AppLock.authenticate(
                                it,
                                onSuccess = { AppLock.set(context, wanted); lock = wanted },
                                onError = { error -> viewModel.message = error },
                            )
                        }
                    })
                },
            )
            ListItem(
                headlineContent = { Text("Due date reminders") },
                supportingContent = { Text("A daily notification around 9 AM") },
                trailingContent = {
                    Switch(reminders, { wanted ->
                        if (wanted) notify.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else { reminders = false; Reminders.set(context, false) }
                    })
                },
            )
            Button(onClick = { export.launch("OmniDesk-backup.json") }, modifier = Modifier.fillMaxWidth()) {
                Text("Back up my data")
            }
            OutlinedButton(onClick = { open.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) {
                Text("Restore from backup")
            }
            Text("The backup file is not encrypted. Keep it somewhere private.")

            Text("Google Drive Sync", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp))
            Text("Save your data to Google Drive or restore it. Uses Android's built-in file picker — no Google API key needed.")
            Button(onClick = { export.launch("OmniDesk-sync.json") }, modifier = Modifier.fillMaxWidth()) {
                Text("Save to Google Drive")
            }
            OutlinedButton(onClick = { open.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) {
                Text("Restore from Google Drive")
            }

            Text("Import from Email", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp))
            Text("Paste a booking confirmation email (flight, train, movie, appointment) to add it to the calendar.")
            var emailText by rememberSaveable { mutableStateOf("") }
            OutlinedTextField(value = emailText, onValueChange = { emailText = it }, label = { Text("Paste email text here") }, minLines = 3, modifier = Modifier.fillMaxWidth())
            Button(
                enabled = emailText.length > 20,
                onClick = {
                    val parsed = parseBookingFromText(emailText)
                    if (parsed != null) {
                        viewModel.message = "Found: ${parsed.title}" +
                            (parsed.date?.let { " on $it" } ?: "") +
                            (parsed.time?.let { " at $it" } ?: "") +
                            ". Open Calendar to add it."
                        emailText = ""
                    } else {
                        viewModel.message = "Could not find a booking in this text. Try pasting more of the email."
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Parse booking") }
            if (viewModel.message.isNotEmpty()) Text(viewModel.message)

            // About
            Text("About", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp))
            Text("OmniDesk v1.0")
            Text("Offline utility & productivity app")
            Text("All data stays on your device. No internet needed.")
            Text("Features: Khata, Notes, PDF Reader, PDF Studio, Size Reducer, Sheets, Docs, Calculators, Backup, App Lock")

            // Storage info
            val cacheSize = context.cacheDir.walkTopDown().sumOf { it.length() } / 1024
            Text("Cache: ${cacheSize} KB", style = MaterialTheme.typography.labelSmall)
            OutlinedButton(onClick = {
                context.cacheDir.resolve("studio").deleteRecursively()
                viewModel.message = "Cache cleared"
            }, modifier = Modifier.fillMaxWidth()) { Text("Clear cache") }
        }
    }

    restoreFrom?.let { uri ->
        AlertDialog(
            onDismissRequest = { restoreFrom = null },
            text = { Text("Restoring replaces all current Khata, notes, sheets and documents.") },
            confirmButton = {
                TextButton(onClick = { restoreFrom = null; viewModel.restore(uri) }) { Text("Restore") }
            },
            dismissButton = { TextButton(onClick = { restoreFrom = null }) { Text("Cancel") } },
        )
    }
}
