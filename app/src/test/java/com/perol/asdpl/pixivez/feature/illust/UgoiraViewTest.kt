package com.perol.asdpl.pixivez.feature.illust

import com.perol.asdpl.pixivez.data.model.FramesBean
import com.perol.asdpl.pixivez.feature.download.UgoiraFetch
import com.perol.asdpl.pixivez.feature.download.UgoiraKey
import com.perol.asdpl.pixivez.feature.download.UgoiraResolution
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class UgoiraViewTest {
    private val frames = listOf(FramesBean("000000.jpg", 50))
    private val medium = UgoiraFetch.Ready(UgoiraKey(1, UgoiraResolution.Medium), File("m.zip"), frames)
    private val large = UgoiraFetch.Ready(UgoiraKey(1, UgoiraResolution.Large), File("l.zip"), frames)

    @Test
    fun cachedSourcePlaysWhileTheRequestedOneLoads() {
        val loading = UgoiraFetch.Loading(40)
        assertEquals(UgoiraView.Playing(medium, loading), ugoiraView(medium, loading))
        assertEquals(UgoiraView.Playing(large), ugoiraView(medium, large))
        // A failed upgrade keeps the cached source playing.
        assertEquals(UgoiraView.Playing(medium), ugoiraView(medium, UgoiraFetch.Failed))
    }

    @Test
    fun withoutACachedSourceTheFetchDecides() {
        assertEquals(UgoiraView.Loading(null), ugoiraView(null, UgoiraFetch.Loading(null)))
        assertEquals(UgoiraView.Playing(large), ugoiraView(null, large))
        assertEquals(UgoiraView.Failed, ugoiraView(null, UgoiraFetch.Failed))
        assertEquals(UgoiraView.Idle, ugoiraView(null, UgoiraFetch.Idle))
        assertEquals(UgoiraView.Idle, ugoiraView(null, null))
    }
}
