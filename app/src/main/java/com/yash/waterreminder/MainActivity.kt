package com.yash.waterreminder

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.yash.waterreminder.ui.MainAppNavigation
import com.yash.waterreminder.ui.MainViewModel
import com.yash.waterreminder.ui.MainViewModelFactory
import com.yash.waterreminder.ui.theme.WaterReminderTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels {
        val app = application as WaterReminderApplication
        MainViewModelFactory(app, app.repository)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val uiState by viewModel.uiState.collectAsState()
            WaterReminderTheme(darkTheme = when (uiState.settings.themeMode) {
                "LIGHT" -> false
                "DARK" -> true
                else -> androidx.compose.foundation.isSystemInDarkTheme()
            }) {
                MainAppNavigation(viewModel = viewModel)
            }
        }
    }
}
