package com.dragon.fm.player

import com.dragon.fm.data.model.RadioStation
import com.dragon.fm.data.model.StreamLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class RadioStreamOptimizerTest {

    @Test
    fun mapsQingtingProgressiveMp3ToAacHls() {
        assertEquals(
            "https://ls-hw.qtfm.cn/live/20500149/64k.m3u8?format=aac",
            RadioStreamOptimizer.toAacHlsUrl(
                "https://lhttp.qtfm.cn/live/20500149/64k.mp3"
            )
        )
        assertEquals(
            "https://ls-hw.qtfm.cn/live/4915/128k.m3u8?format=aac",
            RadioStreamOptimizer.toAacHlsUrl(
                "http://lhttp.qingting.fm/live/4915/128k.mp3?token=test"
            )
        )
    }

    @Test
    fun addsStableAacLineAndKeepsOriginalMp3AsFallback() {
        val station = RadioStation(
            id = "qingchen",
            name = "清晨音乐台",
            url = "https://lhttp.qingting.fm/live/4915/64k.mp3"
        )

        val optimized = RadioStreamOptimizer.optimize(station)

        assertEquals(0, optimized.activeLineIndex)
        assertEquals(2, optimized.lines.size)
        assertEquals(
            "https://ls-hw.qtfm.cn/live/4915/64k.m3u8?format=aac",
            optimized.playUrl
        )
        assertEquals(station.url, optimized.lines[1].url)
        assertTrue(optimized.lines[0].isStable)
        assertTrue(!optimized.lines[1].isStable)
    }

    @Test
    fun leavesAlreadyOptimizedOrUnrelatedStreamsUntouched() {
        val aacStation = RadioStation(
            id = "aac",
            name = "AAC",
            url = "https://ls-hw.qtfm.cn/live/4915/64k.m3u8?format=aac",
            lines = listOf(
                StreamLine(
                    lineId = "aac",
                    name = "AAC 稳定线路",
                    url = "https://ls-hw.qtfm.cn/live/4915/64k.m3u8?format=aac"
                )
            )
        )
        val unrelated = RadioStation(
            id = "other",
            name = "Other",
            url = "https://example.com/live.mp3"
        )

        assertSame(aacStation, RadioStreamOptimizer.optimize(aacStation))
        assertSame(unrelated, RadioStreamOptimizer.optimize(unrelated))
    }

    @Test
    fun migratesTheRetiredNz936Host() {
        assertEquals(
            "http://radiolive.nz936.com:8443/fm994",
            RadioStreamOptimizer.migrateLegacyNz936Url(
                "http://radio.936.nz:8443/fm994"
            )
        )
        val station = RadioStation(
            id = "nz936",
            name = "新西兰 994",
            url = "http://radio.936.nz:8443/fm994"
        )

        assertEquals(
            "http://radiolive.nz936.com:8443/fm994",
            RadioStreamOptimizer.optimize(station).playUrl
        )
    }
}
