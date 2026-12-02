package com.nuvio.app.features.player

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.min

/**
 * fork:hadi - "best subtitle". Addons list their subtitles in no useful order, so the automatic pick
 * used to be simply the first one in the viewer's language. Before that pick, the candidates in
 * the language are downloaded and scored on what is inside them: whether the lines cover the
 * video's length, whether the text decoded cleanly, how dense and well-formed the timing is, how
 * many credit/advert lines it carries, and whether its release name matches the stream's.
 *
 * Automatic subtitle sync still runs afterwards on the winner, with the others as alternatives.
 */
internal data class SubtitleQualityCue(
    val startMs: Long,
    val endMs: Long,
    val text: String,
)

internal data class SubtitleQualityReport(
    val score: Int,
    val notes: List<String>,
)

internal data class RankedAddonSubtitle(
    val subtitle: AddonSubtitle,
    val report: SubtitleQualityReport,
)

/** Downloads and parses [subtitle] for scoring; null when it can't be fetched or read. */
internal expect suspend fun downloadSubtitleCuesForScoring(subtitle: AddonSubtitle): List<SubtitleQualityCue>?

internal object SubtitleQualityScorer {
    /** Below this a candidate is not used even if it is the only one that downloaded. */
    const val UNUSABLE_SCORE = -50

    private val AdvertLine = Regex(
        "opensubtitles|osdb\\.link|subscene|addic7ed|podnapisi|www\\.|https?://|\\.(?:com|net|org)\\b|" +
            "subtitles? by|synced? (?:and corrected )?by|corrected by|ripped by|translated by|" +
            "ترجم[ةه]\\s*(?:و\\s*)?(?:تعديل|إعداد|اعداد)|تمت الترجمة|ترجمة\\s*:|تابعونا|انستغرام|تويتر|تيليجرام",
        RegexOption.IGNORE_CASE,
    )
    private val Mojibake = Regex("[ØÙÚÛÃÂ][\\u0080-\\u00BF]")
    private val ArabicLetter = Regex("[\\u0600-\\u06FF]")
    private val LatinLetter = Regex("[A-Za-z]")
    private val Token = Regex("[^a-z0-9]+")
    private val IgnoredTokens = setOf("the", "and", "srt", "ass", "vtt", "mkv", "mp4", "avi", "eng", "ara", "arabic", "english")

    fun score(
        cues: List<SubtitleQualityCue>,
        language: String,
        mediaDurationMs: Long,
        subtitleName: String?,
        releaseName: String?,
    ): SubtitleQualityReport {
        val notes = mutableListOf<String>()
        val count = cues.size
        if (count < 20) return SubtitleQualityReport(-100, listOf("too few lines ($count)"))
        var score = 0
        val lastEndMs = cues.maxOf { it.endMs }

        if (mediaDurationMs > 60_000L) {
            val coverage = lastEndMs.toDouble() / mediaDurationMs
            score += when {
                coverage > 1.05 -> { notes += "runs past the end of the video"; -60 }
                coverage >= 0.8 -> (40 - abs(0.95 - coverage) * 120).toInt()
                coverage >= 0.5 -> { notes += "covers only part of the video"; 0 }
                else -> { notes += "much shorter than the video"; -50 }
            }
            val perMinute = count / (mediaDurationMs / 60_000.0)
            score += if (perMinute in 4.0..25.0) 15 else -10
        }

        val sample = cues.asSequence().take(300).joinToString(" ") { it.text }
        val mojibake = Mojibake.findAll(sample).count()
        val replacement = sample.count { it == '�' }
        if (mojibake > 20 || replacement > 10) {
            score -= 80
            notes += "garbled text"
        }
        if (language.lowercase().startsWith("ar")) {
            val arabic = ArabicLetter.findAll(sample).count()
            val latin = LatinLetter.findAll(sample).count()
            if (arabic > latin) score += 10 else { score -= 40; notes += "not Arabic text" }
        }

        val adverts = cues.count { AdvertLine.containsMatchIn(it.text) }
        if (adverts > 0) {
            score -= min(15, adverts * 3)
            notes += "$adverts credit/advert lines"
        }
        val outOfOrder = cues.zipWithNext().count { (a, b) -> b.startMs + 10 < a.startMs }
        if (outOfOrder > count / 20) {
            score -= 10
            notes += "jumbled timing"
        }

        if (!subtitleName.isNullOrBlank() && !releaseName.isNullOrBlank()) {
            val shared = tokens(subtitleName).intersect(tokens(releaseName)).size
            if (shared > 0) {
                score += min(30, shared * 6)
                notes += "matches the release"
            }
        }
        return SubtitleQualityReport(score, notes)
    }

    private fun tokens(value: String): Set<String> =
        value.lowercase().split(Token).filter { it.length > 2 && it !in IgnoredTokens }.toSet()
}

/**
 * Scores up to [maxCandidates] of [candidates] in parallel and returns them best first; candidates
 * that could not be downloaded in [timeoutMs] are left out.
 */
internal suspend fun rankAddonSubtitlesByQuality(
    candidates: List<AddonSubtitle>,
    mediaDurationMs: Long,
    releaseName: String?,
    maxCandidates: Int = 8,
    timeoutMs: Long = 8_000L,
): List<RankedAddonSubtitle> = coroutineScope {
    candidates.distinctBy { it.url }.take(maxCandidates).map { subtitle ->
        async {
            val cues = withTimeoutOrNull(timeoutMs) { downloadSubtitleCuesForScoring(subtitle) } ?: return@async null
            RankedAddonSubtitle(
                subtitle = subtitle,
                report = SubtitleQualityScorer.score(
                    cues = cues,
                    language = subtitle.language,
                    mediaDurationMs = mediaDurationMs,
                    subtitleName = subtitle.display,
                    releaseName = releaseName,
                ),
            )
        }
    }.awaitAll().filterNotNull().sortedByDescending { it.report.score }
}
