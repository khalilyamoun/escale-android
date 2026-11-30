package com.kyamoun.badboud.domain

import java.time.DayOfWeek
import org.junit.Assert.*
import org.junit.Test

class WholeBackupTest {
    @Test fun mergingAnOlderScheduleKeepsLocalEditsAndOrder() {
        val off = VpnSchedule("off", VpnAction.Off, "08:00", enabled = false)
        val on = VpnSchedule("on")
        val local = Config().editSetup { it.copy(automation = Automation(listOf(off, on))) }
        val new = VpnSchedule("extra", VpnAction.On, "16:00")
        val incoming = Config().editSetup { it.copy(automation = Automation(listOf(on.copy(id = "duplicate"), off.copy(enabled = true), new))) }
        val merged = mergeBackup(local, incoming)
        assertEquals(listOf(off, on, new), merged.automation.schedules)
        assertEquals(merged, mergeBackup(merged, incoming))
    }

    @Test fun distinctFragmentsKeepTheirOwnDockPinsWhenServiceIdsCollide() {
        val status = Service("page", "Status", "https://proxy/ui#status")
        val backups = status.copy(name = "Backups", url = "https://proxy/ui#backups")
        val local = Config().editSetup { setup ->
            setup.copy(
                services = listOf(status),
                dockOrder = listOf("Service:page"),
            )
        }
        val incoming = local.editSetup { it.copy(services = listOf(backups)) }
        val merged = mergeBackup(local, incoming)
        assertEquals(listOf(status.url, backups.url), merged.services.map { it.url })
        assertEquals(merged.services.map { "Service:${it.id}" }, merged.dockKeys())
        assertEquals(merged, mergeBackup(merged, incoming))
    }

    private val theme = BuiltInThemes.byId.getValue("terminal").copy(id="personal",name="Lab",
        baseThemeId="terminal",colors=BuiltInThemes.byId.getValue("paper").colors.copy(accent="#0000E8"),
        isDark=false,shape=ThemeShape(17),density=ThemeDensity.Compact,iconStyle=IconStyle.FaviconTinted,
        iconShape=IconShape.Circle,fontFamily=ThemeFont.System,layout=Layout.List,columns=4,
        suggestions=SuggestionLayout(SuggestionPosition.AboveDock,6,false))
    private val pin = PinnedApp("a.b","a.b.Main",12)
    private val config = Config(
        appearance = Appearance(theme.id, listOf(theme), false, Layout.Compact, 5, IconStyle.MonogramOutline),
        security = AppLock(true, 15),
        launcher = LauncherOptions(true, true, true),
        pinnedApps = listOf(pin),
        privacy = UsagePreferences(true, setOf("App:${pin.id}")),
    ).editSetup { setup ->
        setup.copy(
            vpn=VpnConfig(true,VpnProviderId.WireGuard,"wg0","net.example",connectBeforeOpen=true),
            groups=listOf(Group("g","Storage")),
            services=listOf(Service("s","Files","https://lab/files","g",
                "https://lab/icon",null,"c",false,false,
                probeCertificate=ProbeCertificate("https://lab","AB".repeat(32)),notes="Rack 2")),
            checks=listOf(HealthCheck("c","NAS","https://lab",800,"any")),
            automation=Automation(listOf(VpnSchedule("cron",VpnAction.Off,"04:22",setOf(DayOfWeek.SUNDAY),false)),
                IdleOff(true,43,countDeviceTraffic=true),false,afterLeave=LeaveOff(300),askBeforeTurningOff=true),
            dockOrder=listOf("Service:s","App:${pin.id}"),
            blockedServices=setOf("s"),
            connectionQuality=QualitySettings(false,100,200,350,900,2,11,25,45),
        )
    }

    @Test fun completePortableConfigurationRoundTripsThroughStream() {
        val json = ConfigCodec.encode(config)
        assertEquals(config, ConfigCodec.decode(json.byteInputStream()))
        for (field in listOf("selectedThemeId","customThemes","blocked","connectionQuality","pinnedApps","security","notes","connectBeforeOpen","probeCertificate","dockOrder","afterLeave"))
            assertTrue(field in json)
        for (privateField in listOf("externalSince","certificateExpires","samples","events")) assertFalse(privateField in json)
    }

    @Test fun mergeRemapsReferencesAndKeepsLocalPreferences() {
        val localTheme = theme.copy(id="other",name="lab")
        val local = Config(appearance=Appearance(customThemes=listOf(localTheme))).editSetup { setup ->
            setup.copy(
                groups=listOf(Group("g","Other")),
                services=listOf(Service("s","Other","https://different")),
                checks=listOf(HealthCheck("c","Other","https://different")),
            )
        }
        val merged = mergeBackup(local,config)
        val added = merged.services.last()
        assertEquals("g-2",added.groupId)
        assertEquals("c-2",added.checkId)
        assertEquals("s-2",added.id)
        assertTrue("Service:s-2" in merged.blockedSuggestions)
        assertEquals("Lab (2)",merged.appearance.customThemes.last().name)
        assertEquals(local.security,merged.security)
        assertEquals(local.automation.afterLeave, merged.automation.afterLeave)
        assertEquals(local.automation.askBeforeTurningOff, merged.automation.askBeforeTurningOff)
        assertEquals(local.appearance.selectedThemeId,merged.appearance.selectedThemeId)
        assertEquals(merged,mergeBackup(merged,config))
        assertEquals(merged,ConfigCodec.decode(ConfigCodec.encode(merged)))
    }

    @Test fun mergeCoalescesCanonicalServiceUrlsAndPinIds() {
        val local = config.editSetup {
            it.copy(services = listOf(it.services.single().copy(id = "another", url = "https://LAB:443/files/")),
                dockOrder = emptyList(), blockedServices = emptySet())
        }
        val merged=mergeBackup(local,config)
        assertEquals(1,merged.services.size)
        assertEquals(listOf(pin),merged.pinnedApps)
        assertTrue("Service:another" in merged.blockedSuggestions)
    }
}
