package com.example.odedim

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class PaymentIntervalTest {
    private val paidOn = LocalDate.of(2026, 12, 10)
    private val time = LocalTime.of(18, 30)
    private fun payment(days: Int = 30) = Payment(1, "Fatura", "100.00", paidOn,
        repeatRule = RepeatRule(intervalDays = days), paymentTime = time)

    @Test fun existingRulesStillDefaultToThirtyDays() {
        assertEquals(30, RepeatRule().intervalDays)
        assertEquals(LocalDate.of(2027, 1, 9), payment().markPaid(paidOn.atTime(time), 5).nextDueDate)
    }

    @Test fun selectedIntervalStartsFromTheActualPaymentDate() {
        mapOf(
            7 to LocalDate.of(2026, 12, 17),
            14 to LocalDate.of(2026, 12, 24),
            45 to LocalDate.of(2027, 1, 24),
            365 to LocalDate.of(2027, 12, 10)
        ).forEach { (days, expected) ->
            val paid = payment(days).markPaid(paidOn.atTime(time), 5)
            assertEquals(expected, paid.nextDueDate)
            assertEquals(paidOn, paid.history.single().paidOn)
            assertEquals(time, paid.paymentTime)
        }
    }

    @Test fun earlyAndLatePaymentsUseTheirActualDateRatherThanTheOldDeadline() {
        val early = payment(14).markPaid(LocalDate.of(2026, 12, 1).atTime(time), 5)
        val late = payment(14).markPaid(LocalDate.of(2026, 12, 20).atTime(time), 5)
        assertEquals(LocalDate.of(2026, 12, 15), early.nextDueDate)
        assertEquals(LocalDate.of(2027, 1, 3), late.nextDueDate)
    }

    @Test fun shortIntervalsCrossLeapDaysAndYearsCorrectly() {
        assertEquals(LocalDate.of(2024, 2, 29),
            PaymentSchedule.nextDueDate(RepeatRule(intervalDays = 29), paidOn, LocalDate.of(2024, 1, 31), 5))
        assertEquals(LocalDate.of(2024, 3, 1),
            PaymentSchedule.nextDueDate(RepeatRule(intervalDays = 2), paidOn, LocalDate.of(2024, 2, 28), 5))
        assertEquals(LocalDate.of(2027, 1, 1),
            PaymentSchedule.nextDueDate(RepeatRule(intervalDays = 1), paidOn, LocalDate.of(2026, 12, 31), 5))
    }

    @Test fun creatingFirstDueOrRecordingAnEarlierPaymentKeepsTheirDifferentMeaning() {
        val today = LocalDate.of(2026, 12, 12)
        val rule = RepeatRule(intervalDays = 14)
        val first = createPayment(1, "Fatura", "100", rule, null, time, today, 5,
            firstDueDate = LocalDate.of(2027, 1, 1))
        assertEquals(LocalDate.of(2027, 1, 1), first.nextDueDate)
        assertTrue(first.history.isEmpty())
        val recorded = createPayment(2, "Fatura", "100", rule, paidOn, time, today, 5)
        assertEquals(LocalDate.of(2026, 12, 24), recorded.nextDueDate)
        assertEquals(paidOn, recorded.history.single().paidOn)
    }

    @Test fun editingIntervalPreservesCurrentDueAndHistoryAndAppliesToTheNextPayment() {
        val paid = payment().markPaid(paidOn.atTime(time), 5)
        val edited = paid.edited("Yeni ad", "120.00", RepeatRule(intervalDays = 14),
            paid.nextDueDate, time, PaymentCurrency.USD)
        assertEquals(paid.nextDueDate, edited.nextDueDate)
        assertEquals(paid.history, edited.history)
        assertEquals(14, edited.repeatRule.intervalDays)
        val next = edited.markPaid(edited.nextDueDate.atTime(time), 5)
        assertEquals(LocalDate.of(2027, 1, 23), next.nextDueDate)
        val undo = next.undoLastPayment(5)
        assertEquals(edited.nextDueDate, undo.nextDueDate)
        assertEquals(edited.history, undo.history)
        assertEquals(14, undo.repeatRule.intervalDays)
    }

    @Test fun oneDayIntervalWaitsForDueTimeToPreventRepeatedPaymentsForTheSameDate() {
        val paidAt = paidOn.atTime(time)
        val paid = payment(1).markPaid(paidAt, 5)
        assertTrue(paid.isPaymentLocked(paidAt))
        assertEquals(paid, paid.markPaid(paidAt, 5))
        assertEquals(paid, paid.markPaid(paidAt.plusMinutes(1), 5))
        assertTrue(paid.isPaymentLocked(LocalDate.of(2026, 12, 11).atTime(18, 29)))
        assertFalse(paid.isPaymentLocked(LocalDate.of(2026, 12, 11).atTime(time)))
        val next = paid.markPaid(LocalDate.of(2026, 12, 11).atTime(time), 5)
        assertEquals(LocalDate.of(2026, 12, 12), next.nextDueDate)
        assertEquals(2, next.history.size)
        assertTrue(next.isPaymentLocked(LocalDate.of(2026, 12, 11).atTime(time)))
    }

    @Test fun allFourRemindersFollowTheNewIntervalAndPreservePaymentTime() {
        val paid = payment(14).markPaid(paidOn.atTime(time), 5)
        val plans = ReminderTimes.forPayment(paid, ZoneId.of("Europe/Istanbul"))
        assertEquals(4, plans.size)
        assertEquals(Instant.parse("2026-12-24T15:30:00Z"), plans.last().dueAt)
        assertEquals(Instant.parse("2026-12-23T15:30:00Z"), plans.first().triggerAt)
    }

    @Test fun invalidIntervalsAreRejectedAndFixedRulesKeepTheirCalendarBehavior() {
        listOf(-1, 0, 366, Int.MAX_VALUE).forEach { days ->
            assertThrows(IllegalArgumentException::class.java) { RepeatRule(intervalDays = days) }
        }
        assertEquals(LocalDate.of(2027, 1, 20),
            PaymentSchedule.nextDueDate(RepeatRule(RepeatType.MONTHLY_DAY, 20, 14),
                LocalDate.of(2026, 12, 20), paidOn, 5))
        assertEquals(LocalDate.of(2027, 1, 5),
            PaymentSchedule.nextDueDate(RepeatRule(RepeatType.SALARY_DAY, intervalDays = 14),
                LocalDate.of(2026, 12, 5), paidOn, 5))
    }
}
