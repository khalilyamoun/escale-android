package com.kyamoun.badboud.data

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import android.os.UserManager
import com.kyamoun.badboud.domain.*
import java.io.File
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

@Serializable private data class UsageJournal(
    val events: List<OpenEvent> = emptyList(),
    val externalSince: Long? = null,
    val externalSetupId: String = HOME_SETUP_ID,
)

class UsageHistory(private val context: Context, private val configs: ConfigStore) {
    private val disk = HistoryFile(File(context.noBackupFilesDir,"opens.json"), UsageJournal.serializer())
    private val mutex = Mutex()
    // Reads take place under the journal mutex on IO, after the dashboard's first frame.
    private var cachedJournal: UsageJournal? = null
    private var journal: UsageJournal
        get() = cachedJournal ?: disk.read(UsageJournal()).also { cachedJournal=it }
        set(value) { cachedJournal=value }
    private val cleared = MutableStateFlow(0)
    val clearRevision = cleared.asStateFlow()

    suspend fun record(setupId: String, id: String, kind: ItemKind, vpn: Boolean) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val event = event(setupId,id,kind,now,currentRoute(context).copy(vpn = vpn),external = false)
        mutex.withLock { save(journal.copy(events = journal.events + event),now) }
    }

    suspend fun counts(setupId: String, kind: ItemKind, id: String, external: Boolean): OpenCounts = withContext(Dispatchers.IO) {
        val allowed = external && hasUsageAccess()
        mutex.withLock { openCounts(journal.events.filter { it.setupId == setupId },kind,id,System.currentTimeMillis(),allowed) }
    }

    fun hasUsageAccess(): Boolean = context.getSystemService(AppOpsManager::class.java)
        .checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED

    suspend fun clear() = withContext(Dispatchers.IO) {
        mutex.withLock {
            val now = System.currentTimeMillis()
            save(journal.copy(events = emptyList(), externalSince = journal.externalSince?.let { now }),now)
            cleared.value++
        }
    }

    suspend fun setExternalPolling(enabled: Boolean) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val now = System.currentTimeMillis()
            val activeId = configs.config.value.activeSetupId
            val cursor = if (enabled && hasUsageAccess()) {
                journal.externalSince?.takeIf { journal.externalSetupId == activeId } ?: now
            } else null
            save(journal.copy(externalSince = cursor, externalSetupId = activeId),now)
        }
    }

    suspend fun snapshot(setupId: String, includeExternal: Boolean, apps: List<DrawerApp>): List<OpenEvent> = withContext(Dispatchers.IO) {
        mutex.withLock {
            val now = System.currentTimeMillis()
            val granted = includeExternal && hasUsageAccess()
            if (configs.config.value.activeSetupId != setupId) return@withLock emptyList<OpenEvent>()
            val from = journal.externalSince?.takeIf { journal.externalSetupId == setupId }
            val imported = if (granted && from != null && from <= now && apps.isNotEmpty()) {
                try { externalEvents(setupId,maxOf(from,now-RETENTION),now,apps) } catch (_: SecurityException) { emptyList() }
            } else emptyList()
            // Keep the cursor until the launchable-app inventory is ready.
            val next = if (!granted) null else if (apps.isEmpty()) from ?: now else now
            try { save(journal.copy(events = journal.events + imported, externalSince = next, externalSetupId = setupId),now) }
            catch (_: java.io.IOException) { /* Keep the last durable cursor and retry on resume. */ }
            journal.events.filter { it.setupId == setupId && (granted || !it.external) }
        }
    }

    private fun externalEvents(setupId: String, from: Long, now: Long, apps: List<DrawerApp>): List<OpenEvent> {
        val profile = context.getSystemService(UserManager::class.java).getSerialNumberForUser(Process.myUserHandle())
        val byPackage = apps.filter { it.pin.profileSerial == profile }.groupBy { it.pin.packageName }
        val feed = context.getSystemService(UsageStatsManager::class.java).queryEvents(from,now) ?: return emptyList()
        val row = UsageEvents.Event()
        val found = ArrayDeque<OpenEvent>()
        val internalTimes = journal.events.filter { it.kind == ItemKind.App && !it.external && it.time >= from - 5000 }.groupBy { it.id }
        var lastPackage: String? = null
        while (feed.hasNextEvent()) {
            feed.getNextEvent(row)
            if (row.eventType != UsageEvents.Event.MOVE_TO_FOREGROUND) continue
            val pkg = row.packageName
            if (pkg == lastPackage) continue
            lastPackage = pkg
            if (pkg == context.packageName) continue
            val group = byPackage[pkg] ?: continue
            val match = group.firstOrNull { it.pin.className == row.className } ?: group.first()
            if (internalTimes[match.id].orEmpty().any { kotlin.math.abs(it.time-row.timeStamp) <= 5000 }) continue
            if (found.size == 5000) found.removeFirst()
            found += event(setupId,match.id,ItemKind.App,row.timeStamp,null,true)
        }
        return found.toList()
    }

    private fun event(setupId: String, id: String, kind: ItemKind, time: Long, route: LinkRoute?, external: Boolean): OpenEvent {
        val local = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault())
        return OpenEvent(id,kind,time,local.hour,local.dayOfWeek.value,route,external,setupId)
    }

    private fun save(next: UsageJournal, now: Long) {
        val live = configs.config.value.setups.map { it.id }.toSet()
        val retained = next.events.filter { it.setupId in live && it.time in (now-RETENTION)..now }
        val bounded = next.copy(events = retained.groupBy { it.setupId }.values.flatMap { events ->
            events.sortedBy { it.time }.takeLast(5000)
        })
        if (bounded == journal) return
        disk.write(bounded)
        journal = bounded
    }

    private companion object { const val RETENTION = 90L * 86_400_000 }
}
