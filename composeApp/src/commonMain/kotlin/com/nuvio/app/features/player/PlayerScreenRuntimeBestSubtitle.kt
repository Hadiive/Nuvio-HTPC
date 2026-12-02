package com.nuvio.app.features.player

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * fork:hadi - the automatic addon subtitle pick, by content rather than list order (see
 * [rankAddonSubtitlesByQuality]). With one candidate in the language there is nothing to compare
 * and it loads straight away; otherwise the pick waits for the scores (a few seconds at most) so
 * mpv loads one subtitle once instead of switching mid-playback. A choice the viewer makes in the
 * meantime, or a source change, wins and the scores are dropped.
 */
internal fun PlayerScreenRuntime.selectAutomaticAddonSubtitle(addon: AddonSubtitle) {
    val sameLanguage = addonSubtitles.filter { candidate ->
        candidate.language.equals(addon.language, ignoreCase = true) &&
            !playerSettingsUiState.rejectsAddonSubtitle(candidate)
    }
    if (sameLanguage.size < 2) {
        applyAutomaticAddonSubtitle(addon)
        return
    }
    val sourceAtStart = activeSourceUrl
    val choiceAtStart = Triple(selectedAddonSubtitleId, selectedSubtitleIndex, useCustomSubtitles)
    val durationMs = playbackSnapshot.durationMs
    val releaseName = listOfNotNull(activeStreamFilename, activeStreamTitle).joinToString(" ")
    // The language's own first pick goes first so it keeps ties.
    val ordered = listOf(addon) + sameLanguage.filter { it.url != addon.url }
    scope.launch {
        val ranked = try {
            rankAddonSubtitlesByQuality(ordered, durationMs, releaseName)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Throwable) {
            emptyList()
        }
        if (activeSourceUrl != sourceAtStart ||
            Triple(selectedAddonSubtitleId, selectedSubtitleIndex, useCustomSubtitles) != choiceAtStart
        ) return@launch
        val best = ranked.firstOrNull { it.report.score > SubtitleQualityScorer.UNUSABLE_SCORE }
        applyAutomaticAddonSubtitle(best?.subtitle ?: addon)
        if (best != null && best.subtitle.url != addon.url) {
            showSubtitleMessage("Best of ${ranked.size} subtitles: ${best.subtitle.addonName ?: best.subtitle.display}")
        }
    }
}

private fun PlayerScreenRuntime.applyAutomaticAddonSubtitle(addon: AddonSubtitle) {
    selectedAddonSubtitleId = addon.id.ifBlank { addon.url }
    selectedSubtitleIndex = -1
    useCustomSubtitles = true
    loadAddonSubtitle(addon, allowBetterMatch = true)
}
