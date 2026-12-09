package com.dragon.fm.player

import com.dragon.fm.data.model.RadioStation
import com.dragon.fm.data.model.StreamLine

/**
 * Qingting's progressive 64k MP3 endpoint frequently runs below real-time.
 * Prefer its AAC HLS rendition and retain the original URL as a fallback line.
 */
internal object RadioStreamOptimizer {
    private val mp3UrlRegex = Regex(
        """^https?://(?:[^/]+\.)?(?:qtfm\.cn|qingting\.fm)/live/(\d+)/(\d+k)\.mp3(?:[?#].*)?$""",
        RegexOption.IGNORE_CASE
    )
    private val legacyNz936Regex = Regex(
        """^https?://radio\.936\.nz:8443/(fm994|am936)(?:[?#].*)?$""",
        RegexOption.IGNORE_CASE
    )

    fun optimize(station: RadioStation): RadioStation {
        val migrated = migrateLegacyHost(station)
        if (hasAacHlsLine(migrated)) return migrated

        val originalUrl = migrated.playUrl.trim()
        val aacUrl = toAacHlsUrl(originalUrl) ?: return migrated
        val fallbackLines = migrated.effectiveLines
            .filterNot { it.url == aacUrl }
            .distinctBy { it.url }
        val lines = buildList {
            add(
                StreamLine(
                    lineId = "qtfm-aac-stable",
                    name = "AAC 稳定线路",
                    url = aacUrl,
                    isStable = true,
                    priority = 1
                )
            )
            fallbackLines.forEachIndexed { index, line ->
                add(
                    line.copy(
                        isStable = false,
                        priority = index + 2
                    )
                )
            }
        }
        return migrated.copy(
            lines = lines,
            activeLineIndex = 0,
            hasDedicatedLine = true
        )
    }

    internal fun toAacHlsUrl(url: String): String? {
        val match = mp3UrlRegex.matchEntire(url.trim()) ?: return null
        val stationId = match.groupValues[1]
        val quality = match.groupValues[2].lowercase()
        return "https://ls-hw.qtfm.cn/live/$stationId/$quality.m3u8?format=aac"
    }

    internal fun migrateLegacyNz936Url(url: String): String? {
        val match = legacyNz936Regex.matchEntire(url.trim()) ?: return null
        return "http://radiolive.nz936.com:8443/${match.groupValues[1]}"
    }

    private fun migrateLegacyHost(station: RadioStation): RadioStation {
        val replacement = migrateLegacyNz936Url(station.playUrl) ?: return station
        val lines = station.lines.map { line ->
            val migratedUrl = migrateLegacyNz936Url(line.url)
            if (migratedUrl == null) line else line.copy(url = migratedUrl)
        }
        return station.copy(
            url = replacement,
            urlResolved = replacement,
            lines = lines
        )
    }

    private fun hasAacHlsLine(station: RadioStation): Boolean =
        station.effectiveLines.any {
            it.url.contains(".m3u8", ignoreCase = true) &&
                it.url.contains("format=aac", ignoreCase = true)
        }
}
