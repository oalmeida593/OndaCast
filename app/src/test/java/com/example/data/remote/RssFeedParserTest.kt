package com.example.data.remote

import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RssFeedParserTest {

    @Test
    fun `parses valid rss podcast channel and episodes`() {
        val sampleRss = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd">
              <channel>
                <title>Podcast Teste</title>
                <itunes:author>Equipe Onda</itunes:author>
                <description><![CDATA[<p>Conversas sobre <b>tecnologia</b> e design.</p>]]></description>
                <itunes:image href="https://example.com/cover.jpg"/>
                <itunes:category text="Tecnologia"/>
                <item>
                  <title>Episódio 1: Começo</title>
                  <guid>ep-1</guid>
                  <pubDate>Sun, 13 Dec 2026 10:00:00 +0000</pubDate>
                  <itunes:duration>42:15</itunes:duration>
                  <enclosure url="https://example.com/ep1.mp3" type="audio/mpeg"/>
                  <description>Resumo do episódio inaugural.</description>
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val parser = RssFeedParser(OkHttpClient())
        val parsed = parser.parseXml(feedUrl = "https://example.com/feed.xml", xml = sampleRss)

        assertEquals("Podcast Teste", parsed.show.title)
        assertEquals("Equipe Onda", parsed.show.author)
        assertEquals("https://example.com/cover.jpg", parsed.show.artworkUrl)
        assertEquals("Tecnologia", parsed.show.genre)
        assertEquals(1, parsed.episodes.size)

        val ep = parsed.episodes.first()
        assertEquals("Episódio 1: Começo", ep.title)
        assertEquals("https://example.com/ep1.mp3", ep.audioUrl)
        assertEquals((42 * 60 + 15) * 1000L, ep.durationMs)
    }
}
