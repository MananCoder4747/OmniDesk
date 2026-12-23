package com.omnidesk.app

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import com.omnidesk.app.core.reminder.Reminders
import com.omnidesk.app.feature.settings.AppLock
import com.omnidesk.app.navigation.AppNavigation
import com.omnidesk.app.ui.theme.OmniDeskTheme
import dagger.hilt.android.AndroidEntryPoint

class LockViewModel : ViewModel() {
    var unlocked by mutableStateOf(false)
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val lock: LockViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Reminders.schedule(this)
        // Ask again after Android has closed and recreated the app, but not on rotation.
        if (!AppLock.isOn(this)) lock.unlocked = true
        setContent {
            OmniDeskTheme {
                if (lock.unlocked) AppNavigation() else LockScreen()
            }
        }
        if (!lock.unlocked) unlock()
    }

    override fun onResume() {
        super.onResume()
        // With the lock on, also hide the content in the recent-apps preview.
        if (AppLock.isOn(this)) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    private fun unlock() = AppLock.authenticate(this, onSuccess = { lock.unlocked = true }, onError = {})

    @androidx.compose.runtime.Composable
    private fun LockScreen() {
        Surface(Modifier.fillMaxSize()) {
            Column(verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("OmniDesk is locked")
                Button(onClick = ::unlock) { Text("Unlock") }
            }
        }
    }
}
