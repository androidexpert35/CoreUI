package com.tony.coreui.benchmark

import android.content.Intent
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import java.util.regex.Pattern
import org.junit.Rule
import org.junit.Test

/** Records cold startup and list refresh separately on the minified sample. */
class ScreenBenchmark {
    @get:Rule val benchmark = MacrobenchmarkRule()

    @Test
    fun coldStart() = benchmark.measureRepeated(
        packageName = "com.tony.coreui.sample",
        metrics = listOf(StartupTimingMetric()),
        iterations = 5,
        startupMode = StartupMode.COLD,
        compilationMode = CompilationMode.None(),
        setupBlock = { pressHome() }
    ) {
        startActivityAndWait()
    }

    @Test
    fun refresh() = measureRefresh()

    @Test
    fun refresh1000Rows() = measureRefresh(1_000)

    @Test
    fun refresh10000Rows() = measureRefresh(10_000)

    private fun measureRefresh(benchmarkRows: Int? = null) = benchmark.measureRepeated(
        packageName = "com.tony.coreui.sample",
        metrics = listOf(FrameTimingMetric()),
        iterations = 5,
        compilationMode = CompilationMode.Full(),
        setupBlock = {
            startActivityAndWait { intent ->
                if (benchmarkRows != null) {
                    intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    intent.putExtra("benchmarkRows", benchmarkRows)
                }
            }
            check(device.wait(Until.hasObject(By.res(ready)), 10_000))
            if (benchmarkRows != null) {
                check(device.wait(Until.hasObject(By.text("Row 1 of $benchmarkRows")), 10_000)) {
                    "Expected the $benchmarkRows-row benchmark catalog"
                }
            }
        }
    ) {
        repeat(4) {
            // A short-lived loading indicator can disappear between two UiAutomator polls.
            val button = checkNotNull(device.findObject(By.res(ready)))
            val revision = button.resourceName.substringAfter("reload_").toLong()
            button.click()
            check(device.wait(Until.hasObject(By.res("reload_${revision + 1}")), 10_000))
        }
    }

    private val ready = Pattern.compile("reload_[1-9][0-9]*")
}
