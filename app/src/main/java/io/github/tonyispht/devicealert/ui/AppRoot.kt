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
import io.github.tonyispht.devicealert.ui.watchlist.WatchEntryFormScreen
import io.github.tonyispht.devicealert.ui.watchlist.WatchEntryFormViewModel
import io.github.tonyispht.devicealert.ui.watchlist.WatchListScreen
import io.github.tonyispht.devicealert.ui.watchlist.WatchListViewModel

private enum class Route { HOME, WATCH_LIST, FORM }

private const val NEW_ENTRY = 0L

/** Minimal state-based navigation: three screens, so no navigation library is needed yet. */
@Composable
fun AppRoot() {
    val container = (LocalContext.current.applicationContext as DeviceAlertApp).container
    var route by rememberSaveable { mutableStateOf(Route.HOME) }
    var editId by rememberSaveable { mutableLongStateOf(NEW_ENTRY) }

    BackHandler(enabled = route != Route.HOME) {
        route = if (route == Route.FORM) Route.WATCH_LIST else Route.HOME
    }

    when (route) {
        Route.HOME -> HomeScreen(onOpenWatchList = { route = Route.WATCH_LIST })
        Route.WATCH_LIST -> {
            val vm = viewModel<WatchListViewModel>(factory = watchListFactory(container))
            WatchListScreen(
                viewModel = vm,
                onBack = { route = Route.HOME },
                onAdd = { editId = NEW_ENTRY; route = Route.FORM },
                onEdit = { id -> editId = id; route = Route.FORM },
            )
        }
        Route.FORM -> {
            val id = editId
            val vm = viewModel<WatchEntryFormViewModel>(
                key = "form-$id",
                factory = formFactory(container, id.takeIf { it != NEW_ENTRY }),
            )
            WatchEntryFormScreen(
                viewModel = vm,
                isEdit = id != NEW_ENTRY,
                onClose = { route = Route.WATCH_LIST },
            )
        }
    }
}

private fun watchListFactory(container: AppContainer) = viewModelFactory {
    initializer { WatchListViewModel(container.watchListRepository) }
}

private fun formFactory(container: AppContainer, editId: Long?) = viewModelFactory {
    initializer { WatchEntryFormViewModel(container.watchListRepository, editId) }
}
