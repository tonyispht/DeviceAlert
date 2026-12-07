package io.github.tonyispht.devicealert.alert

import io.github.tonyispht.devicealert.AppContainer
import io.github.tonyispht.devicealert.core.AlertAction
import io.github.tonyispht.devicealert.core.AlertActionPlan
import io.github.tonyispht.devicealert.core.MacAddress
import io.github.tonyispht.devicealert.data.DetectionEntity

/** Carries out what the user chose about a stored alert, from the notification or the details screen. Main thread. */
object AlertActions {
    /** Returns a short line saying what was done. Locate is handled by the screens, not here. */
    suspend fun perform(container: AppContainer, row: DetectionEntity, action: AlertAction): String {
        val keys = row.keyList()
        val done = when (action) {
            AlertAction.LOCATE -> return ""
            AlertAction.MINE -> {
                val macs = keys.mapNotNull { MacAddress.normalize(it) }
                macs.forEach { container.ignoredDeviceRepository.add(it, row.advertisedName ?: row.label) }
                "Marked as yours. Manage these in Settings."
            }
            AlertAction.NOT_THIS -> {
                container.clusterController.ignore(keys)
                "These no longer count towards any cluster."
            }
            AlertAction.QUIET_CLUSTER -> {
                container.clusterController.setAlerting(row.address.substringAfter(':'), false)
                "This cluster is now shown without sound."
            }
            AlertAction.DISABLE_ENTRY -> {
                container.watchListRepository.setEnabled(row.entryId, false)
                "Watch entry turned off."
            }
            AlertAction.DISABLE_CATEGORY -> {
                AlertActionPlan.categoryOf(row.entryId)?.let { container.settingsRepository.setCategoryWatched(it.name, false) }
                "Category no longer watched."
            }
            AlertAction.DISABLE_SENSOR_RULE -> {
                AlertActionPlan.sensorRuleOf(row.entryId)?.let { container.sensorRepository.setRuleEnabled(it, false) }
                "Sensor alert turned off."
            }
        }
        container.alertCoordinator.dismiss(row.address)
        return done
    }
}
