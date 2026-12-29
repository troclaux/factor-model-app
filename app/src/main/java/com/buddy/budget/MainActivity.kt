package com.buddy.budget

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.buddy.budget.i18n.AppLanguage
import com.buddy.budget.portfolio.PortfolioViewModel
import com.buddy.budget.portfolio.ui.PortfolioScreen
import com.buddy.budget.portfolio.ui.PortfolioSection
import com.buddy.budget.ui.BudgetScreen
import com.buddy.budget.ui.theme.BuddyTheme
import com.buddy.budget.viewmodel.BudgetViewModel
import com.buddy.budget.i18n.tr

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppLanguage.load(this)
        enableEdgeToEdge()
        setContent {
            BuddyTheme {
                // Every time the app is opened or comes back, so the orders and proventos are the newest.
                val portfolioViewModel: PortfolioViewModel = viewModel()
                LifecycleStartEffect(portfolioViewModel) {
                    portfolioViewModel.syncLedger()
                    portfolioViewModel.checkProventosIfDue()
                    onStopOrDispose { }
                }
                var selectedScreen by rememberSaveable { mutableIntStateOf(0) }
                Scaffold(
                    bottomBar = {
                        NavigationBar {
                            NavigationBarItem(
                                selected = selectedScreen == 0,
                                onClick = { selectedScreen = 0 },
                                icon = { Icon(Icons.Default.AccountBalanceWallet, contentDescription = null) },
                                label = { Text(tr("Budget")) }
                            )
                            PortfolioSection.entries.forEachIndexed { index, section ->
                                NavigationBarItem(
                                    selected = selectedScreen == index + 1,
                                    onClick = { selectedScreen = index + 1 },
                                    icon = {
                                        val warnings = if (section == PortfolioSection.PORTFOLIO) portfolioViewModel.proventoLog.warnings.size else 0
                                        BadgedBox(badge = { if (warnings > 0) Badge { Text("$warnings") } }) { Icon(section.icon, contentDescription = null) }
                                    },
                                    label = { Text(section.title) }
                                )
                            }
                        }
                    }
                ) { padding ->
                    Box(Modifier.padding(padding).consumeWindowInsets(padding)) {
                        if (selectedScreen == 0) {
                            val viewModel: BudgetViewModel = viewModel()
                            BudgetScreen(viewModel = viewModel)
                        } else {
                            PortfolioScreen(viewModel = portfolioViewModel, section = PortfolioSection.entries[selectedScreen - 1])
                        }
                    }
                }
            }
        }
    }
}
