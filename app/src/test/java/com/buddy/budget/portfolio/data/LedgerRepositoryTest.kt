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
import java.util.Locale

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
    fun readsEachStepOfTheWorkedExample() {
        val ledger = repository.import(original.inputStream())
        val movements = ledger.movements.filter { it.ticker == "ABCD3" }
        assertEquals(
            listOf(MovementType.BUY, MovementType.BUY, MovementType.BONUS, MovementType.SPLIT, MovementType.FRACTION_OUT, MovementType.SELL),
            movements.map { it.type },
        )
        assertEquals(listOf(10.0, 20.0, 22.0, 110.0, 109.6, 59.6), movements.map { it.sharesAfter })
        assertEquals(listOf("200.00", "500.00", "520.00", "520.00", "518.11", "281.75"), movements.map { "%.2f".format(Locale.US, it.costAfter) })
        assertEquals(listOf("20.0000", "25.0000", "23.6364", "4.7273", "4.7273", "4.7273"), movements.map { "%.4f".format(Locale.US, it.averageAfter) })
        assertEquals(1.89, movements[4].costRemoved!!, 0.005)
        assertEquals(236.36, movements[5].costRemoved!!, 0.005)
        assertEquals(63.64, movements[5].result!!, 0.005)
        assertEquals(LocalDate.of(2025, 2, 3), movements[0].date)
        assertEquals(20.0, movements[0].price!!, 0.0)
        assertEquals(listOf(false, false, null, null, null, false), movements.map { it.proven })
        assertEquals("1:5", movements[3].factor)
        assertEquals(10.0, movements[2].bonusCost!!, 0.0)
        assertEquals("Aviso aos acionistas 1", movements[2].document)
        assertEquals(LocalDate.of(2026, 12, 12), ledger.updatedOn) // The last update.
        assertEquals(LocalDate.of(2026, 12, 5), ledger.lastOrderOn)
        assertEquals(6, ledger.version)
    }

    @Test
    fun movementsComeInTheOrderTheyHappened() {
        val movements = repository.import(original.inputStream()).movements
        assertEquals(movements.map { it.date }.sorted(), movements.map { it.date })
        // On the same day the order comes before the bonus shares.
        val efgh = movements.filter { it.ticker == "EFGH3" }
        assertEquals(listOf(100.0, 60.0, 100.0, 110.0, 0.0, 10.0), efgh.map { it.sharesAfter })
        assertNull(efgh[4].averageAfter)
    }

    @Test
    fun readsTheFeesCostAndNoteOfEachOrder() {
        val movements = repository.import(original.inputStream()).movements.filter { it.ticker == "MNOP3" }
        assertEquals(listOf(0.84, 0.56, 0.0), movements.map { it.fees })
        assertEquals(listOf(600.84, 399.44, 100.0), movements.map { it.cost })
        assertEquals(listOf(true, true, false), movements.map { it.proven })
        assertEquals("https://example.com/note-1", movements[0].noteLink)
        assertNull(movements[2].noteLink)
    }

    @Test
    fun readsPositionsFromTheViewAndSoldStocksLast() {
        val positions = repository.import(original.inputStream()).positions
        assertEquals(listOf("ABCD3", "EFGH3", "MNOP3", "IJKL3"), positions.map { it.ticker })
        assertEquals(59.6, positions[0].shares, 1e-6)
        assertEquals(4.7273, positions[0].average!!, 0.00005)
        assertEquals(listOf(3 to 0, 5 to 0, 3 to 2, 2 to 0), positions.map { it.orders to it.proven })
        assertNull(positions[2].company)
        assertEquals(0.0, positions[3].shares, 0.0)
        assertNull(positions[3].average)
    }

    @Test
    fun readsTheTaxFigures() {
        val ledger = repository.import(original.inputStream())
        val auction = ledger.auctions.single()
        assertEquals(LocalDate.of(2026, 2, 20), auction.date)
        assertEquals(0.61, auction.result!!, 0.005)

        assertEquals(listOf(2025, 2026, 2026, 2026), ledger.yearPositions.map { it.year })
        assertFalse(ledger.yearPositions[0].partial)
        assertTrue(ledger.yearPositions.drop(1).all { it.partial && it.until == LocalDate.of(2026, 12, 5) })

        val year = ledger.dividendYears.single { it.year == 2026 }
        assertEquals(3.25, year.dividends!!, 0.0)
        assertEquals(8.5, year.jcpNet!!, 0.0)
        assertNull(year.jcpGross)
        assertNull(year.jcpWithheld)
        assertNull(year.income)
        assertEquals(11.75, year.total!!, 0.0)
        assertEquals(2, year.count)

        assertEquals(listOf("2026-12", "2026-06", "2026-04", "2026-02", "2024-06"), ledger.months.map { it.month })
        val above = ledger.months.last()
        assertFalse(above.exempt)
        assertTrue(above.darfDue)
        assertEquals("6015", above.darfCode)
        assertEquals(LocalDate.of(2024, 7, 31), above.darfDueOn)
        assertTrue(ledger.months[2].dayTrade)
        assertTrue(ledger.months[0].exempt)

        // Only the position that differs from B3.
        assertEquals(listOf(0.01), ledger.positionChecks.map { it.difference })
        val withoutReport = ledger.dividendChecks.single { it.month == "2026-03" }
        assertNull(withoutReport.reported)
        assertNull(withoutReport.difference)
    }

    @Test
    fun refusesVersionsBefore6WithoutReadingThem() {
        listOf(5, 4, 3).forEach { version ->
            val older = LedgerFixture.create(File(folder.root, "v$version.db"), version = version)
            // Without its tables, any query past the version would fail with another message.
            SQLiteDatabase.openOrCreateDatabase(older, null).use { database ->
                listOf("v_calc_posicao_atual", "v_calc_ordens", "v_calc_proventos_por_ticker_ano", "v_ultima_atualizacao").forEach { database.execSQL("DROP VIEW $it") }
            }
            val error = assertThrows(IllegalStateException::class.java) { repository.import(older.inputStream()) }
            assertTrue(error.message!!, "version $version" in error.message!!)
        }
        // PRAGMA user_version has to be recent too.
        val stale = LedgerFixture.create(File(folder.root, "stale.db"))
        SQLiteDatabase.openOrCreateDatabase(stale, null).use { it.execSQL("PRAGMA user_version = 5") }
        assertThrows(IllegalStateException::class.java) { repository.import(stale.inputStream()) }
        assertEquals(4, repository.import(LedgerFixture.create(File(folder.root, "v7.db"), version = 7).inputStream()).positions.size)
    }

    @Test
    fun emptyDatabaseHasNoMovements() {
        val ledger = repository.import(LedgerFixture.create(File(folder.root, "empty.db"), fill = false).inputStream())
        assertTrue(ledger.movements.isEmpty())
        assertTrue(ledger.positions.isEmpty())
        assertTrue(ledger.months.isEmpty())
        assertNull(ledger.updatedOn)
    }

    @Test
    fun rejectedFilesKeepTheEarlierCopy() {
        repository.import(original.inputStream())
        assertThrows(IllegalStateException::class.java) { repository.import(LedgerFixture.create(File(folder.root, "v5.db"), version = 5).inputStream()) }

        assertThrows(IllegalStateException::class.java) { repository.import("not a database, just some text".repeat(50).byteInputStream()) }

        val incomplete = LedgerFixture.create(File(folder.root, "incomplete.db"), fill = false)
        SQLiteDatabase.openOrCreateDatabase(incomplete, null).use { it.execSQL("DROP TABLE ordens") }
        assertThrows(IllegalStateException::class.java) { repository.import(incomplete.inputStream()) }

        assertEquals(4, repository.load()!!.positions.size)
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
