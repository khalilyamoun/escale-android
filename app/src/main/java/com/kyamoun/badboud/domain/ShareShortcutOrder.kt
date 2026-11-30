package com.kyamoun.badboud.domain

/** Keep actual visits across restarts. Unvisited setups follow the order chosen in Settings. */
internal fun recentShareSetups(active: String, setups: List<String>, previous: List<String>): List<String> =
    (listOf(active) + previous).distinct().filter { it in setups }

internal fun shareShortcutOrder(setups: List<String>, recent: List<String>, capacity: Int): List<String> =
    (recent + setups).distinct().filter { it in setups }.take(capacity.coerceIn(0, 4))
