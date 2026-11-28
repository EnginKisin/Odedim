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
class PaymentIntervalDatabaseTest {
    private lateinit var db: PaymentDatabase
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val payment = Payment(7, "Fatura", "450.50", LocalDate.of(2026, 12, 5),
        paymentTime = LocalTime.of(18, 30))

    @Before fun createDatabase() {
        db = Room.inMemoryDatabaseBuilder(context, PaymentDatabase::class.java).build()
    }
    @After fun closeDatabase() = db.close()

    @Test fun intervalValuesRoundTripForEverySupportedRepeatType() = runBlocking {
        listOf(1, 14, 30, 45, 365).forEach { days ->
            RepeatType.entries.forEach { type ->
                val value = payment.copy(repeatRule = RepeatRule(type, 15, days))
                db.dao().savePayment(StoredPayment.from(value))
                assertEquals(value, db.dao().payment(value.id)?.toPayment())
            }
        }
    }

    @Test fun editedIntervalIsStoredAndUsedAfterReloading() = runBlocking {
        val paid = payment.markPaid(payment.nextDueDate.atTime(payment.paymentTime), 5)
        val edited = paid.edited(paid.name, paid.amount, RepeatRule(intervalDays = 14),
            paid.nextDueDate, requireNotNull(paid.paymentTime))
        db.dao().savePayment(StoredPayment.from(edited))
        val restored = requireNotNull(db.dao().payment(edited.id)).toPayment()
        assertEquals(edited, restored)
        val next = restored.markPaid(restored.nextDueDate.atTime(restored.paymentTime), 5)
        assertEquals(LocalDate.of(2027, 1, 18), next.nextDueDate)
        assertEquals(edited.history, next.undoLastPayment(5).history)
    }

    @Test fun versionFiveUpgradeDefaultsToThirtyDaysAndPreservesAllExistingData() = runBlocking {
        val name = "odedim-interval-migration-" + java.util.UUID.randomUUID() + ".db"
        val legacy = payment.copy(
            history = listOf(PaymentRecord(LocalDate.of(2026, 11, 5),
                LocalDate.of(2026, 11, 5), "400.00", PaymentCurrency.USD)),
            periodPaid = true, undoAvailable = false, currency = PaymentCurrency.EUR
        )
        val stored = StoredPayment.from(legacy)
        context.openOrCreateDatabase(name, 0, null).use { old ->
            old.execSQL("""CREATE TABLE IF NOT EXISTS `payments` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `amount` TEXT NOT NULL, `dueEpochDay` INTEGER NOT NULL, `repeatType` TEXT NOT NULL, `monthlyDay` INTEGER NOT NULL, `minuteOfDay` INTEGER, `historyJson` TEXT NOT NULL, `periodPaid` INTEGER NOT NULL DEFAULT 0, `undoAvailable` INTEGER NOT NULL DEFAULT 0, `currencyCode` TEXT NOT NULL DEFAULT 'TRY')""")
            old.execSQL("""CREATE TABLE IF NOT EXISTS `settings` (`id` INTEGER NOT NULL, `salaryDay` INTEGER NOT NULL, `notificationsEnabled` INTEGER NOT NULL, `legacyImported` INTEGER NOT NULL, PRIMARY KEY(`id`))""")
            old.execSQL("""CREATE TABLE IF NOT EXISTS `notification_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `paymentId` INTEGER NOT NULL, `kind` TEXT NOT NULL, `dueAt` INTEGER NOT NULL, `title` TEXT NOT NULL, `message` TEXT NOT NULL, `sentAt` INTEGER NOT NULL, `isRead` INTEGER NOT NULL DEFAULT 0)""")
            old.execSQL("""CREATE UNIQUE INDEX IF NOT EXISTS `index_notification_history_paymentId_kind_dueAt` ON `notification_history` (`paymentId`, `kind`, `dueAt`)""")
            old.execSQL("""CREATE TABLE IF NOT EXISTS `reminder_deliveries` (`paymentId` INTEGER NOT NULL, `kind` TEXT NOT NULL, `dueAt` INTEGER NOT NULL, PRIMARY KEY(`paymentId`, `kind`))""")
            old.execSQL("""CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)""")
            old.execSQL("""INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '70627718d7a19dc819160fd5d278e5fd')""")
            old.execSQL("INSERT INTO payments VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                arrayOf<Any?>(stored.id, stored.name, stored.amount, stored.dueEpochDay,
                    stored.repeatType, stored.monthlyDay, stored.minuteOfDay, stored.historyJson,
                    1, 0, stored.currencyCode))
            old.execSQL("INSERT INTO settings VALUES (1, 17, 0, 1)")
            old.execSQL("INSERT INTO notification_history VALUES (1, 7, 'DUE', 1234, 'Fatura', 'Eski bildirim', 1200, 1)")
            old.execSQL("INSERT INTO reminder_deliveries VALUES (7, 'DUE', 1234)")
            old.version = 5
        }
        val upgraded = Room.databaseBuilder(context, PaymentDatabase::class.java, name)
            .addMigrations(PaymentDatabase.MIGRATION_5_6).build()
        try {
            val dao = upgraded.dao()
            val restored = requireNotNull(dao.payment(7))
            assertEquals(30, restored.intervalDays)
            assertEquals(legacy, restored.toPayment())
            assertEquals(StoredSettings(salaryDay = 17, notificationsEnabled = false, legacyImported = true),
                dao.settings())
            assertEquals("Eski bildirim", dao.allNotifications().single().message)
            assertTrue(dao.allNotifications().single().isRead)
            assertTrue(dao.reminderDelivered(7, "DUE", 1234))
        } finally {
            upgraded.close()
            context.deleteDatabase(name)
        }
    }
}
