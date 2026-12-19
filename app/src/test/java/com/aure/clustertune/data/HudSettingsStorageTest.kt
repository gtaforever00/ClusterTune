package com.aure.clustertune.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.aure.clustertune.fusionhud.FusionEdge
import com.aure.clustertune.fusionhud.FusionSize
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class HudSettingsStorageTest {
    @get:Rule val folder = TemporaryFolder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var file: File

    @Before fun setUp() { file = File(folder.root, "hud.preferences_pb") }
    @After fun tearDown() { scope.cancel() }

    private fun dataStore() = PreferenceDataStoreFactory.create(scope = scope) { file }

    @Test
    fun stripEdgeDefaultsToTopAndKeepsTheSavedChoice() = runBlocking {
        val store = dataStore()
        val storage = HudSettingsStorage(store)
        assertEquals(FusionEdge.TOP, storage.settings.first().config.stripEdge)

        storage.persistStripEdge(FusionEdge.BOTTOM)
        assertEquals(FusionEdge.BOTTOM, storage.settings.first().config.stripEdge)
        storage.persistStripEdge(FusionEdge.TOP)
        assertEquals(FusionEdge.TOP, storage.settings.first().config.stripEdge)
    }

    @Test
    fun anUnknownSavedEdgeFallsBackToTop() = runBlocking {
        val store = dataStore()
        store.edit { it[stringPreferencesKey("strip_edge")] = "left" }
        assertEquals(FusionEdge.TOP, HudSettingsStorage(store).settings.first().config.stripEdge)
    }

    @Test
    fun theEdgeAndTheStripSizeAreSavedIndependentlyOfThePosition() = runBlocking {
        val storage = HudSettingsStorage(dataStore())
        storage.persistPosition(120, 80)
        storage.persistSize(FusionSize.STRIP)
        storage.persistStripEdge(FusionEdge.BOTTOM)
        val saved = storage.settings.first()
        assertEquals(FusionSize.STRIP, saved.config.size)
        assertEquals(FusionEdge.BOTTOM, saved.config.stripEdge)
        assertEquals(120, saved.xPx)
        assertEquals(80, saved.yPx)
    }

    @Test
    fun batteryTempIsOnByDefaultOnlyWhereThereIsRoomAndAChoiceWinsInEverySize() = runBlocking {
        val storage = HudSettingsStorage(dataStore())
        val expected = mapOf(
            FusionSize.FULL to true, FusionSize.TILES to true, FusionSize.MEGA to true,
            FusionSize.STRIP to true, FusionSize.PILL to false, FusionSize.BAR to false,
            FusionSize.MINIMAL to false,
        )
        expected.forEach { (size, on) ->
            storage.persistSize(size)
            assertEquals(size.token, on, storage.settings.first().config.showBatteryTemp)
        }
        storage.persistSwitch(HudSwitch.BATTERY_TEMP, true)
        storage.persistSize(FusionSize.PILL)
        assertEquals(true, storage.settings.first().config.showBatteryTemp)
        storage.persistSwitch(HudSwitch.BATTERY_TEMP, false)
        storage.persistSize(FusionSize.MEGA)
        assertEquals(false, storage.settings.first().config.showBatteryTemp)
    }
}
