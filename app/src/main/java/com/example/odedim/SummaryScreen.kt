package com.example.odedim

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.odedim.ui.theme.OdedimTheme
import java.time.LocalDate
import java.time.YearMonth

@Composable
internal fun SummaryScreen(payments: List<Payment>, today: LocalDate, onClose: () -> Unit) {
    PaymentPage(stringResource(R.string.summary_title), busy = false, onClose = onClose) { padding ->
        SummaryContent(payments, today, padding)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SummaryContent(
    payments: List<Payment>, today: LocalDate, padding: PaddingValues = PaddingValues(),
    initialPeriod: Int = 1
) {
    var currency by rememberSaveable { mutableStateOf(PaymentCurrency.TRY) }
    var period by rememberSaveable { mutableStateOf(initialPeriod) }
    var periodMenu by remember { mutableStateOf(false) }
    val summary = remember(payments, today, currency, period) {
        PaymentSummaries.calculate(payments, today, currency, period)
    }
    val amountsUnknown = summary.paymentCount == 0 && summary.unknownAmountCount > 0
    LazyColumn(
        modifier = Modifier.fillMaxSize().consumeWindowInsets(padding).testTag("summary_list"),
        contentPadding = PaddingValues(
            start = 20.dp, end = 20.dp,
            top = padding.calculateTopPadding() + 16.dp,
            bottom = padding.calculateBottomPadding() + 24.dp
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                PaymentCurrency.entries.forEachIndexed { index, option ->
                    SegmentedButton(
                        selected = currency == option,
                        onClick = { currency = option },
                        shape = SegmentedButtonDefaults.itemShape(index, PaymentCurrency.entries.size)
                    ) { Text(option.label) }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.summary_period),
                    style = MaterialTheme.typography.titleSmall)
                Box {
                    TextButton(onClick = { periodMenu = true }) {
                        Text(stringResource(R.string.summary_period_label, period) + " ▾")
                    }
                    DropdownMenu(expanded = periodMenu, onDismissRequest = { periodMenu = false }) {
                        PaymentSummaries.periods.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.summary_period_label, option)) },
                                onClick = { period = option; periodMenu = false }
                            )
                        }
                    }
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer
            )) {
                Column(Modifier.fillMaxWidth().padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.summary_total_paid),
                        style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (amountsUnknown) "—"
                        else TurkishMoney.formatCurrency(summary.totalAmount.toPlainString(), currency),
                        modifier = Modifier.testTag("summary_total_amount"),
                        style = MaterialTheme.typography.headlineLarge
                    )
                    Text(stringResource(R.string.summary_date_range,
                        formatPaymentDate(summary.startDate), formatPaymentDate(summary.endDate)),
                        style = MaterialTheme.typography.bodyMedium)
                    Text(stringResource(R.string.summary_payment_count, summary.paymentCount),
                        style = MaterialTheme.typography.bodyMedium)
                    if (summary.unknownAmountCount > 0) {
                        Text(stringResource(R.string.summary_unknown_amounts, summary.unknownAmountCount),
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SummaryMetric(
                    title = stringResource(R.string.summary_monthly_average),
                    value = if (amountsUnknown) "—" else TurkishMoney.formatCurrency(
                        summary.monthlyAverage.toPlainString(), currency),
                    detail = stringResource(R.string.summary_average_scope, period),
                    valueTag = "summary_monthly_average",
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                SummaryMetric(
                    title = stringResource(R.string.summary_on_time),
                    value = summary.onTimePercent?.let { "%$it" } ?: "—",
                    detail = if (summary.historyCount == 0) stringResource(R.string.summary_no_records)
                        else stringResource(R.string.summary_on_time_count,
                            summary.onTimeCount, summary.historyCount),
                    valueTag = "summary_on_time",
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }
        }
        item {
            Text(stringResource(R.string.summary_rate_scope),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item { SummaryChart(summary) }
        if (summary.payments.isNotEmpty()) {
            item { PaymentBreakdown(summary) }
        }
        item {
            Text(stringResource(R.string.summary_scope_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (summary.unknownAmountCount > 0) {
            item {
                Text(stringResource(R.string.summary_legacy_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun SummaryMetric(
    title: String, value: String, detail: String, valueTag: String, modifier: Modifier
) {
    Card(modifier, colors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    )) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, modifier = Modifier.testTag(valueTag),
                style = MaterialTheme.typography.titleLarge)
            Text(detail, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PaymentBreakdown(summary: PaymentSummary) {
    Card(colors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    )) {
        Column(Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.summary_top_payments),
                style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.summary_top_payments_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            summary.payments.take(3).forEach { payment ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(payment.name, style = MaterialTheme.typography.bodyLarge)
                        Text(stringResource(R.string.summary_payment_count, payment.paymentCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(TurkishMoney.formatCurrency(payment.amount.toPlainString(), summary.currency),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Preview(showBackground = true, locale = "tr", widthDp = 390, heightDp = 1100)
@Composable
private fun SummaryPreview() = SummaryPreviewContent(1)

@Preview(showBackground = true, locale = "tr", widthDp = 390, heightDp = 1100)
@Composable
private fun Summary24MonthPreview() = SummaryPreviewContent(24)

@Composable
private fun SummaryPreviewContent(period: Int) {
    val today = LocalDate.of(2026, 11, 14)
    val records = List(22) { index ->
        val month = YearMonth.of(2025, 1).plusMonths(index.toLong())
        PaymentRecord(month.atDay(5), month.atDay(7), (900 + index * 70).toString(), PaymentCurrency.TRY)
    } + listOf(
        PaymentRecord(today.minusDays(7), today.minusDays(8), "2800.00", PaymentCurrency.TRY),
        PaymentRecord(today.minusDays(1), today, "2800.00", PaymentCurrency.TRY)
    )
    OdedimTheme {
        Surface {
            SummaryContent(
                listOf(
                    Payment(1, "Kredi", "2800", today.plusDays(2), history = records),
                    Payment(2, "İnternet", "450", today.plusDays(4), history = listOf(
                        PaymentRecord(today.minusDays(4), today.minusDays(3), "450.00", PaymentCurrency.TRY)
                    )),
                    Payment(3, "Abonelik", "9.99", today.plusDays(3), currency = PaymentCurrency.USD)
                ), today, initialPeriod = period
            )
        }
    }
}
