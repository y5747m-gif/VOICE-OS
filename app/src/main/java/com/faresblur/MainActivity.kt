package com.faresblur

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import com.faresblur.features.AppViewModel
import com.faresblur.features.FaresApp
import com.faresblur.features.theme.FaresBlurTheme

/**
 * Single-activity Compose host.
 *
 * AppCompatActivity is used deliberately: the app ships an in-app language switcher
 * (English / Arabic / system) and AppCompat is what applies stored per-app locales on
 * API levels below 33.
 */
class MainActivity : AppCompatActivity() {

    private val viewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            FaresBlurTheme {
                FaresApp(viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Permissions can change while the app is backgrounded; refresh from the real state.
        viewModel.refreshSnapshot()
    }
}
