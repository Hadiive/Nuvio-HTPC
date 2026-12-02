package com.nuvio.app.features.player

import com.nuvio.app.features.player.autosync.AutoSyncSubtitleCueParser
import com.nuvio.app.features.player.autosync.AutomaticSubtitleSync
import kotlinx.coroutines.CancellationException

// fork:hadi - see SubtitleQualityRanking.kt. Reuses AutoSync's download (charset detection included)
// and its parser, which reads SRT, WebVTT, ASS/SSA and TTML.
internal actual suspend fun downloadSubtitleCuesForScoring(subtitle: AddonSubtitle): List<SubtitleQualityCue>? =
    try {
        val body = AutomaticSubtitleSync.downloadSubtitleBody(
            url = subtitle.url,
            headers = emptyMap(),
            languageHint = subtitle.language,
        )
        AutoSyncSubtitleCueParser.parse(body, subtitle.url)
            .map { SubtitleQualityCue(startMs = it.startTimeMs, endMs = it.endTimeMs, text = it.text) }
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (error: Throwable) {
        null
    }
