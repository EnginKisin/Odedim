package com.example.odedim

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private data class SummaryChartPoint(
    val key: String,
    val label: String,
    val axisLabel: String,
    val amount: BigDecimal,
    val count: Int,
    val unknown: Int
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SummaryChart(summary: PaymentSummary) {
    var daily by rememberSaveable(summary.months.size) { mutableStateOf(summary.months.size == 1) }
    var selectedMonth by rememberSaveable { mutableStateOf(summary.currentMonth.month.toString()) }
    var selectedDay by rememberSaveable {
        mutableStateOf(summary.days.lastOrNull { it.paymentCount > 0 }?.date?.toString()
            ?: summary.endDate.toString())
    }
    var monthMenu by remember { mutableStateOf(false) }
    val month = summary.months.firstOrNull { it.month.toString() == selectedMonth }
        ?: summary.currentMonth
    val locale = remember { Locale.forLanguageTag("tr-TR") }
    val monthFormat = remember { DateTimeFormatter.ofPattern("MMMM yyyy", locale) }
    val axisMonthFormat = remember { DateTimeFormatter.ofPattern("MMM\nyy", locale) }
    val dayFormat = remember { DateTimeFormatter.ofPattern("d MMMM", locale) }
    val points = remember(summary, daily, month.month) {
        if (daily) {
            summary.days.filter { YearMonth.from(it.date) == month.month }.map {
                SummaryChartPoint(it.date.toString(), it.date.format(dayFormat), it.date.dayOfMonth.toString(),
                    it.amount, it.paymentCount, it.unknownAmountCount)
            }
        } else summary.months.map {
            SummaryChartPoint(it.month.toString(), it.month.format(monthFormat), it.month.format(axisMonthFormat),
                it.amount, it.paymentCount, it.unknownAmountCount)
        }
    }
    val selectedKey = if (daily) selectedDay else month.month.toString()
    val selectedIndex = points.indexOfFirst { it.key == selectedKey }.takeIf { it >= 0 }
        ?: points.indexOfLast { it.count > 0 }.takeIf { it >= 0 } ?: points.lastIndex
    val selected = points[selectedIndex]
    fun select(index: Int) {
        if (daily) selectedDay = points[index].key else selectedMonth = points[index].key
    }
    val selectedValue = if (selected.count == 0 && selected.unknown > 0) {
        stringResource(R.string.summary_amount_unknown)
    } else TurkishMoney.formatCurrency(selected.amount.toPlainString(), summary.currency)
    val description = stringResource(R.string.summary_chart_description, selected.label, selectedValue)
    val previousLabel = stringResource(R.string.summary_previous_interval)
    val nextLabel = stringResource(R.string.summary_next_interval)

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(if (daily) R.string.summary_daily_payments else R.string.summary_monthly_payments),
                style = MaterialTheme.typography.titleMedium)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(true, false).forEachIndexed { index, option ->
                    SegmentedButton(
                        selected = daily == option, onClick = { daily = option },
                        shape = SegmentedButtonDefaults.itemShape(index, 2)
                    ) {
                        Text(stringResource(if (option) R.string.summary_daily else R.string.summary_monthly))
                    }
                }
            }
            if (daily) {
                Box {
                    TextButton(onClick = { monthMenu = true }) {
                        Text(month.month.format(monthFormat) + " ▾")
                    }
                    DropdownMenu(expanded = monthMenu, onDismissRequest = { monthMenu = false }) {
                        summary.months.asReversed().forEach {
                            DropdownMenuItem(
                                text = { Text(it.month.format(monthFormat)) },
                                onClick = { selectedMonth = it.month.toString(); monthMenu = false }
                            )
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = { select(selectedIndex - 1) }, enabled = selectedIndex > 0,
                    modifier = Modifier.semantics { contentDescription = previousLabel }
                ) { Text("‹") }
                Text(selected.label, style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
                TextButton(
                    onClick = { select(selectedIndex + 1) }, enabled = selectedIndex < points.lastIndex,
                    modifier = Modifier.semantics { contentDescription = nextLabel }
                ) { Text("›") }
            }
            Text(selectedValue, style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.summary_payment_count, selected.count),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (selected.unknown > 0) {
                Text(stringResource(R.string.summary_unknown_amounts, selected.unknown),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            PaymentBars(points, selectedIndex, description, onSelect = ::select)
            if (points.all { it.count == 0 }) {
                Text(stringResource(R.string.summary_chart_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun PaymentBars(
    points: List<SummaryChartPoint>, selectedIndex: Int, description: String, onSelect: (Int) -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.outlineVariant
    val maxAmount = points.maxOf { it.amount }.takeIf { it > BigDecimal.ZERO } ?: BigDecimal.ONE
    Canvas(
        Modifier.fillMaxWidth().height(150.dp)
            .semantics { contentDescription = description }
            .pointerInput(points) {
                detectTapGestures { position ->
                    onSelect((position.x / size.width * points.size).toInt().coerceIn(0, points.lastIndex))
                }
            }
    ) {
        val slot = size.width / points.size
        val barWidth = slot * 0.55f
        val baseline = size.height - 2.dp.toPx()
        drawLine(muted, Offset(0f, baseline), Offset(size.width, baseline), 1.dp.toPx())
        points.forEachIndexed { index, point ->
            val ratio = point.amount.divide(maxAmount, 8, RoundingMode.HALF_UP).toFloat()
            val barHeight = if (point.amount > BigDecimal.ZERO) {
                (ratio * (baseline - 8.dp.toPx())).coerceAtLeast(3.dp.toPx())
            } else 2.dp.toPx()
            drawRoundRect(
                color = when {
                    point.amount == BigDecimal.ZERO -> muted
                    index == selectedIndex -> primary
                    else -> primary.copy(alpha = 0.4f)
                },
                topLeft = Offset(slot * index + (slot - barWidth) / 2, baseline - barHeight),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(4.dp.toPx())
            )
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().heightIn(min = 36.dp)) {
        val labelCount = minOf(points.size, 4)
        val labelWidth = minOf(60.dp, maxWidth / labelCount)
        val indices = if (labelCount == 1) listOf(0) else List(labelCount) {
            it * points.lastIndex / (labelCount - 1)
        }
        indices.forEach { index ->
            val center = maxWidth * ((index + 0.5f) / points.size)
            Text(
                points[index].axisLabel,
                modifier = Modifier.width(labelWidth).offset(
                    x = (center - labelWidth / 2).coerceIn(0.dp, maxWidth - labelWidth)),
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.Center,
                color = if (index == selectedIndex) primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
