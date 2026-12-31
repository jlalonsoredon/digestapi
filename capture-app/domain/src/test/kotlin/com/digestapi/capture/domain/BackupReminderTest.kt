package com.digestapi.capture.domain

import java.time.Duration
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BackupReminderTest {
    private val now = Instant.parse("2026-12-31T10:00:00Z")
    private fun ago(days: Long, millis: Long = 0) = now - Duration.ofDays(days) - Duration.ofMillis(millis)

    @Test
    fun `con siete días justos no avisa y un instante después sí`() {
        assertNull(BackupReminder.daysWaiting(listOf(ago(7)), null, now))
        assertEquals(7, BackupReminder.daysWaiting(listOf(ago(7, 1)), null, now))
    }

    @Test
    fun `cuenta desde lo más antiguo sin copiar`() =
        assertEquals(20, BackupReminder.daysWaiting(listOf(ago(2), ago(20), ago(9)), null, now))

    @Test
    fun `lo que ya está en la copia no cuenta`() {
        assertNull(BackupReminder.daysWaiting(listOf(ago(20), ago(3)), ago(10), now))
        assertEquals(9, BackupReminder.daysWaiting(listOf(ago(20), ago(9)), ago(10), now))
        assertNull(BackupReminder.daysWaiting(listOf(ago(20)), ago(20), now))
    }

    @Test
    fun `sin nada aprobado no avisa`() = assertNull(BackupReminder.daysWaiting(emptyList(), null, now))
}
