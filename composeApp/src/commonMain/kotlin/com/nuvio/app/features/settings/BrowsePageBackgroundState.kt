package com.nuvio.app.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.nuvio.app.core.ui.BrowsePageBackgroundMode
import com.nuvio.app.features.home.HomeCatalogSettingsRepository
import com.nuvio.app.features.home.adaptiveAmbientActive

/**
 * The browsing page background mode that should actually be drawn right now.
 *
 * Returns [BrowsePageBackgroundMode.MatchBackground] whenever Adaptive or TV ambient background is
 * active so ambient mode always takes precedence.
 */
@Composable
internal fun rememberEffectiveBrowsePageBackgroundMode(): BrowsePageBackgroundMode {
    val mode by remember { ThemeSettingsRepository.browsePageBackgroundMode }.collectAsState()
    val homeSettings by remember { HomeCatalogSettingsRepository.uiState }.collectAsState()
    val ambientActive = homeSettings.adaptiveAmbientActive ||
        (homeSettings.tvModeEnabled && homeSettings.tvAmbientBackgroundEnabled)
    return if (ambientActive) BrowsePageBackgroundMode.MatchBackground else mode
}
