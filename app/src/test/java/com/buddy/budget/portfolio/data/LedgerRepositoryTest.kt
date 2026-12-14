package com.buddy.budget.portfolio.data

import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import com.buddy.budget.portfolio.model.MovementType
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class LedgerRepositoryTest {

    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var original: File
    private lateinit var copy: File
    private lateinit var repository: LedgerRepository

    @Before
    fun setUp() {
        original = LedgerFixture.create(File(folder.root, "original.db"))
        copy = File(folder.root, "carteira.db")
        repository = LedgerRepository(copy)
    }

    @Test
    fun nothingImportedYet() = assertNull(repository.load())

    @Test
    fun positionsMatchTheDatabasesOwnView() {
        val held = repository.import(original.inputStream()).positions.filter { it.sharesAfter > 0 }
        LedgerRepository.open(original).use { database ->
            database.rawQuery("SELECT ticker, quantidade, custo_total, preco_medio FROM v_preco_medio_atual", null).use { cursor ->
                assertEquals(cursor.count, held.size)
                held.forEach { position ->
                    cursor.moveToNext()
                    assertEquals(cursor.getString(0), position.ticker)
                    assertEquals(cursor.getDouble(1), position.sharesAfter, 1e-6)
                    assertEquals(cursor.getDouble(2), position.costAfter, 0.005)
                    assertEquals(cursor.getDouble(3), position.averageAfter!!, 0.00005)
                }
            }
        }
    }

    @Test
    fun readsTheWorkedExample() {
        val ledger = repository.import(original.inputStream())
        val movements = ledger.movements.filter { it.ticker == "ABCD3" }
        assertEquals(
            listOf(MovementType.BUY, MovementType.BUY, MovementType.BONUS, MovementType.SPLIT, MovementType.FRACTION_OUT, MovementType.SELL),
            movements.map { it.type },
        )
        assertEquals(listOf("20.0000", "25.0000", "23.6364", "4.7273", "4.7273", "4.7273"), movements.map { "%.4f".format(java.util.Locale.US, it.averageAfter) })
        assertEquals(LocalDate.of(2025, 2, 3), movements[0].date) // Traded on the 3rd, settled on the 5th.
        assertEquals(20.0, movements[0].price!!, 0.0)
        assertEquals(listOf(true, false, null, null, null, false), movements.map { it.proven })
        assertEquals("1:5", movements[3].factor)
        assertEquals(10.0, movements[2].bonusCost!!, 0.0)
        assertEquals(63.64, movements[5].result!!, 0.005)
        assertEquals(LocalDate.of(2026, 12, 12), ledger.updatedOn) // The last update, not when the movements were calculated.
        assertEquals(LocalDate.of(2026, 12, 5), ledger.lastOrderOn)
    }

    @Test
    fun soldStocksComeLastAndMissingNamesAreNull() {
        val positions = repository.import(original.inputStream()).positions
        assertEquals(listOf("ABCD3", "EFGH4", "IJKL3"), positions.map { it.ticker })
        assertNull(positions[1].company)
        assertNull(positions[2].averageAfter)
    }

    @Test
    fun readsVersion2AndLaterOnes() {
        val second = repository.import(LedgerFixture.create(File(folder.root, "v2.db"), version = 2).inputStream())
        assertEquals(LocalDate.of(2026, 12, 10), second.updatedOn)
        assertEquals(3, repository.import(LedgerFixture.create(File(folder.root, "v4.db"), version = 4).inputStream()).positions.size)
    }

    @Test
    fun emptyDatabaseHasNoMovements() {
        val ledger = repository.import(LedgerFixture.create(File(folder.root, "empty.db"), fill = false).inputStream())
        assertTrue(ledger.movements.isEmpty())
        assertNull(ledger.updatedOn)
    }

    @Test
    fun rejectedFilesKeepTheEarlierCopy() {
        repository.import(original.inputStream())
        val older = LedgerFixture.create(File(folder.root, "v1.db"), version = 1)
        val versionError = assertThrows(IllegalStateException::class.java) { repository.import(older.inputStream()) }
        assertTrue(versionError.message!!, "version 1" in versionError.message!!)

        assertThrows(IllegalStateException::class.java) { repository.import("not a database, just some text".repeat(50).byteInputStream()) }

        val incomplete = LedgerFixture.create(File(folder.root, "incomplete.db"), fill = false)
        SQLiteDatabase.openOrCreateDatabase(incomplete, null).use { it.execSQL("DROP TABLE ordens") }
        assertThrows(IllegalStateException::class.java) { repository.import(incomplete.inputStream()) }

        assertEquals(3, repository.load()!!.positions.size)
        assertFalse(File(copy.path + ".new").exists())
    }

    private fun driveFileOf(file: File) = DriveFile(
        "id", file.length(), MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) },
    )

    @Test
    fun keepsTheEarlierCopyUnlessTheDownloadIsExact() {
        val latest = driveFileOf(original)
        assertFalse(repository.has(latest))
        repository.import(original.inputStream(), latest)
        assertTrue(repository.has(latest))

        val newer = LedgerFixture.create(File(folder.root, "newer.db"), fill = false)
        val expected = driveFileOf(newer)
        assertFalse(repository.has(expected))
        val truncated = newer.readBytes().copyOf(newer.length().toInt() - 1)
        val altered = newer.readBytes().also { it[it.size - 1] = 1 }
        listOf(truncated, altered).forEach { bytes ->
            assertThrows(IllegalStateException::class.java) { repository.import(bytes.inputStream(), expected) }
        }
        assertTrue(repository.has(latest))
    }

    @Test
    fun rejectsADamagedDatabase() {
        // The right file as far as its checksum goes, but with pages overwritten before it was uploaded.
        val damaged = File(folder.root, "damaged.db").apply { writeBytes(original.readBytes().also { it.fill(0x5A, 8192, it.size) }) }
        assertThrows(IllegalStateException::class.java) { repository.import(damaged.inputStream(), driveFileOf(damaged)) }
        assertNull(repository.load())
    }

    @Test
    fun neverWrites() {
        val before = original.readBytes()
        repository.import(original.inputStream())
        repository.load()
        assertArrayEquals(before, original.readBytes())
        assertArrayEquals(before, copy.readBytes())
        LedgerRepository.open(copy).use { database ->
            assertThrows(SQLiteException::class.java) { database.execSQL("INSERT INTO empresas(ticker, fonte) VALUES ('ZZZZ3', 'x')") }
        }
    }
}
