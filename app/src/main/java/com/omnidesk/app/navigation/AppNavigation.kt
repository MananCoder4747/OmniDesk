package com.omnidesk.app.navigation

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.omnidesk.app.R
import com.omnidesk.app.feature.dashboard.DashboardRoute
import com.omnidesk.app.feature.khata.presentation.EntryDetailScreen
import com.omnidesk.app.feature.khata.presentation.KhataScreen
import com.omnidesk.app.feature.khata.presentation.TripScreen
import com.omnidesk.app.feature.compress.presentation.CompressScreen
import com.omnidesk.app.feature.tools.presentation.ToolsScreen
import com.omnidesk.app.feature.reader.PdfViewerActivity
import com.omnidesk.app.feature.settings.SettingsScreen
import com.omnidesk.app.feature.notes.presentation.NoteScreen
import com.omnidesk.app.feature.notes.presentation.NotesScreen
import com.omnidesk.app.feature.office.presentation.DocScreen
import com.omnidesk.app.feature.office.presentation.OfficeScreen
import com.omnidesk.app.feature.office.presentation.SheetScreen
import com.omnidesk.app.feature.studio.presentation.StudioScreen
import kotlinx.serialization.Serializable

enum class Tool(
    @StringRes val title: Int,
    @StringRes val description: Int,
    @DrawableRes val icon: Int,
) {
    KHATA(R.string.tool_khata, R.string.tool_khata_desc, R.drawable.ic_khata),
    NOTES(R.string.tool_notes, R.string.tool_notes_desc, R.drawable.ic_notes),
    STUDIO(R.string.tool_studio, R.string.tool_studio_desc, R.drawable.ic_studio),
    READER(R.string.tool_reader, R.string.tool_reader_desc, R.drawable.ic_reader),
    COMPRESS(R.string.tool_compress, R.string.tool_compress_desc, R.drawable.ic_compress),
    TOOLS(R.string.tool_tools, R.string.tool_tools_desc, R.drawable.ic_calc),
    OFFICE(R.string.tool_office, R.string.tool_office_desc, R.drawable.ic_office),
}

@Serializable data object DashboardKey : NavKey
@Serializable data object NotesKey : NavKey
@Serializable data class NoteKey(val id: Long) : NavKey
@Serializable data object StudioKey : NavKey
@Serializable data object CompressKey : NavKey
@Serializable data object ToolsKey : NavKey
@Serializable data object SettingsKey : NavKey
@Serializable data object OfficeKey : NavKey
@Serializable data class SheetKey(val id: Long) : NavKey
@Serializable data class DocKey(val id: Long) : NavKey
@Serializable data object KhataKey : NavKey
@Serializable data class EntryKey(val id: Long) : NavKey
@Serializable data class TripKey(val id: Long) : NavKey

@Composable
fun AppNavigation() {
    val backStack = rememberNavBackStack(DashboardKey)

    // Never pop the last screen, even if Back is tapped twice during a transition.
    val back: () -> Unit = { if (backStack.size > 1) backStack.removeLastOrNull() }

    val context = LocalContext.current
    val openPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            context.startActivity(
                Intent(context, PdfViewerActivity::class.java).setData(uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            )
        }
    }

    NavDisplay(
        backStack = backStack,
        onBack = back,
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        transitionSpec = {
            (slideInHorizontally { it / 4 } + fadeIn()) togetherWith fadeOut()
        },
        popTransitionSpec = {
            fadeIn() togetherWith (slideOutHorizontally { it / 4 } + fadeOut())
        },
        entryProvider = entryProvider {
            entry<DashboardKey> {
                DashboardRoute(
                    onOpen = { tool ->
                        // Ignore a second tap while the first screen is still opening.
                        if (backStack.lastOrNull() == DashboardKey) {
                            when (tool) {
                                Tool.KHATA -> backStack.add(KhataKey)
                                Tool.NOTES -> backStack.add(NotesKey)
                                Tool.STUDIO -> backStack.add(StudioKey)
                                Tool.READER -> openPdf.launch(arrayOf("application/pdf"))
                                Tool.COMPRESS -> backStack.add(CompressKey)
                                Tool.OFFICE -> backStack.add(OfficeKey)
                                Tool.TOOLS -> backStack.add(ToolsKey)
                            }
                        }
                    },
                    onSettings = { if (backStack.lastOrNull() == DashboardKey) backStack.add(SettingsKey) },
                )
            }
            entry<NotesKey> {
                NotesScreen(back, onOpen = { if (backStack.lastOrNull() == NotesKey) backStack.add(NoteKey(it)) })
            }
            entry<NoteKey> { key -> NoteScreen(key.id, onBack = back) }
            entry<StudioKey> { StudioScreen(back) }
            entry<CompressKey> { CompressScreen(back) }
            entry<ToolsKey> { ToolsScreen(back) }
            entry<SettingsKey> { SettingsScreen(back) }
            entry<OfficeKey> {
                OfficeScreen(back, onOpen = { id, isSheet ->
                    if (backStack.lastOrNull() == OfficeKey) backStack.add(if (isSheet) SheetKey(id) else DocKey(id))
                })
            }
            entry<SheetKey> { key -> SheetScreen(key.id, onBack = back) }
            entry<DocKey> { key -> DocScreen(key.id, onBack = back) }
            entry<KhataKey> {
                KhataScreen(
                    onBack = back,
                    onOpenEntry = { if (backStack.lastOrNull() == KhataKey) backStack.add(EntryKey(it)) },
                    onOpenTrip = { if (backStack.lastOrNull() == KhataKey) backStack.add(TripKey(it)) },
                )
            }
            entry<EntryKey> { key -> EntryDetailScreen(key.id, onBack = back) }
            entry<TripKey> { key -> TripScreen(key.id, onBack = back) }
        },
    )
}
