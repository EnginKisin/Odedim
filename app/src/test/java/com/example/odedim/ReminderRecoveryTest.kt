package com.example.odedim

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class ReminderRecoveryTest {
    private val zone = ZoneId.of("Europe/Istanbul")
    private val payment = Payment(1, "Fatura", "100", LocalDate.of(2026, 12, 5),
        paymentTime = LocalTime.of(18, 30))
    private val due = Instant.parse("2026-12-05T15:30:00Z")

    private fun kinds(now: Instant, sent: Set<ReminderKind> = emptySet()) =
        ReminderTimes.pending(payment, now, zone, sent).map { it.kind }

    @Test fun restoringBeforeAnyReminderKeepsAllFour() {
        assertEquals(ReminderKind.entries.toList(), kinds(due.minusSeconds(90_000)))
    }

    @Test fun restoringBetweenRemindersRecoversTheLatestOneOnly() {
        assertEquals(listOf(ReminderKind.DAY_BEFORE, ReminderKind.TWO_HOURS,
            ReminderKind.THIRTY_MINUTES, ReminderKind.DUE), kinds(due.minusSeconds(43_200)))
        assertEquals(listOf(ReminderKind.TWO_HOURS, ReminderKind.THIRTY_MINUTES, ReminderKind.DUE),
            kinds(due.minusSeconds(3_600)))
        assertEquals(listOf(ReminderKind.THIRTY_MINUTES, ReminderKind.DUE),
            kinds(due.minusSeconds(60)))
    }

    @Test fun restoringAfterTheDeadlineRecoversOnlyTheDueReminderForUpToADay() {
        assertEquals(listOf(ReminderKind.DUE), kinds(due))
        assertEquals(listOf(ReminderKind.DUE), kinds(due.plusSeconds(86_399)))
        assertTrue(kinds(due.plusSeconds(86_400)).isEmpty())
        assertTrue(kinds(due.plusSeconds(172_800)).isEmpty())
    }

    @Test fun alreadyDeliveredLatestReminderNeverFallsBackToAnOlderMissedOne() {
        val sent = setOf(ReminderKind.TWO_HOURS)
        assertEquals(listOf(ReminderKind.THIRTY_MINUTES, ReminderKind.DUE),
            kinds(due.minusSeconds(3_600), sent))
        assertEquals(listOf(ReminderKind.THIRTY_MINUTES, ReminderKind.DUE),
            kinds(due.minusSeconds(3_000), sent))
        assertTrue(kinds(due.plusSeconds(1), setOf(ReminderKind.DUE)).isEmpty())
    }

    @Test fun nextBoundaryIsRecoveredEvenWhenTheEarlierReminderWasSent() {
        val sent = setOf(ReminderKind.TWO_HOURS)
        assertEquals(listOf(ReminderKind.THIRTY_MINUTES, ReminderKind.DUE),
            kinds(due.minusSeconds(1_800), sent))
        assertEquals(listOf(ReminderKind.DUE),
            kinds(due, sent + ReminderKind.THIRTY_MINUTES))
    }

    @Test fun clockMovingBackDoesNotRearmAnAlreadySentReminder() {
        assertEquals(listOf(ReminderKind.THIRTY_MINUTES, ReminderKind.DUE),
            kinds(due.minusSeconds(8_000), setOf(ReminderKind.TWO_HOURS)))
        assertTrue(kinds(due.minusSeconds(43_200), setOf(ReminderKind.DUE)).isEmpty())
    }

    @Test fun missingLegacyTimeNeverInventsACatchUpNotification() {
        assertTrue(ReminderTimes.pending(payment.copy(paymentTime = null), due, zone).isEmpty())
    }

    @Test fun oldCycleDeliveryDoesNotSuppressTheNextCycle() {
        val next = payment.copy(nextDueDate = payment.nextDueDate.plusDays(30))
        val plans = ReminderTimes.pending(next, due, zone)
        assertEquals(4, plans.size)
        assertTrue(plans.all { it.triggerAt > due })
        assertNotEquals(due, plans.first().dueAt)
    }
}
