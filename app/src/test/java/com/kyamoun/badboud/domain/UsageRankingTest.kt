package com.kyamoun.badboud.domain

import org.junit.Assert.*
import org.junit.Test

class UsageRankingTest {
    @Test fun legacyOpensBelongToTheMigratedSetupAndNewOpensRetainTheirSetupId() {
        val legacy = """{"id":"s","kind":"Service","time":100,"hour":12,"isoDay":5}"""
        val event = ConfigCodec.json.decodeFromString(OpenEvent.serializer(), legacy)
        assertEquals(HOME_SETUP_ID, event.setupId)
        val work = event.copy(setupId = "work")
        val encoded = ConfigCodec.json.encodeToString(OpenEvent.serializer(), work)
        assertEquals(work, ConfigCodec.json.decodeFromString(OpenEvent.serializer(), encoded))
    }

    private val now = 100L*86_400_000
    private val wifi = LinkRoute(false,LinkNetwork.Wifi)
    private val context = RankingContext(now,0,7,wifi,false)
    private val a = Suggestible("a",ItemKind.App)
    private val b = Suggestible("b",ItemKind.Service,true)
    private val c = Suggestible("c",ItemKind.App)
    private fun event(item: Suggestible,age: Long=0,hour: Int=0,day: Int=7,route: LinkRoute=wifi) =
        OpenEvent(item.id,item.kind,now-age,hour,day,route)
    private fun score(events: List<OpenEvent>,ctx: RankingContext=context,blocked:Set<String> = emptySet(),
                      options:List<Suggestible> = listOf(c,b,a)) = rankSuggestions(options,events,ctx,blocked,4)

    @Test fun coldStartUsesMostRecentAndOnlyAvailable() {
        val deleted=Suggestible("gone",ItemKind.App)
        val history=listOf(event(b,6),event(a,9),event(c,1),event(a,8),event(deleted))
        assertEquals(listOf(c,b,a),score(history))
        assertEquals(listOf(b,a),score(history,blocked=setOf(c.key)))
        assertTrue(score(listOf(event(a,91*86_400_000L))).isEmpty())
    }

    @Test fun contextWrapsAcrossMidnightAndWeekends() {
        val events = List(5) { event(a,hour=23,day=6) } + List(5) { event(c,hour=5,day=1) }
        assertEquals(a,score(events).first())
        assertEquals(c,score(events, context.copy(hour=5,isoDay=4)).first())
    }

    @Test fun decayVpnAndStableTies() {
        val events=List(5) { event(a) } + List(5) { event(b) }
        assertEquals(a,score(events).first())
        assertEquals(b,score(events,context.copy(route=wifi.copy(vpn=true))).first())
        assertEquals(a,score(events,context.copy(unreachable=true)).first())
        assertEquals(c,score(List(20) { event(a,28*86_400_000L) } + List(3) { event(c) }).first())
        assertEquals(listOf(a,c),score(List(5){event(a)}+List(5){event(c)}))
    }
}
