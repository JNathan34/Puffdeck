package com.henriquesebastiao.downtify.core.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.henriquesebastiao.downtify.core.model.AppFont
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceSettingsTest {
    private val store = object : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            transform(data.value).also { data.value = it }
    }

    @Test
    fun `a fresh install gets Google Sans Flex`() = runTest {
        val settings = SettingsRepository(store).settings.first()
        assertEquals(AppFont.GoogleSansFlex, settings.font)
    }

    @Test
    fun notificationButtonsSwapAndBothCanBeHidden() = runTest {
        val repository = SettingsRepository(store)
        val defaults = repository.settings.first().notificationControls
        assertEquals(NotificationControls(NotificationAction.Shuffle, NotificationAction.Like), defaults)
        val swapped = defaults.select(true, NotificationAction.Like)
        assertEquals(NotificationControls(NotificationAction.Like, NotificationAction.Shuffle), swapped)
        repository.setNotificationControls(swapped)
        assertEquals(swapped, SettingsRepository(store).settings.first().notificationControls)
        repository.setNotificationControls(swapped.select(true, NotificationAction.None).select(false, NotificationAction.None))
        assertEquals(NotificationControls(NotificationAction.None, NotificationAction.None),
            SettingsRepository(store).settings.first().notificationControls)
    }

    @Test
    fun oldFloatingPreferenceNoLongerChangesAppearance() = runTest {
        val repository = SettingsRepository(store)
        val original = repository.settings.first()
        store.data.value = androidx.datastore.preferences.core.preferencesOf(
            androidx.datastore.preferences.core.booleanPreferencesKey("floating_nav_bar") to true,
        )
        assertEquals(original, repository.settings.first())
    }

    @Test
    fun `Groove persists independently of the regular appearance`() = runTest {
        val repository = SettingsRepository(store)
        repository.setTheme(ThemeMode.Light)
        repository.setGroove(true)
        val restored = SettingsRepository(store).settings.first()
        assertTrue(restored.groove)
        assertEquals(ThemeMode.Light, restored.theme)
    }

    @Test
    fun `someone who picked the Downtify font before keeps the classic look`() = runTest {
        store.data.value = store.data.value.toMutablePreferences().apply {
            this[stringPreferencesKey("font")] = "Downtify"
        }
        assertEquals(AppFont.Downtify, SettingsRepository(store).settings.first().font)
    }
}
