package com.tony.coreui.sample.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.tony.coreui.sample.BuildConfig
import com.tony.coreui.sample.presentation.theme.CoreUiSampleTheme

/** Single-activity host for the runnable CoreUI sample app. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val benchmarkRows = if (BuildConfig.BUILD_TYPE == "benchmark") {
            intent.getIntExtra("benchmarkRows", 0).takeIf { it == 1_000 || it == 10_000 }
        } else {
            null
        }
        setContent {
            CoreUiSampleTheme {
                CoreUiSampleApp(benchmarkRows)
            }
        }
    }
}
