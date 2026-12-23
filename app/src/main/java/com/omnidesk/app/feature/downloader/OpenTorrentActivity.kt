package com.omnidesk.app.feature.downloader

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import com.omnidesk.app.MainActivity

class OpenTorrentActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val uri = intent.data
        if (uri == null) { finish(); return }

        if (uri.scheme == "magnet") {
            // Store magnet URI for the download screen
            val prefs = getSharedPreferences("downloads", 0)
            prefs.edit().putString("pending_magnet", uri.toString()).apply()
            Toast.makeText(this, "Magnet link loaded. Opening Downloads.", Toast.LENGTH_SHORT).show()
        } else {
            // .torrent file
            try {
                val bytes = contentResolver.openInputStream(uri)?.readBytes()
                if (bytes != null) {
                    val file = java.io.File(cacheDir, "pending.torrent")
                    file.writeBytes(bytes)
                    Toast.makeText(this, "Torrent loaded. Opening Downloads.", Toast.LENGTH_SHORT).show()
                }
            } catch (_: Exception) {
                Toast.makeText(this, "Could not read torrent file", Toast.LENGTH_SHORT).show()
            }
        }

        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }
}
