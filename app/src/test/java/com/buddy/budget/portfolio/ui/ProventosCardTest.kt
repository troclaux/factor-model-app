package com.buddy.budget.portfolio.ui

import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.buddy.budget.i18n.AppLanguage
import com.buddy.budget.i18n.Language
import com.buddy.budget.portfolio.model.Provento
import com.buddy.budget.portfolio.model.ProventoLog
import com.buddy.budget.portfolio.model.ProventoWarning
import com.buddy.budget.ui.theme.BuddyTheme
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w393dp-h873dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProventosCardTest {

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

    @Test
    fun showsNewAndChangedProventosUntilSeen() {
        val new = Provento("BRPETRACNPR6", "JRS CAP PROPRIO", BigDecimal("0.59366387"), LocalDate.of(2026, 12, 2), LocalDate.of(2026, 12, 21), null)
        val changed = Provento("BRTAEECDAM10", "DIVIDENDO", BigDecimal("1.5"), LocalDate.of(2026, 11, 11), LocalDate.of(2026, 11, 16), LocalDate.of(2027, 1, 27))
        val log = ProventoLog(
            LocalDateTime.of(2026, 12, 29, 9, 30),
            warnings = listOf(ProventoWarning("PETR4", new), ProventoWarning("TAEE11", changed, changed.copy(paidOn = null))),
            errors = mapOf("VALE" to "B3: HTTP 500"),
        )
        var seen = false
        compose.setContent { BuddyTheme { Surface { ProventosCard(log, listOf("PETR4.SA", "AAPL"), checking = false, {}, { seen = true }) } } }

        compose.onNodeWithText("Proventos: 1 novos, 1 alterados").assertIsDisplayed()
        compose.onNodeWithText("PETR4 · JCP · R$ 0,59366387").assertIsDisplayed()
        compose.onNodeWithText("Data com 21/12/2026 · data ex 22/12/2026\nAprovado em 02/12/2026 · pagamento sem data ainda").assertIsDisplayed()
        compose.onNodeWithText("TAEE11 · Dividendo · R$ 1,50").assertIsDisplayed()
        compose.onNodeWithText("Antes: pagamento sem data ainda").assertIsDisplayed()
        compose.onNodeWithText("Não foi possível verificar VALE: B3: HTTP 500").assertIsDisplayed()
        compose.onNode(hasText("BDRs da B3: AAPL", substring = true)).assertIsDisplayed()
        compose.onNodeWithText("Verificado em 29/12/2026 às 09:30").assertIsDisplayed()
        System.getenv("SHOTS")?.let { directory ->
            compose.runOnUiThread {
                val view = compose.activity.window.decorView
                val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
                view.draw(android.graphics.Canvas(bitmap))
                File(directory, "proventos.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
        compose.onNodeWithText("Marcar como visto").performClick()
        assertTrue(seen)
    }
}
