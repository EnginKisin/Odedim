package com.example.odedim

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReminderDeliveryTest {
    private lateinit var db: PaymentDatabase
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val payment = Payment(1, "Fatura", "450.50", LocalDate.of(2026, 12, 5),
        paymentTime = LocalTime.of(18, 30))

    @Before fun createDatabase() {
        db = Room.inMemoryDatabaseBuilder(context, PaymentDatabase::class.java).build()
    }

    @After fun closeDatabase() = db.close()

    private fun notification(
        due: Long = 1000L,
        kind: ReminderKind = ReminderKind.DUE,
        paymentId: Long = 1
    ) = NotificationRecord(paymentId = paymentId, kind = kind.name, dueAt = due,
        title = "Fatura", message = "Hatırlatma", sentAt = due)

    @Test fun clearingOrTrimmingTheInboxDoesNotForgetADeliveredReminder() = runBlocking {
        val dao = db.dao()
        dao.recordNotification(notification())
        repeat(14) { dao.recordNotification(notification(due = 2000L + it, paymentId = 2)) }
        assertFalse(dao.notificationExists(1, ReminderKind.DUE.name, 1000))
        assertTrue(dao.reminderDelivered(1, ReminderKind.DUE.name, 1000))
        dao.clearNotifications()
        assertTrue(dao.allNotifications().isEmpty())
        assertTrue(dao.reminderDelivered(1, ReminderKind.DUE.name, 1000))
    }

    @Test fun trackingStaysBoundedToFourKindsPerPaymentAcrossManyCycles() = runBlocking {
        val dao = db.dao()
        repeat(30) { cycle ->
            ReminderKind.entries.forEach { kind ->
                dao.recordNotification(notification(due = 1000L + cycle, kind = kind))
            }
        }
        assertEquals(4, dao.allReminderDeliveries().size)
        assertEquals(10, dao.allNotifications().size)
        ReminderKind.entries.forEach { kind ->
            assertTrue(dao.reminderDelivered(1, kind.name, 1029))
            assertFalse(dao.reminderDelivered(1, kind.name, 1000))
            assertFalse(dao.reminderDelivered(1, kind.name, 1030))
        }
    }

    @Test fun deletingPaymentRemovesItsDeliveryTrackingButPreservesSentInboxMessages() = runBlocking {
        val dao = db.dao()
        dao.savePayment(StoredPayment.from(payment))
        dao.recordNotification(notification())
        dao.recordNotification(notification(paymentId = 2))
        dao.deletePayment(payment.id)
        assertNull(dao.payment(payment.id))
        assertFalse(dao.reminderDelivered(1, ReminderKind.DUE.name, 1000))
        assertTrue(dao.reminderDelivered(2, ReminderKind.DUE.name, 1000))
        assertEquals(2, dao.allNotifications().size)
    }

    @Test fun deliveryTrackingSurvivesReopeningEvenAfterTheInboxWasCleared() = runBlocking {
        val name = "odedim-delivery-" + java.util.UUID.randomUUID() + ".db"
        var persistent = Room.databaseBuilder(context, PaymentDatabase::class.java, name).build()
        try {
            persistent.dao().recordNotification(notification())
            persistent.dao().clearNotifications()
            persistent.close()
            persistent = Room.databaseBuilder(context, PaymentDatabase::class.java, name).build()
            assertTrue(persistent.dao().allNotifications().isEmpty())
            assertTrue(persistent.dao().reminderDelivered(1, ReminderKind.DUE.name, 1000))
        } finally {
            persistent.close()
            context.deleteDatabase(name)
        }
    }

    @Test fun versionFourUpgradePreservesAllDataAndSeedsLatestKnownDeliveries() = runBlocking {
        val name = "odedim-delivery-migration-" + java.util.UUID.randomUUID() + ".db"
        val original = payment.copy(
            history = listOf(PaymentRecord(LocalDate.of(2026, 11, 5),
                LocalDate.of(2026, 11, 5), "450.50", PaymentCurrency.TRY)),
            periodPaid = true, undoAvailable = true
        )
        val stored = StoredPayment.from(original)
        val records = listOf(notification(due = 999), notification(),
            notification(kind = ReminderKind.TWO_HOURS), notification(paymentId = 99))
        context.openOrCreateDatabase(name, 0, null).use { old ->
            old.execSQL("CREATE TABLE payments (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, amount TEXT NOT NULL, dueEpochDay INTEGER NOT NULL, repeatType TEXT NOT NULL, monthlyDay INTEGER NOT NULL, minuteOfDay INTEGER, historyJson TEXT NOT NULL, periodPaid INTEGER NOT NULL DEFAULT 0, undoAvailable INTEGER NOT NULL DEFAULT 0, currencyCode TEXT NOT NULL DEFAULT 'TRY')")
            old.execSQL("CREATE TABLE settings (id INTEGER NOT NULL PRIMARY KEY, salaryDay INTEGER NOT NULL, notificationsEnabled INTEGER NOT NULL, legacyImported INTEGER NOT NULL)")
            old.execSQL("CREATE TABLE notification_history (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, paymentId INTEGER NOT NULL, kind TEXT NOT NULL, dueAt INTEGER NOT NULL, title TEXT NOT NULL, message TEXT NOT NULL, sentAt INTEGER NOT NULL, isRead INTEGER NOT NULL DEFAULT 0)")
            old.execSQL("CREATE UNIQUE INDEX index_notification_history_paymentId_kind_dueAt ON notification_history (paymentId, kind, dueAt)")
            old.execSQL("CREATE TABLE room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
            old.execSQL("INSERT INTO room_master_table VALUES (42, '83929e11a409b4537d7d33e5caf9ed66')")
            old.execSQL("INSERT INTO payments VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                arrayOf<Any?>(stored.id, stored.name, stored.amount, stored.dueEpochDay,
                    stored.repeatType, stored.monthlyDay, stored.minuteOfDay, stored.historyJson,
                    1, 1, stored.currencyCode))
            old.execSQL("INSERT INTO settings VALUES (1, 17, 1, 1)")
            records.forEachIndexed { index, record ->
                old.execSQL("INSERT INTO notification_history VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                    arrayOf<Any>(index + 1, record.paymentId, record.kind, record.dueAt,
                        record.title, record.message, record.sentAt, 1))
            }
            old.version = 4
        }
        val upgraded = Room.databaseBuilder(context, PaymentDatabase::class.java, name)
            .addMigrations(PaymentDatabase.MIGRATION_4_5, PaymentDatabase.MIGRATION_5_6).build()
        try {
            val dao = upgraded.dao()
            assertEquals(original, dao.payment(1)?.toPayment())
            assertEquals(StoredSettings(salaryDay = 17, legacyImported = true), dao.settings())
            assertEquals(4, dao.allNotifications().size)
            assertTrue(dao.allNotifications().all { it.isRead })
            assertEquals(2, dao.allReminderDeliveries().size)
            assertTrue(dao.reminderDelivered(1, ReminderKind.DUE.name, 1000))
            assertFalse(dao.reminderDelivered(1, ReminderKind.DUE.name, 999))
            assertTrue(dao.reminderDelivered(1, ReminderKind.TWO_HOURS.name, 1000))
            assertFalse(dao.reminderDelivered(99, ReminderKind.DUE.name, 1000))
        } finally {
            upgraded.close()
            context.deleteDatabase(name)
        }
    }
}
