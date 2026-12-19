package com.example.odedim

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class PaymentTimingTest {
    private val due = LocalDateTime.of(2026, 12, 5, 18, 30)
    private val unpaid = Payment(1, "Fatura", "100", due.toLocalDate(),
        paymentTime = due.toLocalTime())
    private val locked = unpaid.copy(periodPaid = true)

    @Test fun nextCycleOpensExactlyOneDayBeforeDueForEveryRepeatType() {
        val opensAt = due.minusDays(1)
        listOf(
            RepeatRule(), RepeatRule(intervalDays = 2), RepeatRule(intervalDays = 365),
            RepeatRule(RepeatType.MONTHLY_DAY, 5), RepeatRule(RepeatType.SALARY_DAY)
        ).forEach { rule ->
            val payment = locked.copy(repeatRule = rule)
            assertTrue(payment.isPaymentLocked(opensAt.toLocalDate().atStartOfDay()))
            assertTrue(payment.isPaymentLocked(opensAt.minusMinutes(1)))
            assertTrue(payment.isPaymentLocked(opensAt.minusNanos(1)))
            assertFalse(payment.isPaymentLocked(opensAt))
            assertFalse(payment.isPaymentLocked(opensAt.plusMinutes(1)))
            assertFalse(payment.isPaymentLocked(due))
            assertFalse(payment.isPaymentLocked(due.plusMinutes(1)))
        }
    }

    @Test fun buttonOpensAtTheDayBeforeReminderTime() {
        val zone = ZoneId.of("Europe/Istanbul")
        val reminder = ReminderTimes.forPayment(locked, zone)
            .single { it.kind == ReminderKind.DAY_BEFORE }
        val opensAt = LocalDateTime.ofInstant(reminder.triggerAt, zone)
        assertTrue(locked.isPaymentLocked(opensAt.minusNanos(1)))
        assertFalse(locked.isPaymentLocked(opensAt))
        assertFalse(locked.isOverdue(opensAt))
    }

    @Test fun earlyOpeningCrossesMonthYearAndLeapDayBoundaries() {
        listOf(
            LocalDateTime.of(2027, 1, 1, 9, 15),
            LocalDateTime.of(2028, 3, 1, 9, 15)
        ).forEach { deadline ->
            val payment = locked.copy(nextDueDate = deadline.toLocalDate(),
                paymentTime = deadline.toLocalTime())
            val opensAt = deadline.minusDays(1)
            assertTrue(payment.isPaymentLocked(opensAt.minusMinutes(1)))
            assertFalse(payment.isPaymentLocked(opensAt))
            assertFalse(payment.isOverdue(opensAt))
        }
    }

    @Test fun dueColorStillChangesAtTheExactDueMinute() {
        assertFalse(unpaid.isOverdue(due.minusDays(1)))
        assertFalse(unpaid.isOverdue(due.minusNanos(1)))
        assertTrue(unpaid.isOverdue(due))
        assertTrue(unpaid.isOverdue(due.plusMinutes(1)))
        assertTrue(unpaid.isOverdue(due.plusDays(1)))
    }

    @Test fun actualPaymentCannotBypassTheTimeLockAndNextCycleKeepsSelectedTime() {
        val opensAt = due.minusDays(1)
        assertEquals(locked, locked.markPaid(opensAt.minusMinutes(1), 5))
        val paid = locked.markPaid(due, 5)
        assertEquals(due.toLocalDate().plusDays(30), paid.nextDueDate)
        assertEquals(LocalTime.of(18, 30), paid.paymentTime)
        assertEquals(due.toLocalDate(), paid.history.single().paidOn)
        assertTrue(paid.isPaymentLocked(due.plusMinutes(1)))
        assertEquals(paid, paid.markPaid(due.plusMinutes(1), 5))
    }

    @Test fun earlyPaymentStartsIntervalFromActualDateRelocksAndCanBeUndone() {
        val paidAt = due.minusDays(1)
        val paid = locked.markPaid(paidAt, 5)
        assertEquals(paidAt.toLocalDate().plusDays(30), paid.nextDueDate)
        assertEquals(PaymentRecord(paidAt.toLocalDate(), due.toLocalDate(), "100", PaymentCurrency.TRY),
            paid.history.single())
        assertTrue(paid.isPaymentLocked(paidAt))
        assertEquals(paid, paid.markPaid(paidAt.plusMinutes(1), 5))
        val undone = paid.undoLastPayment(5)
        assertEquals(locked.nextDueDate, undone.nextDueDate)
        assertEquals(locked.history, undone.history)
        assertFalse(undone.isPaymentLocked(paidAt))
    }

    @Test fun unpaidFirstCycleCanStillBeSettledEarly() {
        val early = due.minusDays(2).withHour(9)
        assertFalse(unpaid.isPaymentLocked(early))
        val paid = unpaid.markPaid(early, 5)
        assertEquals(early.toLocalDate().plusDays(30), paid.nextDueDate)
        assertEquals(early.toLocalDate(), paid.history.single().paidOn)
    }

    @Test fun undoUnlocksTheRestoredPeriodEvenBeforeItsDeadline() {
        val early = due.minusDays(2)
        val restored = unpaid.markPaid(early, 5).undoLastPayment(5)
        assertEquals(unpaid, restored)
        assertFalse(restored.isPaymentLocked(early))
        assertFalse(restored.isOverdue(early))
    }

    @Test fun fixedAndSalaryRulesKeepTheirTimeWhenShortMonthsAreClamped() {
        listOf(RepeatRule(RepeatType.MONTHLY_DAY, 31), RepeatRule(RepeatType.SALARY_DAY))
            .forEach { rule ->
                val january = unpaid.copy(nextDueDate = LocalDate.of(2027, 1, 31), repeatRule = rule)
                val paid = january.markPaid(LocalDateTime.of(2027, 1, 31, 18, 30), 31)
                val february = LocalDateTime.of(2027, 2, 28, 18, 30)
                assertEquals(february, paid.dueDateTime)
                val opensAt = february.minusDays(1)
                assertTrue(paid.isPaymentLocked(opensAt.minusMinutes(1)))
                assertFalse(paid.isPaymentLocked(opensAt))
                val next = paid.markPaid(opensAt, 31)
                assertEquals(LocalDateTime.of(2027, 3, 31, 18, 30), next.dueDateTime)
                assertEquals(LocalDate.of(2027, 2, 28), next.history.last().dueDate)
                assertEquals(LocalDate.of(2027, 2, 27), next.history.last().paidOn)
                assertTrue(next.isPaymentLocked(opensAt))
            }
    }

    @Test fun overdueFilterChangesAtTheSameMinuteAsTheCard() {
        val filter = PaymentListFilter(due = DueFilter.OVERDUE)
        assertTrue(filter.apply(listOf(locked), "", due.minusMinutes(1)).isEmpty())
        assertEquals(listOf(locked), filter.apply(listOf(locked), "", due))
        assertEquals(listOf(locked), filter.apply(listOf(locked), "", due.plusMinutes(1)))
        val next = locked.markPaid(due, 5)
        assertTrue(filter.apply(listOf(next), "", due).isEmpty())
        val restored = next.undoLastPayment(5)
        assertEquals(listOf(restored), filter.apply(listOf(restored), "", due))
    }

    @Test fun dueSortOrdersDifferentTimesOnTheSameDay() {
        val early = unpaid.copy(id = 2, paymentTime = LocalTime.of(9, 0))
        val late = unpaid.copy(id = 3, paymentTime = LocalTime.of(20, 0))
        val data = listOf(late, unpaid, early)
        assertEquals(listOf(early, unpaid, late),
            PaymentListFilter(sort = PaymentSort.DUE_ASCENDING).apply(data, "", due))
        assertEquals(listOf(late, unpaid, early),
            PaymentListFilter(sort = PaymentSort.DUE_DESCENDING).apply(data, "", due))
    }

    @Test fun midnightDeadlineUsesTheNewDayAndLegacyMissingTimeUsesEndOfDay() {
        val midnight = locked.copy(paymentTime = LocalTime.MIDNIGHT)
        val start = due.toLocalDate().atStartOfDay()
        assertTrue(midnight.isPaymentLocked(start.minusDays(1).minusNanos(1)))
        assertFalse(midnight.isPaymentLocked(start.minusDays(1)))
        assertFalse(midnight.isOverdue(start.minusDays(1)))
        assertTrue(midnight.isOverdue(start))
        val legacy = locked.copy(paymentTime = null)
        val legacyOpensAt = due.toLocalDate().minusDays(1).atTime(LocalTime.MAX)
        assertTrue(legacy.isPaymentLocked(legacyOpensAt.minusNanos(1)))
        assertFalse(legacy.isPaymentLocked(legacyOpensAt))
        assertFalse(legacy.isOverdue(due))
        assertTrue(legacy.isOverdue(due.toLocalDate().plusDays(1).atStartOfDay()))
    }
}
