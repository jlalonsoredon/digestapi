package com.digestapi.capture.domain

import java.time.Duration
import java.time.Instant

object BackupReminder {
    private val LIMIT = Duration.ofDays(7)

    /** Días que lleva esperando lo más antiguo sin copiar, o nulo si no hay que avisar. */
    fun daysWaiting(approvals: List<Instant>, lastBackup: Instant?, now: Instant): Long? {
        val oldest = approvals.filter { lastBackup == null || it > lastBackup }.minOrNull() ?: return null
        return Duration.between(oldest, now).takeIf { it > LIMIT }?.toDays()
    }
}
