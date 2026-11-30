package com.kyamoun.badboud.domain

/** A user tap refreshes one setup at most once a minute. A reboot starts a new elapsed clock. */
internal fun allowWidgetRefresh(elapsed: Long, previous: Long?): Boolean =
    previous == null || elapsed < previous || elapsed - previous >= 60_000L
