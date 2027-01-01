package com.example.securegallery.core.utils

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

enum class AppThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

@Singleton
class AppPreferences @Inject constructor(
    @ApplicationContext context: Context
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _themeMode = MutableStateFlow(loadThemeMode())
    val themeMode: StateFlow<AppThemeMode> = _themeMode.asStateFlow()

    private val _isListView = MutableStateFlow(prefs.getBoolean(KEY_LIST_VIEW, false))
    val isListView: StateFlow<Boolean> = _isListView.asStateFlow()

    private val _dynamicColor = MutableStateFlow(prefs.getBoolean(KEY_DYNAMIC_COLOR, true))
    val dynamicColor: StateFlow<Boolean> = _dynamicColor.asStateFlow()

    private val _gridColumns = MutableStateFlow(prefs.getInt(KEY_GRID_COLUMNS, 4))
    val gridColumns: StateFlow<Int> = _gridColumns.asStateFlow()

    fun setThemeMode(mode: AppThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
        _themeMode.value = mode
    }

    fun setListView(listView: Boolean) {
        prefs.edit().putBoolean(KEY_LIST_VIEW, listView).apply()
        _isListView.value = listView
    }

    fun setDynamicColor(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DYNAMIC_COLOR, enabled).apply()
        _dynamicColor.value = enabled
    }

    fun setGridColumns(cols: Int) {
        val clamped = cols.coerceIn(2, 5)
        prefs.edit().putInt(KEY_GRID_COLUMNS, clamped).apply()
        _gridColumns.value = clamped
    }

    private fun loadThemeMode(): AppThemeMode {
        val raw = prefs.getString(KEY_THEME_MODE, AppThemeMode.SYSTEM.name)
        return runCatching { AppThemeMode.valueOf(raw.orEmpty()) }.getOrDefault(AppThemeMode.SYSTEM)
    }

    companion object {
        private const val PREFS_NAME = "secure_gallery_app_prefs"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_LIST_VIEW = "default_list_view"
        private const val KEY_DYNAMIC_COLOR = "dynamic_color"
        private const val KEY_GRID_COLUMNS = "grid_columns"
    }
}
