package com.example.odedim

import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.odedim.ui.theme.OdedimTheme
import java.time.LocalDate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SummaryScreenTest {
    @get:Rule val compose = createComposeRule()
    private val today = LocalDate.of(2026, 11, 14)
    private val payments = listOf(
        Payment(1, "Kredi", "999", today.plusDays(1), history = listOf(
            PaymentRecord(today, today, "300.00", PaymentCurrency.TRY),
            PaymentRecord(today.minusMonths(1), today.minusMonths(1).minusDays(1),
                "900.00", PaymentCurrency.TRY)
        )),
        Payment(2, "Abonelik", "999", today.plusDays(1), history = listOf(
            PaymentRecord(today, today, "90.00", PaymentCurrency.USD),
            PaymentRecord(today.minusMonths(2), today.minusMonths(2),
                "510.00", PaymentCurrency.USD)
        ))
    )

    private fun show(data: List<Payment> = payments) {
        compose.setContent { OdedimTheme { Surface { SummaryContent(data, today) } } }
    }

    private fun chooseThreeMonths() {
        compose.onNodeWithText("Son 1 ay ▾").performClick()
        compose.onNodeWithText("Son 3 ay").performClick()
    }

    @Test fun periodSelectionUpdatesAllThreeCards() {
        show()
        compose.onNodeWithTag("summary_total_amount").assertTextEquals("300,00 TL")
        compose.onNodeWithTag("summary_monthly_average").assertTextEquals("300,00 TL")
        compose.onNodeWithTag("summary_on_time").assertTextEquals("%100")
        chooseThreeMonths()
        compose.onNodeWithTag("summary_total_amount").assertTextEquals("1.200,00 TL")
        compose.onNodeWithTag("summary_monthly_average").assertTextEquals("400,00 TL")
        compose.onNodeWithTag("summary_on_time").assertTextEquals("%50")
    }

    @Test fun currencySelectionAppliesToTotalsAverageAndTimelinessTogether() {
        show()
        chooseThreeMonths()
        compose.onNodeWithText("USD").performClick()
        compose.onNodeWithTag("summary_total_amount").assertTextEquals("600,00 USD")
        compose.onNodeWithTag("summary_monthly_average").assertTextEquals("200,00 USD")
        compose.onNodeWithTag("summary_on_time").assertTextEquals("%100")
    }

    @Test fun dailyViewCanBeSwitchedToMonthlyAndNavigatedWithoutChangingPeriodCards() {
        show()
        compose.onNodeWithTag("summary_list").performScrollToNode(hasText("Günlük"))
        compose.onNodeWithText("Günlük ödemeler").assertExists()
        compose.onNodeWithText("Aylık").performClick()
        compose.onNodeWithText("Aylık ödemeler").assertExists()
        compose.onNodeWithText("Günlük").performClick()
        compose.onNodeWithText("Günlük ödemeler").assertExists()
        compose.onNodeWithTag("summary_list").performScrollToNode(hasText("Toplam ödenen"))
        compose.onNodeWithTag("summary_total_amount").assertTextEquals("300,00 TL")
    }

    @Test fun emptySelectedCurrencyShowsZeroAndNoInventedRate() {
        show()
        compose.onNodeWithText("EUR").performClick()
        compose.onNodeWithTag("summary_total_amount").assertTextEquals("0,00 EUR")
        compose.onNodeWithTag("summary_monthly_average").assertTextEquals("0,00 EUR")
        compose.onNodeWithTag("summary_on_time").assertTextEquals("—")
    }
}
