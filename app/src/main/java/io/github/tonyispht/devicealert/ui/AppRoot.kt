package io.github.tonyispht.devicealert.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.tonyispht.devicealert.AppContainer
import io.github.tonyispht.devicealert.DeviceAlertApp
import io.github.tonyispht.devicealert.core.MatchType
import io.github.tonyispht.devicealert.core.MonotonicClock
import io.github.tonyispht.devicealert.scan.NearbyScanner
import io.github.tonyispht.devicealert.ui.home.HomeScreen
import io.github.tonyispht.devicealert.ui.home.HomeViewModel
import io.github.tonyispht.devicealert.ui.nearby.NearbyScreen
import io.github.tonyispht.devicealert.ui.nearby.NearbyViewModel
import io.github.tonyispht.devicealert.ui.settings.DiagnosticsScreen
import io.github.tonyispht.devicealert.ui.settings.SettingsScreen
import io.github.tonyispht.devicealert.ui.settings.SettingsViewModel
import io.github.tonyispht.devicealert.ui.watchlist.FormPrefill
import io.github.tonyispht.devicealert.ui.watchlist.WatchEntryFormScreen
import io.github.tonyispht.devicealert.ui.watchlist.WatchEntryFormViewModel
import io.github.tonyispht.devicealert.ui.watchlist.WatchListScreen
import io.github.tonyispht.devicealert.ui.watchlist.WatchListViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

private enum class Route { HOME, WATCH_LIST, FORM, NEARBY, SETTINGS, DIAGNOSTICS }

private const val NEW_ENTRY = 0L

/** Minimal state-based navigation, so no navigation library is needed yet. */
@Composable
fun AppRoot() {
    val appContext = LocalContext.current.applicationContext
    val container = (appContext as DeviceAlertApp).container
    var route by rememberSaveable { mutableStateOf(Route.HOME) }
    var editId by rememberSaveable { mutableLongStateOf(NEW_ENTRY) }
    var prefillType by rememberSaveable { mutableStateOf("") }
    var prefillValue by rememberSaveable { mutableStateOf("") }
    var prefillLabel by rememberSaveable { mutableStateOf("") }

    BackHandler(enabled = route != Route.HOME) {
        route = when (route) {
            Route.FORM -> Route.WATCH_LIST
            Route.DIAGNOSTICS -> Route.SETTINGS
            else -> Route.HOME
        }
    }

    when (route) {
        Route.HOME -> {
            val vm = viewModel<HomeViewModel>(factory = viewModelFactory {
                initializer { HomeViewModel(container, appContext) }
            })
            HomeScreen(
                viewModel = vm,
                onOpenWatchList = { route = Route.WATCH_LIST },
                onOpenNearby = { route = Route.NEARBY },
                onOpenSettings = { route = Route.SETTINGS },
            )
        }
        Route.WATCH_LIST -> {
            val vm = viewModel<WatchListViewModel>(factory = viewModelFactory {
                initializer { WatchListViewModel(container.watchListRepository) }
            })
            WatchListScreen(
                viewModel = vm,
                onBack = { route = Route.HOME },
                onAdd = { editId = NEW_ENTRY; prefillType = ""; prefillValue = ""; prefillLabel = ""; route = Route.FORM },
                onEdit = { id -> editId = id; prefillType = ""; prefillValue = ""; prefillLabel = ""; route = Route.FORM },
            )
        }
        Route.FORM -> {
            val id = editId
            val prefill = if (prefillType.isNotEmpty()) {
                FormPrefill(MatchType.valueOf(prefillType), prefillValue, prefillLabel)
            } else null
            val vm = viewModel<WatchEntryFormViewModel>(
                key = "form-$id-$prefillType-$prefillValue",
                factory = viewModelFactory {
                    initializer {
                        WatchEntryFormViewModel(container.watchListRepository, id.takeIf { it != NEW_ENTRY }, prefill)
                    }
                },
            )
            WatchEntryFormScreen(
                viewModel = vm,
                isEdit = id != NEW_ENTRY,
                onClose = { route = Route.WATCH_LIST },
            )
        }
        Route.NEARBY -> {
            val vm = viewModel<NearbyViewModel>(factory = viewModelFactory {
                initializer {
                    NearbyViewModel(
                        NearbyScanner(
                            context = appContext,
                            scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
                            rateLimiter = container.scanRateLimiter,
                            clock = MonotonicClock,
                        ),
                    )
                }
            })
            NearbyScreen(
                viewModel = vm,
                onBack = { route = Route.HOME },
                onPick = { type, value, label ->
                    editId = NEW_ENTRY
                    prefillType = type.name
                    prefillValue = value
                    prefillLabel = label
                    route = Route.FORM
                },
            )
        }
        Route.SETTINGS -> {
            val vm = viewModel<SettingsViewModel>(factory = viewModelFactory {
                initializer { SettingsViewModel(container.settingsRepository) }
            })
            SettingsScreen(
                viewModel = vm,
                onBack = { route = Route.HOME },
                onOpenDiagnostics = { route = Route.DIAGNOSTICS },
            )
        }
        Route.DIAGNOSTICS -> DiagnosticsScreen(
            state = container.monitoringState,
            onBack = { route = Route.SETTINGS },
        )
    }
}
