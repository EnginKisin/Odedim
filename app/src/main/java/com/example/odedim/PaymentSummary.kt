package com.example.odedim

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

data class MonthlyPaymentTotal(
    val month: YearMonth,
    val amount: BigDecimal,
    val paymentCount: Int,
    val unknownAmountCount: Int
)

data class DailyPaymentTotal(
    val date: LocalDate,
    val amount: BigDecimal,
    val paymentCount: Int,
    val unknownAmountCount: Int
)

data class PaymentTotal(
    val paymentId: Long,
    val name: String,
    val amount: BigDecimal,
    val paymentCount: Int
)

data class PaymentSummary(
    val currency: PaymentCurrency,
    val months: List<MonthlyPaymentTotal>,
    val days: List<DailyPaymentTotal>,
    val payments: List<PaymentTotal>,
    val onTimeCount: Int,
    val historyCount: Int,
    val unknownAmountCount: Int
) {
    val currentMonth: MonthlyPaymentTotal get() = months.last()
    val startDate: LocalDate get() = days.first().date
    val endDate: LocalDate get() = days.last().date
    val totalAmount: BigDecimal get() = months.fold(BigDecimal.ZERO) { total, month -> total + month.amount }
    val paymentCount: Int get() = months.sumOf { it.paymentCount }
    val monthlyAverage: BigDecimal get() =
        totalAmount.divide(BigDecimal(months.size), 2, RoundingMode.HALF_UP)
    val onTimePercent: Int? get() =
        if (historyCount == 0) null else (onTimeCount * 100.0 / historyCount).roundToInt()
}

object PaymentSummaries {
    val periods = listOf(1, 3, 6, 12, 24)

    /** Uses actual payment dates and recorded amounts/currencies, never today's edited amount. */
    fun calculate(
        payments: List<Payment>, today: LocalDate, currency: PaymentCurrency, monthCount: Int = 12
    ): PaymentSummary {
        require(monthCount in periods)
        val firstMonth = YearMonth.from(today).minusMonths(monthCount - 1L)
        val start = firstMonth.atDay(1)
        val entries = payments.flatMap { payment ->
            payment.history.takeLast(Payment.HISTORY_LIMIT)
                .filter { it.paidOn in start..today }
                .map { record -> payment to record }
        }
        val unknown = entries.map { it.second }.filter { !it.hasAmountSnapshot }
        val priced = entries.filter { (_, record) -> record.hasAmountSnapshot && record.currency == currency }
        val byMonth = priced.groupBy { YearMonth.from(it.second.paidOn) }
        val byDay = priced.groupBy { it.second.paidOn }
        val unknownByMonth = unknown.groupingBy { YearMonth.from(it.paidOn) }.eachCount()
        val unknownByDay = unknown.groupingBy { it.paidOn }.eachCount()
        fun total(records: List<Pair<Payment, PaymentRecord>>) =
            records.fold(BigDecimal.ZERO) { amount, entry ->
                amount + requireNotNull(entry.second.amount).toBigDecimal()
            }

        val months = List(monthCount) { index ->
            val month = firstMonth.plusMonths(index.toLong())
            val records = byMonth[month].orEmpty()
            MonthlyPaymentTotal(month, total(records), records.size, unknownByMonth[month] ?: 0)
        }
        val days = List(ChronoUnit.DAYS.between(start, today).toInt() + 1) { index ->
            val date = start.plusDays(index.toLong())
            val records = byDay[date].orEmpty()
            DailyPaymentTotal(date, total(records), records.size, unknownByDay[date] ?: 0)
        }
        val totals = priced.groupBy { it.first.id }.map { (id, records) ->
            PaymentTotal(id, records.first().first.name, total(records), records.size)
        }.sortedWith(compareByDescending<PaymentTotal> { it.amount }.thenBy { it.paymentId })

        return PaymentSummary(
            currency = currency, months = months, days = days, payments = totals,
            onTimeCount = priced.count { (_, record) -> record.paidOn <= record.dueDate },
            historyCount = priced.size,
            unknownAmountCount = unknown.size
        )
    }
}
