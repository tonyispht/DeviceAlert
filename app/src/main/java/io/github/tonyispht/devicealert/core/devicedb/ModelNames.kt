package io.github.tonyispht.devicealert.core.devicedb

/**
 * Turns a model number read from a device (Device Information, 0x2A24) into a readable product name and a device type.
 * Apple identifiers come from the public lists of hardware identifiers; a few may be off by a revision, so the exact
 * model number is always kept next to the friendly name.
 */
object ModelNames {
    private val exact: Map<String, String> = mapOf(
        "MacBookPro14,1" to "MacBook Pro 13-inch (2017)", "MacBookPro15,1" to "MacBook Pro 15-inch (2018)",
        "MacBookPro16,1" to "MacBook Pro 16-inch (2019)", "MacBookPro17,1" to "MacBook Pro 13-inch (M1, 2020)",
        "MacBookPro18,1" to "MacBook Pro 16-inch (M1 Pro, 2021)", "MacBookPro18,2" to "MacBook Pro 16-inch (M1 Max, 2021)",
        "MacBookPro18,3" to "MacBook Pro 14-inch (M1 Pro, 2021)", "MacBookPro18,4" to "MacBook Pro 14-inch (M1 Max, 2021)",
        "Mac14,7" to "MacBook Pro 13-inch (M2, 2022)", "Mac14,9" to "MacBook Pro 14-inch (M2 Pro, 2023)",
        "Mac14,10" to "MacBook Pro 16-inch (M2 Pro, 2023)", "Mac15,3" to "MacBook Pro 14-inch (M3, 2023)",
        "MacBookAir8,1" to "MacBook Air (2018)", "MacBookAir9,1" to "MacBook Air (2020, Intel)",
        "MacBookAir10,1" to "MacBook Air (M1, 2020)", "Mac14,2" to "MacBook Air (M2, 2022)", "Mac14,15" to "MacBook Air 15-inch (M2, 2023)",
        "Macmini9,1" to "Mac mini (M1, 2020)", "Mac14,3" to "Mac mini (M2, 2023)", "iMac21,1" to "iMac 24-inch (M1, 2021)",
        "Mac13,1" to "Mac Studio (M1 Max, 2022)",
        "iPhone12,1" to "iPhone 11", "iPhone12,3" to "iPhone 11 Pro", "iPhone12,5" to "iPhone 11 Pro Max",
        "iPhone13,1" to "iPhone 12 mini", "iPhone13,2" to "iPhone 12", "iPhone13,3" to "iPhone 12 Pro", "iPhone13,4" to "iPhone 12 Pro Max",
        "iPhone14,4" to "iPhone 13 mini", "iPhone14,5" to "iPhone 13", "iPhone14,2" to "iPhone 13 Pro", "iPhone14,3" to "iPhone 13 Pro Max",
        "iPhone14,7" to "iPhone 14", "iPhone14,8" to "iPhone 14 Plus", "iPhone15,2" to "iPhone 14 Pro", "iPhone15,3" to "iPhone 14 Pro Max",
        "iPhone15,4" to "iPhone 15", "iPhone15,5" to "iPhone 15 Plus", "iPhone16,1" to "iPhone 15 Pro", "iPhone16,2" to "iPhone 15 Pro Max",
    )

    /** Product family from the start of the model number: (friendly family, device type). */
    private val families: List<Triple<String, String, String>> = listOf(
        Triple("MacBookPro", "MacBook Pro", "Computer"), Triple("MacBookAir", "MacBook Air", "Computer"),
        Triple("MacBook", "MacBook", "Computer"), Triple("Macmini", "Mac mini", "Computer"), Triple("iMac", "iMac", "Computer"),
        Triple("MacPro", "Mac Pro", "Computer"), Triple("Mac", "Mac", "Computer"),
        Triple("iPhone", "iPhone", "Phone"), Triple("iPad", "iPad", "Tablet"), Triple("iPod", "iPod", "Phone"),
        Triple("Watch", "Apple Watch", "Fitness tracker / watch"), Triple("AudioAccessory", "HomePod", "Speaker"),
        Triple("AppleTV", "Apple TV", "Streaming device"),
        Triple("SM-R", "Samsung Galaxy Watch / Buds", "Fitness tracker / watch"), Triple("SM-T", "Samsung Galaxy Tab", "Tablet"),
        Triple("SM-", "Samsung Galaxy", "Phone"), Triple("Pixel", "Google Pixel", "Phone"),
    )

    /** (readable name, device type) or null when the model number means nothing to the database. */
    fun lookup(model: String): Pair<String, String>? {
        val m = model.trim()
        if (m.length < 3) return null
        val type = families.firstOrNull { m.startsWith(it.first) }?.takeIf { fam ->
            // "Mac" and "Watch" are short: require the next character to look like a model number, not a word.
            val rest = m.removePrefix(fam.first)
            fam.first.endsWith("-") || rest.isEmpty() || rest[0].isDigit() || rest[0] == '-'
        } ?: return null
        val name = exact[m] ?: (type.second + " (" + m + ")")
        return name to type.third
    }
}
