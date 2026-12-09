package com.dragon.fm.data.local

import com.dragon.fm.data.model.RadioStation
import com.dragon.fm.data.model.StreamLine
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * QYFM HM and Android compatible M3U/settings archive format.
 */
internal object QyfmBackupArchive {
    private const val FORMAT_MARKER = "#EXT-QYFM-FORMAT:1"
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun isQyfmPlaylist(text: String): Boolean {
        val normalized = text.removePrefix("\uFEFF")
        return normalized.contains("#EXTM3U", ignoreCase = true) &&
            normalized.contains(FORMAT_MARKER, ignoreCase = true)
    }

    fun buildPlaylist(
        stations: List<RadioStation>,
        logoFiles: Map<String, String>
    ): String = buildString {
        appendLine("#EXTM3U")
        appendLine(FORMAT_MARKER)
        stations.forEach { station ->
            val stationLines = station.effectiveLines
            val activeIndex = station.activeLineIndex
                .takeIf { it in stationLines.indices }
                ?: 0
            val logo = logoFiles[station.id] ?: station.favicon.orEmpty()
            appendLine("#EXT-QYFM-ID:${encodeValue(station.id)}")
            appendLine("#EXT-QYFM-NAME:${encodeValue(station.name)}")
            appendLine(
                "#EXT-QYFM-META:" +
                    "${encodeValue(station.tags)}|" +
                    "${encodeValue(station.country)}|" +
                    "${encodeValue(station.state.orEmpty())}|" +
                    "${if (station.isFavorite) "1" else "0"}|$activeIndex"
            )
            stationLines.forEachIndexed { index, line ->
                appendLine(
                    "#EXT-QYFM-LINE:$index|${line.priority}|" +
                        "${if (line.isStable) "1" else "0"}|" +
                        "${encodeValue(line.lineId)}|" +
                        "${encodeValue(line.name)}|" +
                        encodeValue(line.url)
                )
            }
            val safeLogo = logo.replace("\"", "%22")
            val logoAttribute = if (safeLogo.isNotBlank()) " tvg-logo=\"$safeLogo\"" else ""
            appendLine("#EXTINF:-1$logoAttribute,${station.name.replace(',', '，')}")
            appendLine(station.playUrl)
        }
    }

    fun parsePlaylist(text: String): List<RadioStation> {
        val normalized = text.removePrefix("\uFEFF")
        return if (isQyfmPlaylist(normalized)) {
            parseQyfmPlaylist(normalized)
        } else {
            parsePlainM3u(normalized)
        }
    }

    fun settingsToProperties(settings: Map<String, Any?>): String {
        val bindings = decodeBindings(settings["pref_bluetooth_bindings"]?.toString())
        val fields = linkedMapOf(
            "autoUpdate" to boolText(settings["pref_auto_update_enabled"], default = true),
            "autoResume" to boolText(settings["pref_auto_resume_bluetooth"], default = true),
            "resumeWindowMinutes" to intText(
                settings["pref_bluetooth_resume_window_minutes"],
                default = 120
            ),
            "editMode" to boolText(settings["pref_edit_station"], default = true),
            "editStreamUrl" to boolText(settings["pref_edit_stream_url"], default = true),
            "themeId" to encodeValue(settings["pref_simple_theme_id"]?.toString() ?: "lunar_light"),
            "dynamicColor" to boolText(settings["pref_dynamic_color"], default = true),
            "transparentUi" to boolText(settings["pref_transparent_ui"], default = false),
            "clickStationToPlay" to boolText(settings["pref_click_station_play"], default = true),
            "autoPlayOnLaunch" to boolText(settings["pref_auto_play_on_launch"], default = true),
            "playbackMemory" to boolText(settings["pref_playback_memory"], default = true),
            "fastStart" to boolText(settings["pref_fast_start"], default = true),
            "largeBuffer" to boolText(settings["pref_large_buffer"], default = false),
            "pauseOnUnplug" to boolText(settings["pref_pause_on_unplug"], default = true),
            "pauseOnBluetoothDisconnect" to boolText(
                settings["pref_pause_on_bluetooth_disconnect"],
                default = true
            ),
            "autoPlayOnBluetoothConnect" to boolText(
                settings["pref_auto_play_on_bluetooth_connect"],
                default = true
            ),
            // Android uses Media3, but these values keep the ZIP portable to HM defaults.
            "icecastCompatibility" to "1",
            "ffmpegDecoder" to "1",
            "lastStationId" to encodeValue(settings["pref_last_station_id"]?.toString().orEmpty()),
            "webdavUrl" to encodeValue(settings["pref_webdav_url"]?.toString().orEmpty()),
            "webdavUser" to encodeValue(settings["pref_webdav_user"]?.toString().orEmpty()),
            "webdavFile" to encodeValue(
                settings["pref_webdav_file"]?.toString()
                    ?: "qyfm-backup.zip"
            ),
            "bluetoothBindingCount" to bindings.size.toString()
        )
        bindings.take(3).forEachIndexed { index, binding ->
            fields["bluetoothBinding.$index.deviceId"] = encodeValue(binding.deviceId)
            fields["bluetoothBinding.$index.deviceName"] = encodeValue(binding.deviceName)
            fields["bluetoothBinding.$index.autoPlay"] = if (binding.autoPlay) "1" else "0"
            fields["bluetoothBinding.$index.lastConnectedAt"] =
                binding.lastConnectedAt.toString()
        }
        return fields.entries.joinToString(separator = "\n", postfix = "\n") {
            "${it.key}=${it.value}"
        }
    }

    fun propertiesToSettings(text: String): Map<String, Any?> {
        val values = text.lineSequence().mapNotNull { line ->
            val separator = line.indexOf('=')
            if (separator <= 0) null
            else line.substring(0, separator) to line.substring(separator + 1)
        }.toMap()
        val result = mutableMapOf<String, Any?>()
        fun boolean(key: String, pref: String) {
            values[key]?.let { result[pref] = it == "1" || it.equals("true", ignoreCase = true) }
        }
        fun integer(key: String, pref: String) {
            values[key]?.toIntOrNull()?.let { result[pref] = it }
        }
        fun string(key: String, pref: String) {
            values[key]?.let { result[pref] = decodeValue(it) }
        }

        boolean("autoUpdate", "pref_auto_update_enabled")
        boolean("autoResume", "pref_auto_resume_bluetooth")
        integer("resumeWindowMinutes", "pref_bluetooth_resume_window_minutes")
        boolean("editMode", "pref_edit_station")
        boolean("editStreamUrl", "pref_edit_stream_url")
        string("themeId", "pref_simple_theme_id")
        boolean("dynamicColor", "pref_dynamic_color")
        boolean("transparentUi", "pref_transparent_ui")
        boolean("clickStationToPlay", "pref_click_station_play")
        boolean("autoPlayOnLaunch", "pref_auto_play_on_launch")
        boolean("playbackMemory", "pref_playback_memory")
        boolean("fastStart", "pref_fast_start")
        boolean("largeBuffer", "pref_large_buffer")
        boolean("pauseOnUnplug", "pref_pause_on_unplug")
        boolean("pauseOnBluetoothDisconnect", "pref_pause_on_bluetooth_disconnect")
        boolean("autoPlayOnBluetoothConnect", "pref_auto_play_on_bluetooth_connect")
        string("lastStationId", "pref_last_station_id")
        string("webdavUrl", "pref_webdav_url")
        string("webdavUser", "pref_webdav_user")
        string("webdavFile", "pref_webdav_file")

        val count = values["bluetoothBindingCount"]
            ?.toIntOrNull()
            ?.coerceIn(0, 3)
            ?: 0
        val bindings = buildList {
            repeat(count) { index ->
                val deviceId = decodeValue(
                    values["bluetoothBinding.$index.deviceId"].orEmpty()
                )
                if (deviceId.isNotBlank()) {
                    add(
                        BluetoothBinding(
                            deviceId = deviceId,
                            deviceName = decodeValue(
                                values["bluetoothBinding.$index.deviceName"].orEmpty()
                            ).ifBlank { deviceId },
                            autoPlay = values["bluetoothBinding.$index.autoPlay"] == "1",
                            lastConnectedAt = values[
                                "bluetoothBinding.$index.lastConnectedAt"
                            ]?.toLongOrNull() ?: 0L
                        )
                    )
                }
            }
        }
        if (values.containsKey("bluetoothBindingCount")) {
            result["pref_bluetooth_bindings"] = json.encodeToString(bindings)
        }
        return result
    }

    private fun parseQyfmPlaylist(text: String): List<RadioStation> {
        val stations = mutableListOf<RadioStation>()
        var id = ""
        var tags = ""
        var country = ""
        var state = ""
        var favorite = false
        var activeLineIndex = 0
        var lines = mutableListOf<StreamLine>()
        var pendingName = ""
        var explicitName = ""
        var pendingLogo = ""

        text.lineSequence().forEach { raw ->
            val line = raw.trim()
            when {
                line.startsWith("#EXT-QYFM-ID:", ignoreCase = true) -> {
                    id = decodeValue(line.substringAfter(':'))
                }
                line.startsWith("#EXT-QYFM-NAME:", ignoreCase = true) -> {
                    explicitName = decodeValue(line.substringAfter(':'))
                }
                line.startsWith("#EXT-QYFM-META:", ignoreCase = true) -> {
                    val fields = line.substringAfter(':').split('|')
                    tags = decodeValue(fields.getOrNull(0).orEmpty())
                    country = decodeValue(fields.getOrNull(1).orEmpty())
                    state = decodeValue(fields.getOrNull(2).orEmpty())
                    favorite = fields.getOrNull(3) == "1"
                    activeLineIndex = fields.getOrNull(4)?.toIntOrNull() ?: 0
                }
                line.startsWith("#EXT-QYFM-LINE:", ignoreCase = true) -> {
                    val fields = line.substringAfter(':').split('|')
                    val url = decodeValue(fields.getOrNull(5).orEmpty())
                    if (url.isNotBlank()) {
                        val index = fields.getOrNull(0)?.toIntOrNull() ?: lines.size
                        lines += StreamLine(
                            lineId = decodeValue(fields.getOrNull(3).orEmpty())
                                .ifBlank { "line-${index + 1}" },
                            name = decodeValue(fields.getOrNull(4).orEmpty())
                                .ifBlank { "线路 ${index + 1}" },
                            url = url,
                            isStable = fields.getOrNull(2) == "1",
                            priority = fields.getOrNull(1)?.toIntOrNull() ?: index + 1
                        )
                    }
                }
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    pendingName = line.substringAfterLast(',', "").trim()
                    pendingLogo = parseLogo(line)
                }
                line.isBlank() || line.startsWith("#") -> Unit
                line.startsWith("http://", ignoreCase = true) ||
                    line.startsWith("https://", ignoreCase = true) -> {
                    val stationId = id.ifBlank { stableStationId(line, pendingName) }
                    val stationLines = lines.ifEmpty {
                        mutableListOf(
                            StreamLine(
                                lineId = "default",
                                name = "M3U 主线",
                                url = line,
                                isStable = false
                            )
                        )
                    }
                    val safeIndex = activeLineIndex.takeIf {
                        it in stationLines.indices
                    } ?: 0
                    stations += RadioStation(
                        id = stationId,
                        name = explicitName.ifBlank { pendingName }.ifBlank { stationId },
                        url = line,
                        urlResolved = line,
                        favicon = archiveLogoValue(pendingLogo),
                        country = country.ifBlank { "恢复的播放列表" },
                        state = state.ifBlank { null },
                        tags = tags,
                        isFavorite = favorite,
                        lines = stationLines,
                        activeLineIndex = safeIndex
                    )
                    id = ""
                    tags = ""
                    country = ""
                    state = ""
                    favorite = false
                    activeLineIndex = 0
                    lines = mutableListOf()
                    pendingName = ""
                    explicitName = ""
                    pendingLogo = ""
                }
            }
        }
        return stations
    }

    private fun parsePlainM3u(text: String): List<RadioStation> =
        M3uPlaylistIO.parse(text).map { entry ->
            RadioStation(
                id = stableStationId(entry.url, entry.name),
                name = entry.name,
                url = entry.url,
                urlResolved = entry.url,
                favicon = archiveLogoValue(entry.logo.orEmpty()),
                country = "恢复的播放列表",
                state = "M3U",
                tags = "M3U",
                lines = listOf(
                    StreamLine(
                        lineId = "default",
                        name = "M3U 主线",
                        url = entry.url,
                        isStable = false
                    )
                )
            )
        }

    private fun parseLogo(extInf: String): String {
        val match = Regex("""tvg-logo\s*=\s*"([^"]*)"""", RegexOption.IGNORE_CASE)
            .find(extInf)
        return decodeValue(match?.groupValues?.getOrNull(1).orEmpty())
    }

    private fun archiveLogoValue(raw: String): String? {
        val value = raw.trim()
        return when {
            value.isBlank() -> null
            value.startsWith("logos/", ignoreCase = true) ||
                value.startsWith("logo:") ->
                "logo:${value.substringAfterLast('/').removePrefix("logo:")}"
            else -> value
        }
    }

    private fun stableStationId(url: String, name: String): String {
        val key = "${url.trim().lowercase()}|${name.trim()}"
        return "m3u-" + Integer.toHexString(key.hashCode())
    }

    private fun decodeBindings(raw: String?): List<BluetoothBinding> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            json.decodeFromString<List<BluetoothBinding>>(raw)
        }.getOrDefault(emptyList()).take(3)
    }

    private fun boolText(value: Any?, default: Boolean): String {
        val enabled = when (value) {
            is Boolean -> value
            is Number -> value.toInt() != 0
            is String -> value == "1" || value.equals("true", ignoreCase = true)
            else -> default
        }
        return if (enabled) "1" else "0"
    }

    private fun intText(value: Any?, default: Int): String = when (value) {
        is Number -> value.toInt().coerceIn(5, 1440).toString()
        is String -> value.toIntOrNull()?.coerceIn(5, 1440)?.toString() ?: default.toString()
        else -> default.toString()
    }

    private fun encodeValue(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")

    private fun decodeValue(value: String): String =
        runCatching { URLDecoder.decode(value, Charsets.UTF_8.name()) }.getOrDefault(value)
}
