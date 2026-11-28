package com.example.odedim

import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test

class PaymentSummaryPeriodTest {
    private val today = LocalDate.of(2026, 11, 14)
    private fun record(date: LocalDate, amount: String = "10.00",
        currency: PaymentCurrency = PaymentCurrency.TRY, due: LocalDate = date) =
        PaymentRecord(date, due, amount, currency)
    private fun payment(id: Long, records: List<PaymentRecord>, name: String = "Fatura") =
        Payment(id, name, "999.00", today.plusDays(5), history = records)
    private fun summary(payments: List<Payment>, period: Int = 1,
        currency: PaymentCurrency = PaymentCurrency.TRY) =
        PaymentSummaries.calculate(payments, today, currency, period)

    @Test fun periodChoiceUpdatesTotalMonthlyAverageCountsAndRateTogether() {
        val records = listOf(record(today, "300.00"),
            record(today.minusMonths(1), "900.00", due = today.minusMonths(1).minusDays(1)))
        val one = summary(listOf(payment(1, records)))
        val three = summary(listOf(payment(1, records)), 3)
        assertEquals(BigDecimal("300.00"), one.totalAmount)
        assertEquals(BigDecimal("300.00"), one.monthlyAverage)
        assertEquals(1, one.paymentCount)
        assertEquals(100, one.onTimePercent)
        assertEquals(BigDecimal("1200.00"), three.totalAmount)
        assertEquals(BigDecimal("400.00"), three.monthlyAverage)
        assertEquals(2, three.paymentCount)
        assertEquals(50, three.onTimePercent)
    }

    @Test fun dailyValuesUseActualPaidDateAndCombinePaymentsOnTheSameDay() {
        val actual = today.minusDays(2)
        val result = summary(listOf(
            payment(1, listOf(record(actual, "0.10", due = today))),
            payment(2, listOf(record(actual, "0.20", due = actual.minusDays(1)))),
            payment(3, listOf(record(today, "100.00", PaymentCurrency.USD)))
        ))
        val day = result.days.single { it.date == actual }
        assertEquals(BigDecimal("0.30"), day.amount)
        assertEquals(2, day.paymentCount)
        assertEquals(BigDecimal.ZERO, result.days.last().amount)
        assertEquals(50, result.onTimePercent)
        assertEquals(BigDecimal("0.30"), result.totalAmount)
    }

    @Test fun dailyRangeIncludesZerosAndStopsAtTodayWithoutInventingFutureDays() {
        val result = summary(listOf(payment(1, listOf(
            record(today.withDayOfMonth(1)), record(today), record(today.plusDays(1))
        ))))
        assertEquals(14, result.days.size)
        assertEquals(today.withDayOfMonth(1), result.days.first().date)
        assertEquals(today, result.days.last().date)
        assertEquals(12, result.days.count { it.paymentCount == 0 })
        assertEquals(2, result.paymentCount)
    }

    @Test fun dailyAndMonthlySumsAlwaysAgreeWithPeriodCardsForEverySupportedWindow() {
        val data = listOf(payment(1, List(24) { offset ->
            record(today.minusMonths(offset.toLong()), (offset + 1).toString())
        }))
        PaymentSummaries.periods.forEach { period ->
            val result = summary(data, period)
            assertEquals(result.totalAmount,
                result.days.fold(BigDecimal.ZERO) { total, day -> total + day.amount })
            assertEquals(result.totalAmount,
                result.payments.fold(BigDecimal.ZERO) { total, payment -> total + payment.amount })
            assertEquals(result.paymentCount, result.days.sumOf { it.paymentCount })
            assertEquals(result.paymentCount, result.payments.sumOf { it.paymentCount })
            result.months.forEach { month ->
                assertEquals(month.amount, result.days.filter { YearMonth.from(it.date) == month.month }
                    .fold(BigDecimal.ZERO) { total, day -> total + day.amount })
            }
        }
    }

    @Test fun leapDayAndYearBoundariesAppearExactlyOnceInDailyData() {
        val date = LocalDate.of(2025, 1, 15)
        val result = PaymentSummaries.calculate(
            listOf(payment(1, listOf(record(LocalDate.of(2024, 2, 29), "29.00")))),
            date, PaymentCurrency.TRY, 24
        )
        assertEquals(LocalDate.of(2023, 2, 1), result.startDate)
        assertEquals(date, result.endDate)
        assertEquals(result.days.size, result.days.map { it.date }.distinct().size)
        assertEquals(BigDecimal("29.00"), result.days.single { it.date == LocalDate.of(2024, 2, 29) }.amount)
    }

    @Test fun monthlyAverageIncludesEmptyMonthsAndRoundsOnlyTheFinalResult() {
        val result = summary(listOf(payment(1, listOf(record(today, "0.10")))), 3)
        assertEquals(BigDecimal("0.10"), result.totalAmount)
        assertEquals(BigDecimal("0.03"), result.monthlyAverage)
        assertEquals(2, result.months.count { it.paymentCount == 0 })
    }

    @Test fun breakdownKeepsIdenticallyNamedPaymentsSeparateAndRanksTheirActualTotals() {
        val result = summary(listOf(
            payment(4, listOf(record(today, "20.00")), "Aynı isim"),
            payment(2, listOf(record(today, "10.00"), record(today.minusDays(1), "30.00")), "Aynı isim"),
            payment(1, listOf(record(today, "40.00")), "Kredi"),
            payment(3, listOf(record(today.minusMonths(1), "9999.00"))),
            payment(5, listOf(record(today, "9999.00", PaymentCurrency.USD)))
        ))
        assertEquals(listOf(1L, 2L, 4L), result.payments.map { it.paymentId })
        assertEquals(2, result.payments.single { it.paymentId == 2L }.paymentCount)
        assertEquals(BigDecimal("100.00"), result.totalAmount)
    }

    @Test fun unknownLegacyRecordsStayVisibleAsMissingWithoutInventingAmountsOrRates() {
        val legacy = PaymentRecord(today, today.minusDays(1))
        val result = summary(listOf(payment(1, listOf(legacy))))
        assertEquals(1, result.unknownAmountCount)
        assertEquals(1, result.days.last().unknownAmountCount)
        assertEquals(BigDecimal.ZERO, result.totalAmount)
        assertEquals(0, result.paymentCount)
        assertNull(result.onTimePercent)
        assertTrue(result.payments.isEmpty())
    }
}
