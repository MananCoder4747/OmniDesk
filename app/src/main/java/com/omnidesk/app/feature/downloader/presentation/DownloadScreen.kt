package com.omnidesk.app.feature.downloader.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.omnidesk.app.R
import com.omnidesk.app.feature.downloader.data.DownloadProgress
import com.omnidesk.app.feature.downloader.data.DownloadStatus
import com.omnidesk.app.ui.components.BackButton
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.platform.LocalContext
import com.omnidesk.app.ui.components.EmptyText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadScreen(onBack: () -> Unit, viewModel: DownloadViewModel = hiltViewModel()) {
    var url by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current

    val pickTorrent = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val bytes = context.contentResolver.openInputStream(uri)?.readBytes()
            if (bytes != null) viewModel.addTorrent(bytes)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Download Manager") },
                navigationIcon = { BackButton(onBack) },
                actions = {
                    if (viewModel.downloads.any { it.status in listOf(DownloadStatus.COMPLETED, DownloadStatus.FAILED) }) {
                        TextButton(onClick = viewModel::clearCompleted) { Text("Clear") }
                    }
                },
            )
        },
    ) { inner ->
        LazyColumn(
            Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Paste any download link or magnet link. Supports resume, multi-threaded HTTP (32 threads), and BitTorrent with magnet links.")
                    OutlinedTextField(
                        url, { url = it },
                        label = { Text("URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        enabled = url.startsWith("http://") || url.startsWith("https://") || url.startsWith("magnet:"),
                        onClick = {
                            viewModel.addDownload(url.trim())
                            url = ""
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Download") }
                    OutlinedButton(
                        onClick = { pickTorrent.launch(arrayOf("application/x-bittorrent", "*/*")) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Open .torrent file") }
                }
            }

            if (viewModel.downloads.isEmpty()) {
                item { EmptyText("No downloads yet") }
            }

            items(viewModel.downloads.toList(), key = { it.id }) { download ->
                DownloadCard(download, viewModel)
            }

            if (viewModel.torrents.isNotEmpty()) {
                item { Text("Torrents", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp)) }
            }

            items(viewModel.torrents.size) { index ->
                val torrent = viewModel.torrents[index]
                TorrentCard(torrent, index, viewModel)
            }
        }
    }
}

@Composable
private fun TorrentCard(
    torrent: com.omnidesk.app.feature.downloader.torrent.TorrentProgress,
    index: Int,
    viewModel: DownloadViewModel,
) {
    val statusColor = when {
        torrent.done -> MaterialTheme.colorScheme.primaryContainer
        torrent.error != null -> MaterialTheme.colorScheme.errorContainer
        else -> CardDefaults.cardColors().containerColor
    }

    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = statusColor)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(torrent.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)

            if (torrent.error != null) {
                Text(torrent.error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            } else if (torrent.done) {
                Text("✓ Downloaded to Downloads/OmniDesk", style = MaterialTheme.typography.bodySmall)
            } else {
                val pct = if (torrent.piecesTotal > 0) torrent.piecesComplete.get() * 100 / torrent.piecesTotal else 0
                LinearProgressIndicator(
                    progress = { pct / 100f },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "${formatSize(torrent.downloadedBytes.get())} / ${formatSize(torrent.totalBytes)} · " +
                        "${formatSpeed(torrent.speed.get())} · ${torrent.peersConnected.get()} peers · " +
                        "${torrent.piecesComplete.get()}/${torrent.piecesTotal} pieces" +
                        if (torrent.paused.get()) " · Paused" else "",
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!torrent.done && torrent.error == null) {
                    TextButton(onClick = { viewModel.pauseTorrent(index) }) {
                        Text(if (torrent.paused.get()) "Resume" else "Pause")
                    }
                    TextButton(onClick = { viewModel.cancelTorrent(index) }) { Text("Cancel") }
                }
                TextButton(onClick = { viewModel.removeTorrent(index) }) { Text("Remove") }
            }
        }
    }
}

@Composable
private fun DownloadCard(download: DownloadProgress, viewModel: DownloadViewModel) {
    val statusColor = when (download.status) {
        DownloadStatus.COMPLETED -> MaterialTheme.colorScheme.primaryContainer
        DownloadStatus.FAILED -> MaterialTheme.colorScheme.errorContainer
        else -> CardDefaults.cardColors().containerColor
    }

    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = statusColor)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(download.fileName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)

            when (download.status) {
                DownloadStatus.QUEUED -> Text("Waiting…", style = MaterialTheme.typography.bodySmall)
                DownloadStatus.DOWNLOADING, DownloadStatus.PAUSED -> {
                    val downloaded = download.downloadedBytes.get()
                    val total = download.totalBytes
                    if (total > 0) {
                        LinearProgressIndicator(
                            progress = { downloaded.toFloat() / total },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            "${formatSize(downloaded)} / ${formatSize(total)} · ${formatSpeed(download.speed.get())}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text("${formatSize(downloaded)} · ${formatSpeed(download.speed.get())}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (download.status == DownloadStatus.PAUSED) {
                        Text("Paused", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
                DownloadStatus.COMPLETED -> {
                    Text("✓ Downloaded to Downloads/OmniDesk", style = MaterialTheme.typography.bodySmall)
                    if (download.totalBytes > 0) Text(formatSize(download.totalBytes), style = MaterialTheme.typography.labelSmall)
                }
                DownloadStatus.FAILED -> {
                    Text("Failed: ${download.error}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                DownloadStatus.CANCELLED -> {
                    Text("Cancelled", style = MaterialTheme.typography.bodySmall)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                when (download.status) {
                    DownloadStatus.DOWNLOADING -> {
                        TextButton(onClick = { viewModel.pause(download.id) }) { Text("Pause") }
                        TextButton(onClick = { viewModel.cancel(download.id) }) { Text("Cancel") }
                    }
                    DownloadStatus.PAUSED -> {
                        TextButton(onClick = { viewModel.resume(download.id) }) { Text("Resume") }
                        TextButton(onClick = { viewModel.cancel(download.id) }) { Text("Cancel") }
                    }
                    DownloadStatus.FAILED -> {
                        TextButton(onClick = { viewModel.resume(download.id) }) { Text("Retry") }
                        TextButton(onClick = { viewModel.remove(download.id) }) { Text("Remove") }
                    }
                    DownloadStatus.COMPLETED, DownloadStatus.CANCELLED -> {
                        TextButton(onClick = { viewModel.remove(download.id) }) { Text("Remove") }
                    }
                    else -> {}
                }
            }
        }
    }
}
