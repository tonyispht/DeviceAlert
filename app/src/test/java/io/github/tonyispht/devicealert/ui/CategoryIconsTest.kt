package io.github.tonyispht.devicealert.ui

import io.github.tonyispht.devicealert.core.DeviceCategory
import io.github.tonyispht.devicealert.ui.common.CategoryIcons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryIconsTest {
    @Test fun everyCategoryHasAnIcon() {
        DeviceCategory.entries.forEach { assertTrue(it.name, CategoryIcons.of(it).isNotBlank()) }
        assertEquals(CategoryIcons.UNKNOWN, CategoryIcons.of(null))
    }

    @Test fun vehiclesUseTheCar() {
        assertEquals(CategoryIcons.CAR, CategoryIcons.of(DeviceCategory.VEHICLES))
        assertEquals("🎧", CategoryIcons.of(DeviceCategory.of("Headphones / earbuds")))
    }
}
