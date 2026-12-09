package com.dragon.fm.data.local

import com.dragon.fm.data.model.RadioStation
import com.dragon.fm.data.model.StreamLine
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QyfmBackupArchiveTest {

    @Test
    fun roundTripsStationIdsLinesMetadataAndLogo() {
        val station = RadioStation(
            id = "news-main",
            name = "新闻台,直播",
            url = "https://backup.example/news.mp3",
            favicon = "logo:news.png",
            country = "中国",
            state = "安徽",
            tags = "新闻,综合",
            isFavorite = true,
            lines = listOf(
                StreamLine(
                    lineId = "official",
                    name = "官方线路",
                    url = "https://stream.example/news.m3u8",
                    isStable = true,
                    priority = 1
                ),
                StreamLine(
                    lineId = "backup",
                    name = "备用线路",
                    url = "https://backup.example/news.mp3",
                    isStable = false,
                    priority = 2
                )
            ),
            activeLineIndex = 1
        )

        val text = QyfmBackupArchive.buildPlaylist(
            listOf(station),
            mapOf(station.id to "logos/news.png")
        )
        val restored = QyfmBackupArchive.parsePlaylist(text).single()

        assertTrue(QyfmBackupArchive.isQyfmPlaylist(text))
        assertEquals(station.id, restored.id)
        assertEquals(station.name, restored.name)
        assertEquals(station.activeLineIndex, restored.activeLineIndex)
        assertEquals(station.lines.map { it.lineId }, restored.lines.map { it.lineId })
        assertEquals(station.lines.map { it.url }, restored.lines.map { it.url })
        assertEquals("logo:news.png", restored.favicon)
        assertEquals(station.isFavorite, restored.isFavorite)
    }

    @Test
    fun writesPortableSettingsAndBluetoothBindingsWithoutPassword() {
        val bindings = listOf(
            BluetoothBinding("car", "Car Audio", autoPlay = true, lastConnectedAt = 1000L),
            BluetoothBinding("headset", "Headphones", autoPlay = false, lastConnectedAt = 2000L)
        )
        val properties = QyfmBackupArchive.settingsToProperties(
            mapOf(
                "pref_simple_theme_id" to "lunar_light",
                "pref_dynamic_color" to false,
                "pref_auto_resume_bluetooth" to true,
                "pref_bluetooth_resume_window_minutes" to 480,
                "pref_bluetooth_bindings" to Json.encodeToString(bindings),
                "pref_webdav_pass" to "must-not-be-exported"
            )
        )
        val restored = QyfmBackupArchive.propertiesToSettings(properties)
        val restoredBindings = Json.decodeFromString<List<BluetoothBinding>>(
            restored["pref_bluetooth_bindings"].toString()
        )

        assertEquals("lunar_light", restored["pref_simple_theme_id"])
        assertEquals(false, restored["pref_dynamic_color"])
        assertEquals(480, restored["pref_bluetooth_resume_window_minutes"])
        assertEquals(bindings, restoredBindings)
        assertFalse(properties.contains("must-not-be-exported"))
        assertFalse(properties.contains("webdavPassword"))
    }

    @Test
    fun preservesAnExplicitEmptyBluetoothBindingList() {
        val restored = QyfmBackupArchive.propertiesToSettings(
            QyfmBackupArchive.settingsToProperties(
                mapOf("pref_bluetooth_bindings" to "[]")
            )
        )

        assertEquals("[]", restored["pref_bluetooth_bindings"])
    }

    @Test
    fun restoresPlainV108M3uAndExplicitStationOrder() {
        val text = """
            #EXTM3U
            #EXTINF:-1 tvg-logo="https://icons.example/a.png",A 台
            https://example.com/a
            #EXTINF:-1,B 台
            https://example.com/b
        """.trimIndent()
        val parsed = QyfmBackupArchive.parsePlaylist(text)
        val ordered = PlaylistOrderPolicy.apply(
            parsed,
            listOf(parsed[1].id, parsed[0].id)
        )

        assertEquals(listOf("B 台", "A 台"), ordered.map { it.name })
        assertEquals("https://icons.example/a.png", parsed[0].favicon)
        assertFalse(QyfmBackupArchive.isQyfmPlaylist(text))
    }
}
