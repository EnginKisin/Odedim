package com.example.odedim

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.odedim.ui.theme.OdedimTheme
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PaymentIntervalScreenTest {
    @get:Rule val compose = createComposeRule()
    private val payment = Payment(1, "Fatura", "100.00", LocalDate.of(2027, 1, 20),
        repeatRule = RepeatRule(intervalDays = 45), paymentTime = LocalTime.of(18, 30))

    private fun enterInterval(value: String) {
        compose.onNodeWithTag("repeat_interval_days").performTextReplacement(value)
        compose.onNodeWithTag("repeat_interval_days").performImeAction()
    }

    @Test fun addingAPaymentStartsWithThirtyDays() {
        compose.setContent {
            OdedimTheme {
                AddPaymentDialog(5, false, {}, {}, onSave = { _, _, _, _, _, _, _ -> })
            }
        }
        compose.onNodeWithTag("repeat_interval_days").assertTextContains("30")
    }

    @Test fun editingLoadsAndSavesTheSelectedIntervalAndRetainsTheDueDate() {
        var savedRule: RepeatRule? = null
        var savedDate: LocalDate? = null
        compose.setContent {
            OdedimTheme {
                AddPaymentDialog(5, false, {}, {}, payment = payment,
                    onSave = { _, _, rule, date, _, _, _ -> savedRule = rule; savedDate = date })
            }
        }
        compose.onNodeWithTag("repeat_interval_days").assertTextContains("45")
        enterInterval("14")
        compose.onNodeWithText("Ödemeyi kaydet").performClick()
        compose.runOnIdle {
            assertEquals(14, savedRule?.intervalDays)
            assertEquals(payment.nextDueDate, savedDate)
        }
    }

    @Test fun invalidIntervalsPreventSavingButOtherRepeatTypesRemainUsable() {
        compose.setContent {
            OdedimTheme {
                AddPaymentDialog(5, false, {}, {}, payment = payment,
                    onSave = { _, _, _, _, _, _, _ -> })
            }
        }
        listOf("", "0", "366").forEach { input ->
            enterInterval(input)
            compose.onNodeWithText("Ödemeyi kaydet").assertIsNotEnabled()
        }
        compose.onNodeWithText("Sabit ödeme").performClick()
        compose.onNodeWithText("Ödemeyi kaydet").assertIsEnabled()
        compose.onNodeWithText("Gün aralığı").performClick()
        enterInterval("7")
        compose.onNodeWithText("Ödemeyi kaydet").assertIsEnabled()
    }
}
