package com.kyamoun.badboud.domain

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min

@Serializable data class UsagePreferences(val includeExternal: Boolean = false, val blocked: Set<String> = emptySet())
@Serializable enum class ItemKind { Service, App }
fun usageKey(kind: ItemKind, id: String) = "${kind.name}:$id"

@Serializable data class OpenEvent(
    val id: String, val kind: ItemKind, val time: Long, val hour: Int, val isoDay: Int,
    val route: LinkRoute? = null, val external: Boolean = false, val setupId: String = HOME_SETUP_ID,
)
data class Suggestible(val id: String, val kind: ItemKind, val needsVpn: Boolean = false, val unreachable: Boolean = false) {
    val key = usageKey(kind, id)
}
data class RankingContext(val now: Long, val hour: Int, val isoDay: Int, val route: LinkRoute, val unreachable: Boolean)

fun rankSuggestions(
    available: List<Suggestible>, events: List<OpenEvent>, context: RankingContext,
    excluded: Set<String>, count: Int,
): List<Suggestible> {
    val recent = events.filter { it.time in (context.now - 90L * 86_400_000)..context.now }
    val byKey = recent.groupBy { usageKey(it.kind, it.id) }
    val cold = recent.size < 10
    return available.asSequence().filter { it.key !in excluded && it.key in byKey }.map { item ->
        val opens = byKey.getValue(item.key)
        val score = if (cold) opens.maxOf { it.time }.toDouble() else {
            val total = opens.sumOf { event ->
                val distance = abs(event.hour - context.hour)
                val proximity = 1.0 - min(distance, 24-distance) / 12.0
                val similarDay = (event.isoDay >= 6) == (context.isoDay >= 6)
                val decay = exp(-ln(2.0) * (context.now - event.time) / (7 * 86_400_000.0))
                decay * (1 + .65 * proximity + (if (similarDay) .35 else 0.0) +
                    (if (event.route?.network == context.route.network) .25 else 0.0) +
                    (if (event.route?.vpn == context.route.vpn) .2 else 0.0))
            }
            total * when {
                !item.needsVpn -> 1.0
                context.route.vpn -> 1.3
                context.unreachable || item.unreachable -> .25
                else -> 1.0
            }
        }
        item to score
    }.sortedWith(compareByDescending<Pair<Suggestible, Double>> { it.second }.thenBy { it.first.key })
        .take(count.coerceIn(3, 6)).map { it.first }.toList()
}
