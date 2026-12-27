package com.tony.coreui.benchmark

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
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
    fun refresh() = benchmark.measureRepeated(
        packageName = "com.tony.coreui.sample",
        metrics = listOf(FrameTimingMetric()),
        iterations = 5,
        compilationMode = CompilationMode.Full(),
        setupBlock = {
            startActivityAndWait()
            check(device.wait(Until.hasObject(By.text("Open album lab")), 10_000))
        }
    ) {
        repeat(4) {
            device.findObject(By.text("Reload")).click()
            // Modal loading removes the catalog from accessibility in every locale.
            check(device.wait(Until.gone(By.text("Open album lab")), 3_000))
            check(device.wait(Until.hasObject(By.text("Open album lab")), 10_000))
        }
    }
}
