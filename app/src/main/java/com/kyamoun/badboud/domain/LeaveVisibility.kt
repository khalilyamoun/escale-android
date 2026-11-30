package com.kyamoun.badboud.domain

/** Activity and browser callbacks run on the main thread. The alarm receiver can read current on IO. */
class LeaveVisibility {
    data class Change(val visible: Boolean, val at: Long, val sequence: Long)

    private var started = 0
    private val shownTabs = mutableSetOf<Long>()
    var activityVisible = false
        private set
    @Volatile var current: Change? = null
        private set

    fun activityStarted(now: Long): Change? {
        started++
        activityVisible = true
        return update(now)
    }

    fun activityStopped(changingConfigurations: Boolean, now: Long): Change? {
        started--
        if (started == 0 && !changingConfigurations) activityVisible = false
        return update(now)
    }

    fun tabVisibility(id: Long, visible: Boolean, now: Long): Change? {
        if (visible) shownTabs.add(id) else shownTabs.remove(id)
        return update(now)
    }

    fun browserDisconnected(now: Long): Change? {
        shownTabs.clear()
        return update(now)
    }

    private fun update(now: Long): Change? {
        val visible = activityVisible || shownTabs.isNotEmpty()
        val last = current
        if (visible == (last?.visible ?: false)) return null
        return Change(visible, now, (last?.sequence ?: 0L) + 1).also { current = it }
    }
}
