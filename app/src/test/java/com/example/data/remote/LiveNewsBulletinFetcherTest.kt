package com.example.data.remote

import okhttp3.OkHttpClient
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

    @Test
    fun `saved topics appear right next to Araraquara deduplicated and ordered by recency`() {
        var saved = emptyList<String>()
        saved = LiveNewsBulletinFetcher.recordSavedTopic(saved, "Matão")
        saved = LiveNewsBulletinFetcher.recordSavedTopic(saved, "Ribeirão Preto")
        saved = LiveNewsBulletinFetcher.recordSavedTopic(saved, "matao")
        saved = LiveNewsBulletinFetcher.recordSavedTopic(saved, "araraquara")
        saved = LiveNewsBulletinFetcher.recordSavedTopic(saved, "tecnologia")

        assertEquals(listOf("Tecnologia", "matao", "Ribeirão Preto"), saved)

        val suggestions = LiveNewsBulletinFetcher.buildSuggestedTopics(saved)
        assertEquals(
            listOf(
                "Araraquara",
                "Tecnologia",
                "matao",
                "Ribeirão Preto",
                "São Carlos e região",
                "Brasil",
                "Esportes",
            ),
            suggestions,
        )

        val afterRemove = LiveNewsBulletinFetcher.removeSavedTopic(saved, "Matão")
        assertEquals(listOf("Tecnologia", "Ribeirão Preto"), afterRemove)
        assertTrue(LiveNewsBulletinFetcher.isBuiltInTopic("araraquara"))
        assertTrue(LiveNewsBulletinFetcher.isBuiltInTopic("tecnologia"))
        assertFalse(LiveNewsBulletinFetcher.isBuiltInTopic("Ribeirão Preto"))
    }

    @Test
    fun `recordSavedTopic respects maximum saved capacity`() {
        var saved = emptyList<String>()
        for (i in 1..15) {
            saved = LiveNewsBulletinFetcher.recordSavedTopic(saved, "Cidade $i", maxSaved = 5)
        }
        assertEquals(listOf("Cidade 15", "Cidade 14", "Cidade 13", "Cidade 12", "Cidade 11"), saved)
    }

    @Test
    fun `parseWeatherQuery detects weather topics extracts city and ignores non weather idioms`() {
        val q1 = LiveNewsBulletinFetcher.parseWeatherQuery("araraquara tempo")
        assertNotNull(q1)
        assertEquals("Araraquara", q1!!.locationQuery)
        assertNull(q1.stateCode)
        assertFalse(q1.isCountryWide)

        val q2 = LiveNewsBulletinFetcher.parseWeatherQuery("Previsão do tempo em São Carlos - SC")
        assertNotNull(q2)
        assertEquals("São Carlos", q2!!.locationQuery)
        assertEquals("SC", q2.stateCode)

        val q3 = LiveNewsBulletinFetcher.parseWeatherQuery("vai chover no Rio de Janeiro hoje")
        assertNotNull(q3)
        assertEquals("Rio de Janeiro", q3!!.locationQuery)

        val q4 = LiveNewsBulletinFetcher.parseWeatherQuery("tempo")
        assertNotNull(q4)
        assertEquals("Araraquara", q4!!.locationQuery)

        val q5 = LiveNewsBulletinFetcher.parseWeatherQuery("calor e chuva no Brasil")
        assertNotNull(q5)
        assertEquals("Brasil", q5!!.locationQuery)
        assertTrue(q5.isCountryWide)

        val q6 = LiveNewsBulletinFetcher.parseWeatherQuery("tempo SP")
        assertNotNull(q6)
        assertEquals("São Paulo", q6!!.locationQuery)
        assertEquals("SP", q6.stateCode)

        val q7 = LiveNewsBulletinFetcher.parseWeatherQuery("saiba se vai fazer calor em araraquara hoje")
        assertNotNull(q7)
        assertEquals("Araraquara", q7!!.locationQuery)
        assertNull(q7.stateCode)

        val q8 = LiveNewsBulletinFetcher.parseWeatherQuery("Aracaju SE tempo")
        assertNotNull(q8)
        assertEquals("Aracaju", q8!!.locationQuery)
        assertEquals("SE", q8.stateCode)

        assertNull(LiveNewsBulletinFetcher.parseWeatherQuery("Araraquara"))
        assertNull(LiveNewsBulletinFetcher.parseWeatherQuery("Araraquara esportes"))
        assertNull(LiveNewsBulletinFetcher.parseWeatherQuery("notícias em tempo real"))
        assertNull(LiveNewsBulletinFetcher.parseWeatherQuery("escola tempo integral Araraquara"))
        assertNull(LiveNewsBulletinFetcher.parseWeatherQuery("Ferroviária segundo tempo"))
        assertNull(LiveNewsBulletinFetcher.parseWeatherQuery("previsão do dólar"))
    }

    @Test
    fun `pickBestWeatherLocation prefers matching state or highest population`() {
        val geoJson = JSONObject(
            """
            {
              "results": [
                {"name": "São Carlos", "admin1": "Santa Catarina", "country_code": "BR", "latitude": -27.07, "longitude": -53.00, "population": 10282},
                {"name": "São Carlos", "admin1": "São Paulo", "country_code": "BR", "latitude": -22.01, "longitude": -47.89, "population": 266427}
              ]
            }
            """.trimIndent(),
        )
        val defaultPick = fetcher.pickBestWeatherLocation(geoJson, "São Carlos", preferredAdmin = null)
        assertEquals("São Paulo", defaultPick?.admin1)

        val scPick = fetcher.pickBestWeatherLocation(geoJson, "São Carlos", preferredAdmin = "Santa Catarina")
        assertEquals("Santa Catarina", scPick?.admin1)
    }

    @Test
    fun `parseWeatherForecastJson and buildWeatherScript go straight to temperature heat and rain`() {
        val location = WeatherLocation(
            name = "Araraquara",
            admin1 = "São Paulo",
            countryCode = "BR",
            latitude = -21.7944,
            longitude = -48.1756,
        )
        val json = """
            {
              "timezone": "America/Sao_Paulo",
              "current": {
                "time": "2026-12-17T19:15",
                "temperature_2m": 23.0,
                "apparent_temperature": 27.3,
                "relative_humidity_2m": 95,
                "precipitation": 0.0,
                "weather_code": 3,
                "wind_speed_10m": 5.2
              },
              "hourly": {
                "time": ["2026-12-17T18:00", "2026-12-17T19:00", "2026-12-17T20:00", "2026-12-17T21:00"],
                "precipitation_probability": [98, 85, 62, 41]
              },
              "daily": {
                "time": ["2026-12-17", "2026-12-18", "2026-12-19"],
                "weather_code": [95, 96, 2],
                "temperature_2m_max": [29.0, 27.9, 31.2],
                "temperature_2m_min": [20.7, 20.7, 20.0],
                "precipitation_sum": [12.4, 17.5, 0.2],
                "precipitation_probability_max": [100, 99, 15]
              }
            }
        """.trimIndent()

        val forecast = fetcher.parseWeatherForecastJson(json, location)
        // 2026-12-17 19:15:00 -03:00 (22:15:00 UTC)
        val script = fetcher.buildWeatherScript(
            forecast = forecast,
            length = BulletinLength.STANDARD,
            nowMs = 1_797_545_700_000L,
            timeZone = TimeZone.getTimeZone("America/Sao_Paulo"),
        )

        assertEquals("Araraquara", script.topic)
        assertEquals("Tempo Araraquara • 19:15", script.episodeTitle)
        assertTrue(script.spokenText.startsWith("Boa noite! Previsão do tempo em Araraquara, atualizada às 19 e 15."))
        assertTrue(script.spokenText.contains("Agora faz 23 graus, com sensação térmica de 27 graus e céu nublado."))
        assertTrue(script.spokenText.contains("95 por cento"))
        assertTrue(script.spokenText.contains("mínima é de 21 graus e a máxima chega a 29 graus"))
        assertTrue(script.spokenText.contains("chance de chuva chega a 85 por cento"))
        assertTrue(script.spokenText.contains("12 milímetros"))
        assertTrue(script.spokenText.contains("Amanhã, sexta-feira"))
        assertTrue(script.spokenText.contains("No sábado"))
        assertFalse(script.spokenText.contains("principais notícias"))
        assertFalse(script.spokenText.contains("°C"))
        assertTrue(script.descriptionText.contains("Open-Meteo"))
        assertTrue(script.descriptionText.contains("23°C"))
    }

    @Test
    fun `filterWeatherHeadlines rejects unrelated news clickbait and stale items`() {
        val nowMs = 1_797_534_900_000L
        val items = listOf(
            NewsHeadlineItem(
                title = "Prefeitura não tem previsão para implantação da hora-aula em Araraquara",
                summary = "Projeto segue sem data definida.",
                source = "Câmara Municipal de Araraquara",
                link = "https://example.com/1",
                publishedEpochMs = nowMs - 3_600_000L,
            ),
            NewsHeadlineItem(
                title = "Ferroviária empata no segundo tempo na Fonte em Araraquara",
                summary = "",
                source = "RCIA",
                link = "https://example.com/2",
                publishedEpochMs = nowMs - 2_000_000L,
            ),
            NewsHeadlineItem(
                title = "Previsão do tempo em Araraquara hoje: veja como fica o clima nesta quinta-feira",
                summary = "",
                source = "Terra",
                link = "https://example.com/3",
                publishedEpochMs = nowMs - 1_000_000L,
            ),
            NewsHeadlineItem(
                title = "Defesa Civil emite alerta de chuva forte e ventania para Araraquara",
                summary = "Acumulado pode ultrapassar 30 mm.",
                source = "G1",
                link = "https://example.com/4",
                publishedEpochMs = nowMs - 5_000_000L,
            ),
            NewsHeadlineItem(
                title = "Alerta de temporal em Araraquara",
                summary = "",
                source = "G1",
                link = "https://example.com/5",
                publishedEpochMs = nowMs - 96L * 3_600_000L,
            ),
        )

        val alerts = fetcher.filterWeatherHeadlines(
            items = items,
            locationName = "Araraquara",
            stateName = "São Paulo",
            alertsOnly = true,
            nowMs = nowMs,
            maxAgeHours = 36L,
            maxItems = 3,
        )
        assertEquals(1, alerts.size)
        assertTrue(alerts.first().title.contains("Defesa Civil"))

        val fallback = fetcher.filterWeatherHeadlines(
            items = items,
            locationName = "Araraquara",
            alertsOnly = false,
            nowMs = nowMs,
            maxAgeHours = 48L,
            maxItems = 3,
        )
        assertEquals(2, fallback.size)
        assertTrue(fallback.first().title.contains("Defesa Civil"))
        assertFalse(fallback.any { it.title.contains("hora-aula") || it.title.contains("Ferroviária") })
    }

    @Test
    fun `compound local topic does not dump unfiltered general G1 feed and filters headlines`() {
        val weatherSources = fetcher.buildFeedSources("araraquara tempo", recentOnly = true)
        assertFalse(weatherSources.any { it.url == LiveNewsBulletinFetcher.G1_SAO_CARLOS_ARARAQUARA_RSS })

        val qualifiedSources = fetcher.buildFeedSources("Araraquara trânsito", recentOnly = true)
        val g1Source = qualifiedSources.firstOrNull { it.url == LiveNewsBulletinFetcher.G1_SAO_CARLOS_ARARAQUARA_RSS }
        assertNotNull(g1Source)
        assertEquals(listOf("transito"), g1Source!!.qualifierKeywords)

        val mixed = listOf(
            NewsHeadlineItem("Acidente interdita trânsito em avenida de Araraquara", "", "G1", "https://e/1", 1000L),
            NewsHeadlineItem("Prefeitura abre vagas de estágio em Araraquara", "", "G1", "https://e/2", 5000L),
            NewsHeadlineItem("Nova feira cultural chega a Araraquara", "", "G1", "https://e/3", 4000L),
        )
        val selected = fetcher.selectAndRankHeadlines(mixed, topic = "Araraquara trânsito", maxItems = 5)
        assertEquals(1, selected.size)
        assertTrue(selected.first().title.contains("trânsito"))
    }
}
