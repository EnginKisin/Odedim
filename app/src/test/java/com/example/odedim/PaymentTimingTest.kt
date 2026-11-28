package com.example.odedim

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.*
import org.junit.Test

class PaymentTimingTest {
    private val due = LocalDateTime.of(2026, 12, 5, 18, 30)
    private val unpaid = Payment(1, "Fatura", "100", due.toLocalDate(),
        paymentTime = due.toLocalTime())
    private val locked = unpaid.copy(periodPaid = true)

    @Test fun nextCycleStaysLockedUntilTheExactDueMinute() {
        assertTrue(locked.isPaymentLocked(due.toLocalDate().atStartOfDay()))
        assertTrue(locked.isPaymentLocked(due.minusMinutes(1)))
        assertTrue(locked.isPaymentLocked(due.minusNanos(1)))
        assertFalse(locked.isPaymentLocked(due))
        assertFalse(locked.isPaymentLocked(due.plusMinutes(1)))
    }

    @Test fun dueColorChangesAtTheSameMinuteAsTheButtonUnlocks() {
        assertFalse(unpaid.isOverdue(due.minusDays(1)))
        assertFalse(unpaid.isOverdue(due.minusNanos(1)))
        assertTrue(unpaid.isOverdue(due))
        assertTrue(unpaid.isOverdue(due.plusMinutes(1)))
        assertTrue(unpaid.isOverdue(due.plusDays(1)))
    }

    @Test fun actualPaymentCannotBypassTheTimeLockAndNextCycleKeepsSelectedTime() {
        assertEquals(locked, locked.markPaid(due.minusMinutes(1), 5))
        val paid = locked.markPaid(due, 5)
        assertEquals(due.toLocalDate().plusDays(30), paid.nextDueDate)
        assertEquals(LocalTime.of(18, 30), paid.paymentTime)
        assertEquals(due.toLocalDate(), paid.history.single().paidOn)
        assertTrue(paid.isPaymentLocked(due.plusMinutes(1)))
        assertEquals(paid, paid.markPaid(due.plusMinutes(1), 5))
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
                assertTrue(paid.isPaymentLocked(february.minusMinutes(1)))
                assertFalse(paid.isPaymentLocked(february))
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
        assertTrue(midnight.isPaymentLocked(start.minusNanos(1)))
        assertFalse(midnight.isPaymentLocked(start))
        assertTrue(midnight.isOverdue(start))
        val legacy = unpaid.copy(paymentTime = null)
        assertFalse(legacy.isOverdue(due))
        assertTrue(legacy.isOverdue(due.toLocalDate().plusDays(1).atStartOfDay()))
    }
}
