package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.model.ThemeMode
import com.example.ui.navigation.BodyOsRoot
import com.example.ui.theme.BodyOsTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as BodyOsApplication).container

        setContent {
            val settings by container.metricsRepository.settings.collectAsStateWithLifecycle(initialValue = null)
            val themeMode = settings?.themeMode?.let {
                runCatching { ThemeMode.valueOf(it) }.getOrDefault(ThemeMode.DARK)
            } ?: ThemeMode.DARK

            BodyOsTheme(themeMode = themeMode) {
                BodyOsRoot(container = container)
            }
        }
    }
}
