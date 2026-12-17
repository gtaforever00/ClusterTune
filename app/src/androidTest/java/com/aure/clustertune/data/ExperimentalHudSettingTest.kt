package com.aure.clustertune.data

import android.content.Intent
import android.provider.Settings
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aure.clustertune.overlay.OverlayHostService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExperimentalHudSettingTest {
    @Test fun hudDoesNotDependOnExperimentalSetting() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        assumeTrue(Settings.canDrawOverlays(context))
        val storage = SettingsStorage(context)
        val previous = storage.settings.first().autoTuneEnabled
        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        fun hudVisible(): Boolean {
            var visible = false
            instrumentation.runOnMainSync {
                visible = WindowInspector.getGlobalWindowViews().any {
                    (it.layoutParams as? WindowManager.LayoutParams)?.title == "ClusterTune performance HUD"
                }
            }
            return visible
        }
        fun await(message: String, condition: () -> Boolean) {
            val deadline = android.os.SystemClock.uptimeMillis() + 10_000
            while (!condition() && android.os.SystemClock.uptimeMillis() < deadline) Thread.sleep(50)
            assertTrue(message, condition())
        }
        try {
            storage.persistAutoTuneEnabled(false)
            scenario.onActivity { OverlayHostService.togglePerformanceHud(it) }
            await("the HUD shows with Experimental off", ::hudVisible)
            scenario.onActivity { OverlayHostService.togglePerformanceHud(it) }
            await("a second toggle removes the HUD") { !hudVisible() }
        } finally {
            context.stopService(Intent(context, OverlayHostService::class.java))
            storage.persistAutoTuneEnabled(previous)
            scenario.close()
        }
    }
}
