package com.omnidesk.app.feature.calendar.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omnidesk.app.R
import com.omnidesk.app.feature.calendar.data.EventEntity
import com.omnidesk.app.ui.components.BackButton
import com.omnidesk.app.ui.components.ConfirmDeleteDialog
import androidx.compose.runtime.remember
import java.time.DayOfWeek
import java.time.LocalDate

private val EVENT_COLORS = listOf(
    0 to "Default",
    0xFF4CAF50.toInt() to "Green",
    0xFF2196F3.toInt() to "Blue",
    0xFFF44336.toInt() to "Red",
    0xFFFF9800.toInt() to "Orange",
    0xFF9C27B0.toInt() to "Purple",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarScreen(onBack: () -> Unit, viewModel: CalendarViewModel = hiltViewModel()) {
    val eventDays by viewModel.eventDays.collectAsStateWithLifecycle()
    val dayEvents by viewModel.dayEvents.collectAsStateWithLifecycle()
    val today = LocalDate.now()
    val grid = monthGrid(viewModel.month, today, eventDays)
    var adding by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleting by rememberSaveable { mutableStateOf<Long?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Calendar / કેલેન્ડર") },
                navigationIcon = { BackButton(onBack) },
                actions = {
                    TextButton(onClick = viewModel::goToToday) { Text("Today / આજે") }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { adding = true },
                icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                text = { Text("Add event") },
            )
        },
    ) { inner ->
        LazyColumn(
            Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        ) {
            // Month header with navigation
            item {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = viewModel::previousMonth) { Text("◀", fontSize = 20.sp) }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            monthTitle(viewModel.month),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    IconButton(onClick = viewModel::nextMonth) { Text("▶", fontSize = 20.sp) }
                }
            }

            // Day headers — Gujarati on top, English below
            item {
                Row(Modifier.fillMaxWidth()) {
                    DayOfWeek.entries.forEach { day ->
                        Column(
                            Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                GUJARATI_DAYS[day] ?: "",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (day == DayOfWeek.SUNDAY) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                ENGLISH_DAYS[day] ?: "",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // Calendar grid — 6 rows of 7 days
            items(6) { week ->
                Row(Modifier.fillMaxWidth()) {
                    for (d in 0 until 7) {
                        val day = grid[week * 7 + d]
                        val isSelected = day.date == viewModel.selectedDate
                        val isSunday = day.date.dayOfWeek == DayOfWeek.SUNDAY
                        Box(
                            Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .padding(2.dp)
                                .clip(MaterialTheme.shapes.small)
                                .then(
                                    if (isSelected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small)
                                    else Modifier
                                )
                                .then(
                                    if (day.isToday) Modifier.background(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.shapes.small)
                                    else Modifier
                                )
                                .clickable { viewModel.selectDate(day.date) }
                                .padding(2.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    "${day.date.dayOfMonth}",
                                    color = when {
                                        !day.isCurrentMonth -> MaterialTheme.colorScheme.outlineVariant
                                        day.holiday != null -> MaterialTheme.colorScheme.error
                                        isSunday -> MaterialTheme.colorScheme.error
                                        else -> MaterialTheme.colorScheme.onSurface
                                    },
                                    fontWeight = if (day.isToday) FontWeight.Bold else null,
                                    fontSize = 14.sp,
                                )
                                if (day.hasEvents) {
                                    Box(
                                        Modifier.size(5.dp)
                                            .background(MaterialTheme.colorScheme.primary, CircleShape)
                                    )
                                }
                                val dayTithi = remember(day.date) { tithiFor(day.date) }
                                if (dayTithi.isPurnima) Text("🌕", fontSize = 8.sp)
                                if (dayTithi.isAmavasya) Text("🌑", fontSize = 8.sp)
                            }
                        }
                    }
                }
            }

            // Selected date info
            item {
                val selected = viewModel.selectedDate
                val holiday = HOLIDAYS[selected.monthValue to selected.dayOfMonth]
                Card(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (holiday != null) MaterialTheme.colorScheme.errorContainer
                        else MaterialTheme.colorScheme.surfaceContainerHigh
                    ),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        val gujDay = GUJARATI_DAYS[selected.dayOfWeek] ?: ""
                        val engDay = selected.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() }
                        Text(
                            "$gujDay, ${selected.dayOfMonth} ${GUJARATI_MONTHS[selected.month]} ${selected.year}",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            "$engDay, ${selected.dayOfMonth} ${selected.month.name.lowercase().replaceFirstChar { it.uppercase() }} ${selected.year}",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (holiday != null) {
                            Text(holiday, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Panchang — Tithi
            item {
                val tithi = remember(viewModel.selectedDate) { tithiFor(viewModel.selectedDate) }
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("પંચાંગ / Panchang", style = MaterialTheme.typography.titleMedium)
                        Row(Modifier.fillMaxWidth()) {
                            Column(Modifier.weight(1f)) {
                                Text("${tithi.pakshaGujarati} ${tithi.tithiGujarati}", style = MaterialTheme.typography.titleSmall)
                                Text("${tithi.pakshaEnglish} · ${tithi.tithiName}")
                            }
                            if (tithi.isPurnima) Text("🌕 પૂનમ", style = MaterialTheme.typography.titleSmall)
                            if (tithi.isAmavasya) Text("🌑 અમાસ", style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }

            // Choghadiya table
            item {
                val now = remember { java.time.LocalTime.now() }
                val isToday = viewModel.selectedDate == LocalDate.now()
                val slots = remember(viewModel.selectedDate) {
                    choghadiyaFor(viewModel.selectedDate, if (isToday) now else null)
                }
                val (sunrise, sunset) = remember(viewModel.selectedDate) { sunTimes(viewModel.selectedDate) }

                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("ચોઘડિયા / Choghadiya", style = MaterialTheme.typography.titleMedium)
                        Text("🌅 Sunrise: ${sunrise} · 🌇 Sunset: ${sunset}", style = MaterialTheme.typography.labelMedium)

                        Text("Day / દિવસ", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 4.dp))
                        slots.filter { it.isDay }.forEach { slot ->
                            val bg = when (slot.type.quality) {
                                ChoghadiyaQuality.BEST -> MaterialTheme.colorScheme.primaryContainer
                                ChoghadiyaQuality.GOOD -> MaterialTheme.colorScheme.secondaryContainer
                                ChoghadiyaQuality.BAD -> MaterialTheme.colorScheme.errorContainer
                            }
                            val border = if (slot.isCurrent) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small) else Modifier
                            Row(
                                Modifier.fillMaxWidth()
                                    .then(border)
                                    .background(bg, MaterialTheme.shapes.small)
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("${slot.start} – ${slot.end}")
                                Text("${slot.type.gujarati} (${slot.type.english})", fontWeight = if (slot.isCurrent) FontWeight.Bold else null)
                                Text(
                                    when (slot.type.quality) {
                                        ChoghadiyaQuality.BEST -> "✓ શુભ"
                                        ChoghadiyaQuality.GOOD -> "~ ઠીક"
                                        ChoghadiyaQuality.BAD -> "✗ અશુભ"
                                    },
                                )
                            }
                        }

                        Text("Night / રાત", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 4.dp))
                        slots.filter { !it.isDay }.forEach { slot ->
                            val bg = when (slot.type.quality) {
                                ChoghadiyaQuality.BEST -> MaterialTheme.colorScheme.primaryContainer
                                ChoghadiyaQuality.GOOD -> MaterialTheme.colorScheme.secondaryContainer
                                ChoghadiyaQuality.BAD -> MaterialTheme.colorScheme.errorContainer
                            }
                            Row(
                                Modifier.fillMaxWidth()
                                    .then(if (slot.isCurrent) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small) else Modifier)
                                    .background(bg, MaterialTheme.shapes.small)
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("${slot.start} – ${slot.end}")
                                Text("${slot.type.gujarati} (${slot.type.english})", fontWeight = if (slot.isCurrent) FontWeight.Bold else null)
                                Text(
                                    when (slot.type.quality) {
                                        ChoghadiyaQuality.BEST -> "✓ શુભ"
                                        ChoghadiyaQuality.GOOD -> "~ ઠીક"
                                        ChoghadiyaQuality.BAD -> "✗ અશુભ"
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // Events for selected day
            if (dayEvents.isEmpty()) {
                item {
                    Text(
                        "No events on this day",
                        Modifier.fillMaxWidth().padding(16.dp),
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(dayEvents, key = { it.id }) { event ->
                val dotColor = if (event.color != 0) Color(event.color) else MaterialTheme.colorScheme.primary
                ListItem(
                    headlineContent = { Text(event.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = {
                        val time = if (event.timeHour >= 0) "%02d:%02d".format(event.timeHour, event.timeMinute) else "All day"
                        Text(
                            listOfNotNull(time, event.description.takeIf { it.isNotBlank() }, if (event.reminder) "🔔" else null)
                                .joinToString(" · ")
                        )
                    },
                    leadingContent = { Box(Modifier.size(12.dp).background(dotColor, CircleShape)) },
                    trailingContent = {
                        Row {
                            IconButton(onClick = { editing = event.id }) {
                                Icon(painterResource(R.drawable.ic_edit), "Edit")
                            }
                            IconButton(onClick = { deleting = event.id }) {
                                Icon(painterResource(R.drawable.ic_delete), "Delete")
                            }
                        }
                    },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }

    if (adding) {
        EventDialog(
            date = viewModel.selectedDate,
            existing = null,
            onSave = { viewModel.addEvent(it); adding = false },
            onDismiss = { adding = false },
        )
    }
    editing?.let { eventId ->
        val event = dayEvents.firstOrNull { it.id == eventId }
        if (event != null) {
            EventDialog(
                date = viewModel.selectedDate,
                existing = event,
                onSave = { viewModel.updateEvent(it); editing = null },
                onDismiss = { editing = null },
            )
        }
    }
    deleting?.let { eventId ->
        ConfirmDeleteDialog("Delete this event?", onConfirm = { viewModel.deleteEvent(eventId) }, onDismiss = { deleting = null })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EventDialog(
    date: LocalDate,
    existing: EventEntity?,
    onSave: (EventEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by rememberSaveable { mutableStateOf(existing?.title.orEmpty()) }
    var description by rememberSaveable { mutableStateOf(existing?.description.orEmpty()) }
    var hour by rememberSaveable { mutableStateOf(existing?.timeHour?.toString() ?: "9") }
    var minute by rememberSaveable { mutableStateOf(existing?.timeMinute?.toString() ?: "0") }
    var allDay by rememberSaveable { mutableStateOf(existing?.timeHour == -1) }
    var reminder by rememberSaveable { mutableStateOf(existing?.reminder ?: true) }
    var color by rememberSaveable { mutableStateOf(existing?.color ?: 0) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "New event" else "Edit event") },
        text = {
            Column(Modifier.imePadding(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(description, { description = it }, label = { Text("Description") }, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("All day", Modifier.weight(1f))
                    Switch(allDay, { allDay = it })
                }
                if (!allDay) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(hour, { hour = it.filter(Char::isDigit).take(2) }, label = { Text("Hour") }, modifier = Modifier.weight(1f))
                        OutlinedTextField(minute, { minute = it.filter(Char::isDigit).take(2) }, label = { Text("Min") }, modifier = Modifier.weight(1f))
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Reminder 🔔", Modifier.weight(1f))
                    Switch(reminder, { reminder = it })
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EVENT_COLORS.forEach { (code, label) ->
                        FilterChip(color == code, { color = code }, { Text(label) })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank(),
                onClick = {
                    val h = if (allDay) -1 else (hour.toIntOrNull() ?: 0).coerceIn(0, 23)
                    val m = if (allDay) 0 else (minute.toIntOrNull() ?: 0).coerceIn(0, 59)
                    onSave(EventEntity(
                        id = existing?.id ?: 0,
                        title = title.trim(),
                        description = description.trim(),
                        dateEpochDay = date.toEpochDay(),
                        timeHour = h,
                        timeMinute = m,
                        reminder = reminder,
                        color = color,
                    ))
                },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
