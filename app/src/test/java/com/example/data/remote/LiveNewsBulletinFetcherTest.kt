package com.example.data.remote

import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LiveNewsBulletinFetcherTest {

    private val fetcher = LiveNewsBulletinFetcher(OkHttpClient())

    @Test
    fun `parses g1 rss ignoring content encoded sponsored posts and video prefixes`() {
        val g1Xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0" xmlns:content="http://purl.org/rss/1.0/modules/content/">
              <channel>
                <title>g1 &gt; São Carlos e Araraquara</title>
                <item>
                  <title>Especial publicitário de loja local</title>
                  <description>Texto patrocinado que deve ser ignorado.</description>
                  <link>https://g1.globo.com/sp/sao-carlos-regiao/especial-publicitario/loja/noticia.ghtml</link>
                  <pubDate>Thu, 17 Dec 2026 21:00:00 -0000</pubDate>
                </item>
                <item>
                  <title>VÍDEO: Araraquara retoma castração gratuita de cães e gatos</title>
                  <description><![CDATA[<img src="https://example.com/foto.jpg"/>Ação da prefeitura atende tutores cadastrados nesta semana em Araraquara.]]></description>
                  <content:encoded><![CDATA[<p>TEXTO_LONGO_QUE_NAO_DEVE_ENTRAR_NO_RESUMO</p>]]></content:encoded>
                  <link>https://g1.globo.com/sp/sao-carlos-regiao/noticia/2026/12/17/castracao.ghtml</link>
                  <pubDate>Thu, 17 Dec 2026 20:30:00 -0000</pubDate>
                </item>
                <item>
                  <title>Siga o EPTV 2 Ribeirão e Franca</title>
                  <description>Acompanhe as notícias desta quinta-feira.</description>
                  <link>https://g1.globo.com/sp/sao-carlos-regiao/ao-vivo/eptv.ghtml</link>
                  <pubDate>Thu, 17 Dec 2026 20:00:00 -0000</pubDate>
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val items = fetcher.parseNewsRss(
            xml = g1Xml,
            defaultSource = "G1 São Carlos e Araraquara",
            isGoogleNews = false,
        )

        assertEquals(1, items.size)
        val item = items.first()
        assertEquals("Araraquara retoma castração gratuita de cães e gatos", item.title)
        assertTrue(item.summary.contains("Ação da prefeitura"))
        assertFalse(item.summary.contains("TEXTO_LONGO"))
        assertFalse(item.summary.contains('\uFFFC'))
        assertEquals("G1 São Carlos e Araraquara", item.source)
        assertTrue(item.publishedEpochMs > 0L)
    }

    @Test
    fun `parses google news rss strips source suffix drops link list and normalizes all caps`() {
        val googleXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0">
              <channel>
                <title>"Araraquara" - Google Notícias</title>
                <item>
                  <title>DAAE REALIZA CAPACITAÇÃO DE SERVIDORES EM ARARAQUARA - Daae Araraquara</title>
                  <link>https://news.google.com/rss/articles/abc</link>
                  <pubDate>Thu, 17 Dec 2026 16:00:00 GMT</pubDate>
                  <description><![CDATA[<a href="https://news.google.com/rss/articles/abc">DAAE REALIZA CAPACITAÇÃO</a>&nbsp;&nbsp;<font color="#6f6f6f">Daae Araraquara</font>]]></description>
                  <source url="https://daaeararaquara.com.br">Daae Araraquara</source>
                </item>
                <item>
                  <title>Escala 5x2 orienta empresas em Araraquara - G1</title>
                  <link>https://news.google.com/rss/articles/def</link>
                  <pubDate>Thu, 17 Dec 2026 15:00:00 GMT</pubDate>
                  <description><![CDATA[<ol><li><a href="https://news.google.com/1">Manchete 1</a></li></ol>]]></description>
                  <source url="https://g1.globo.com">G1</source>
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val items = fetcher.parseNewsRss(
            xml = googleXml,
            defaultSource = "Google Notícias",
            isGoogleNews = true,
        )

        assertEquals(2, items.size)
        assertEquals("DAAE realiza capacitação de servidores em araraquara", items[0].title)
        assertEquals("Daae Araraquara", items[0].source)
        assertEquals("", items[0].summary)

        assertEquals("Escala 5x2 orienta empresas em Araraquara", items[1].title)
        assertEquals("G1", items[1].source)
        assertEquals("", items[1].summary)
    }

    @Test
    fun `deduplicates similar headlines and prioritizes Araraquara`() {
        val items = listOf(
            NewsHeadlineItem(
                title = "Chuva forte alaga o centro de São Carlos hoje",
                summary = "Córrego transbordou durante a tarde.",
                source = "G1 São Carlos e Araraquara",
                link = "https://example.com/1",
                publishedEpochMs = 3000L,
            ),
            NewsHeadlineItem(
                title = "Araraquara retoma castração gratuita de cães e gatos",
                summary = "",
                source = "G1",
                link = "https://example.com/2",
                publishedEpochMs = 2500L,
            ),
            NewsHeadlineItem(
                title = "Araraquara retoma castração gratuita de cães e gatos",
                summary = "Programa atende moradores cadastrados.",
                source = "G1 São Carlos e Araraquara",
                link = "https://example.com/3",
                publishedEpochMs = 2000L,
            ),
        )

        val ranked = fetcher.selectAndRankHeadlines(items, topic = "Araraquara", maxItems = 5)

        assertEquals(2, ranked.size)
        assertTrue(ranked[0].title.contains("Araraquara"))
        assertEquals("Programa atende moradores cadastrados.", ranked[0].summary)
        assertTrue(ranked[1].title.contains("São Carlos"))
    }

    @Test
    fun `buildScript uses greeting transitions and readable description`() {
        val headlines = listOf(
            NewsHeadlineItem(
                title = "Araraquara anuncia nova feira cultural",
                summary = "Evento gratuito acontece no domingo na praça central.",
                source = "G1",
                link = "https://example.com/1",
                publishedEpochMs = 1_797_500_000_000L,
            ),
            NewsHeadlineItem(
                title = "Ferroviária estreia com vitória em casa",
                summary = "",
                source = "Google Notícias",
                link = "https://example.com/2",
                publishedEpochMs = 1_797_499_000_000L,
            ),
        )

        // 2026-12-17 09:30:00 UTC
        val morningUtcMs = 1_797_499_800_000L
        val script = fetcher.buildScript(
            topic = "Araraquara",
            headlines = headlines,
            nowMs = morningUtcMs,
            timeZone = TimeZone.getTimeZone("UTC"),
        )

        assertEquals("Araraquara", script.topic)
        assertEquals("Boletim Araraquara • 09:30", script.episodeTitle)
        assertTrue(script.spokenText.startsWith("Bom dia!"))
        assertTrue(script.spokenText.contains("Vamos ao primeiro destaque."))
        assertTrue(script.spokenText.contains("Segundo G1, Araraquara anuncia nova feira cultural."))
        assertTrue(script.spokenText.contains("E para fechar o boletim."))
        assertFalse(script.spokenText.contains("Segundo Google Notícias"))
        assertTrue(script.descriptionText.contains("1. Araraquara anuncia nova feira cultural (G1)"))
        assertTrue(script.descriptionText.contains("2. Ferroviária estreia com vitória em casa"))
    }

    @Test
    fun `buildFeedSources chooses verified feeds for presets and custom topics`() {
        val araraquara = fetcher.buildFeedSources("Araraquara", recentOnly = true)
        assertTrue(araraquara.any { it.url == LiveNewsBulletinFetcher.G1_SAO_CARLOS_ARARAQUARA_RSS })
        assertTrue(araraquara.any { it.isGoogleNews && it.url.contains("Araraquara") })

        val brasil = fetcher.buildFeedSources("Brasil", recentOnly = true)
        assertEquals(listOf(LiveNewsBulletinFetcher.GOOGLE_NEWS_TOP_BR_RSS), brasil.map { it.url })
        assertFalse(brasil.any { it.url.contains("/rss/g1/brasil/") })

        val custom = fetcher.buildFeedSources("Ribeirão Preto", recentOnly = true)
        assertEquals(1, custom.size)
        assertTrue(custom.first().isGoogleNews)
        assertTrue(custom.first().url.contains("hl=pt-BR"))
        assertTrue(custom.first().url.contains("ceid=BR%3Apt-419") || custom.first().url.contains("ceid=BR:pt-419"))
    }
}
