package com.buddy.budget.portfolio.ui

import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.buddy.budget.i18n.AppLanguage
import com.buddy.budget.i18n.Language
import com.buddy.budget.portfolio.data.DriveLink
import com.buddy.budget.portfolio.data.LedgerFixture
import com.buddy.budget.portfolio.data.LedgerRepository
import com.buddy.budget.portfolio.model.Ledger
import com.buddy.budget.portfolio.model.Movement
import com.buddy.budget.portfolio.model.MovementType
import com.buddy.budget.ui.theme.BuddyTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w393dp-h1500dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AveragePriceContentTest {

    @get:Rule
    val folder = TemporaryFolder()

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val systemLocale = Locale.getDefault()

    @Before
    fun inPortuguese() {
        Locale.setDefault(Locale("pt", "BR"))
        AppLanguage.current = Language.PT
    }

    @After
    fun restoreLanguage() {
        Locale.setDefault(systemLocale)
        AppLanguage.current = Language.EN
    }

    private fun show(ledger: Ledger?, link: DriveLink = DriveLink(), error: String? = null) = compose.setContent {
        BuddyTheme { Surface { AveragePriceList(ledger, today = LocalDate.of(2026, 12, 14)) { DriveSync(link, syncing = false, error, {}, { true }) } } }
    }

    private fun shoot(name: String) = System.getenv("SHOTS")?.let { directory ->
        compose.waitForIdle()
        compose.runOnUiThread {
            val view = compose.activity.window.decorView
            val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(bitmap))
            File(directory, "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun fixture() = LedgerRepository(File(folder.root, "carteira.db")).import(LedgerFixture.create(File(folder.root, "original.db")).inputStream())

    @Test
    fun showsAveragesAndOneStocksHistory() {
        show(fixture())
        compose.onNodeWithText("Dados atualizados em 12/12/2026 · última ordem em 05/12/2026").assertIsDisplayed()
        compose.onNodeWithText("R$ 40,0000").assertIsDisplayed()
        compose.onNodeWithText("59,60 ações · custo R$ 281,75").assertIsDisplayed()
        compose.onNodeWithText("—").assertIsDisplayed() // EFGH4 has no company name.
        compose.onNodeWithText("Sem posição hoje").assertIsDisplayed()
        shoot("list")

        compose.onNodeWithText("ABCD3").performClick()
        compose.onNodeWithText("R$ 4,7273").assertIsDisplayed()
        // The price paid is shown as it was, not divided by the split.
        compose.onNodeWithText("R$ 20,00").assertIsDisplayed()
        compose.onNode(hasText("1:5", substring = true)).assertIsDisplayed()
        assertEquals(1, compose.onAllNodesWithText("comprovada por nota").fetchSemanticsNodes().size)
        assertEquals(2, compose.onAllNodesWithText("não comprovada").fetchSemanticsNodes().size)
        shoot("detail")

        compose.onNodeWithContentDescription("Voltar").performClick()
        compose.onNodeWithText("EFGH4").assertIsDisplayed()
    }

    @Test
    fun pressingADotShowsItsPurchase() {
        show(fixture())
        compose.onNodeWithText("ABCD3").performClick()
        val hint = "Toque em um ponto, ou deslize o dedo pelo gráfico, para ver o preço e a quantidade de uma compra."
        val first = "03/02/2025\nR$ 20,00 por ação · quantidade 10"
        val second = "12/08/2025\nR$ 30,00 por ação · quantidade 10"
        compose.onNodeWithText(hint).assertIsDisplayed()
        val chart = compose.onNodeWithTag("averagePriceChart")
        // The first purchase is at the left edge of the plot, at 20 of a scale that goes up to 33.
        fun firstDot(height: Int, density: Float) = Offset(48 * density, height - 24 * density - 20f / 33f * (height - 42 * density))

        chart.performTouchInput { down(firstDot(height, density) + Offset(5f, 5f)); up() }
        compose.onNodeWithText(first).assertIsDisplayed()
        shoot("purchase")

        // Far from every dot.
        chart.performTouchInput { down(Offset(width * 0.9f, height * 0.5f)); up() }
        compose.onNodeWithText(hint).assertIsDisplayed()

        // Holding shows it before the finger is lifted.
        chart.performTouchInput { down(firstDot(height, density)); advanceEventTime(1000); move() }
        compose.onNodeWithText(first).assertIsDisplayed()
        chart.performTouchInput { up() }
        compose.onNodeWithText(first).assertIsDisplayed()

        chart.performTouchInput { down(Offset(width * 0.2f, height * 0.5f)); moveTo(Offset(width * 0.6f, height * 0.5f)); moveTo(Offset(width * 0.7f, height * 0.5f)); up() }
        compose.onNodeWithText(second).assertIsDisplayed()
    }

    @Test
    fun purchasesOfTheSameDayAreShownTogether() {
        val day = LocalDate.of(2026, 1, 5)
        fun purchase(quantity: Double, price: Double) =
            Movement("ABCD3", null, day, MovementType.BUY, quantity, price, quantity * price, quantity * price, quantity, quantity * price, price, null, false, null, null)
        show(Ledger(listOf(purchase(100.0, 20.0), purchase(7.0, 20.1)), day, day))
        compose.onNodeWithText("ABCD3").performClick()
        compose.onNodeWithTag("averagePriceChart").performTouchInput { down(Offset(width * 0.3f, height * 0.5f)); moveTo(Offset(width * 0.5f, height * 0.5f)); moveTo(Offset(width * 0.6f, height * 0.5f)); up() }
        compose.onNodeWithText("05/01/2026\nR$ 20,00 por ação · quantidade 100\nR$ 20,10 por ação · quantidade 7").assertIsDisplayed()
    }

    @Test
    fun aFailedSyncKeepsTheDataAndTheLastSyncsDate() {
        show(fixture(), DriveLink("folder-123", "2026-12-14T20:31:05"), error = "Sem conexão com o Google Drive.")
        compose.onNodeWithText("Última sincronização com o Google Drive em 14/12/2026 20:31").assertIsDisplayed()
        compose.onNodeWithText("A última sincronização falhou: Sem conexão com o Google Drive.").assertIsDisplayed()
        compose.onNodeWithText("ABCD3").assertIsDisplayed()
        shoot("sync")
    }

    @Test
    fun asksForTheFileWhenThereIsNone() {
        show(null)
        compose.onNodeWithText("Sincronize ou importe o carteira.db para ver seus preços médios e quanto você pagou ao longo do tempo.").assertIsDisplayed()
    }
}
