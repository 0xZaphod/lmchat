package dev.lmchat.data.remote

import kotlinx.coroutines.runBlocking
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.net.InetAddress

class SearchClientTest {

    private val ddgHtml = """
        <html><body>
        <div class="result results_links">
          <h2><a class="result__a" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.com%2Fpage%3Fa%3D1&amp;rut=xyz">Example Page</a></h2>
          <a class="result__snippet">First   snippet &amp; text.</a>
        </div>
        <div class="result results_links result--ad">
          <a class="result__a" href="https://ads.example.com">Ad</a>
          <a class="result__snippet">Buy things.</a>
        </div>
        <div class="result results_links">
          <a class="result__a" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.com%2Fpage%3Fa%3D1">Duplicate</a>
        </div>
        <div class="result">
          <a class="result__a" href="https://news.example.org/story">News title</a>
          <a class="result__snippet">Second snippet.</a>
        </div>
        </body></html>
    """.trimIndent()

    @Test fun parsesResultsDecodesRedirectsAndDedupes() {
        val results = parseDuckDuckGoResults(ddgHtml, 8)
        assertEquals(2, results.size)
        assertEquals("Example Page", results[0].title)
        assertEquals("https://example.com/page?a=1", results[0].url)
        assertEquals("First snippet & text.", results[0].snippet)
        assertEquals("https://news.example.org/story", results[1].url)
        assertEquals("Second snippet.", results[1].snippet)
        assertEquals(1, parseDuckDuckGoResults(ddgHtml, 1).size)
    }

    @Test fun searchPostsQueryAndReturnsParsedResults() = runBlocking {
        MockWebServer().use { mock ->
            mock.enqueue(MockResponse().setBody(ddgHtml))
            mock.start()
            val client = SearchClient(
                testClient(),
                ddgHtmlUrl = mock.url("/html").toString(),
            )
            val results = client.search("kotlin coroutines", 8)
            assertEquals(2, results.size)
            val request = mock.takeRequest()
            assertEquals("POST", request.method)
            assertEquals("/html", request.path)
            val body = request.body.readUtf8()
            assertTrue(body, body.contains("q=kotlin") && body.contains("coroutines"))
        }
    }

    @Test fun searchReportsHttpAndEmptyResultErrors() = runBlocking {
        MockWebServer().use { mock ->
            mock.enqueue(MockResponse().setResponseCode(429))
            mock.enqueue(MockResponse().setBody("<html><body>No results</body></html>"))
            mock.start()
            val client = SearchClient(
                testClient(),
                ddgHtmlUrl = mock.url("/html").toString(),
            )
            val httpError = runCatching { client.search("x") }.exceptionOrNull()
            assertTrue(httpError is IOException)
            assertTrue(httpError!!.message!!.contains("HTTP 429"))
            val emptyError = runCatching { client.search("x") }.exceptionOrNull()
            assertTrue(emptyError is IOException)
            assertTrue(emptyError!!.message!!.contains("No search results"))
        }
    }

    private fun testClient(): OkHttpClient = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .dns(object : Dns {
            override fun lookup(hostname: String): List<InetAddress> =
                listOf(InetAddress.getByName("127.0.0.1"))
        })
        .build()

    private fun publicResolver(host: String): List<InetAddress> =
        if (host == "public.test") listOf(InetAddress.getByName("93.184.216.34"))
        else InetAddress.getAllByName(host).toList()

    @Test fun fetchReadsHtmlAsTextAndStripsScripts() = runBlocking {
        MockWebServer().use { mock ->
            mock.enqueue(
                MockResponse()
                    .setHeader("Content-Type", "text/html; charset=utf-8")
                    .setBody("<html><body><h1>Title</h1><script>evil()</script><p>Readable body.</p></body></html>"),
            )
            mock.start()
            val client = SearchClient(testClient(), resolver = ::publicResolver)
            val url = mock.url("/page").newBuilder().host("public.test").build().toString()
            val text = client.fetch(url)
            assertEquals("Title Readable body.", text)
            assertFalse(text.contains("evil"))
        }
    }

    @Test fun fetchCapsLargeTextPlainBody() = runBlocking {
        MockWebServer().use { mock ->
            mock.enqueue(
                MockResponse()
                    .setHeader("Content-Type", "text/plain")
                    .setBody("a".repeat(SearchClient.MAX_PAGE_CHARS + 5000)),
            )
            mock.start()
            val client = SearchClient(testClient(), resolver = ::publicResolver)
            val url = mock.url("/big").newBuilder().host("public.test").build().toString()
            assertEquals(SearchClient.MAX_PAGE_CHARS, client.fetch(url).length)
        }
    }

    @Test fun fetchRejectsPrivateHostsAndUnsupportedContent() = runBlocking {
        MockWebServer().use { mock ->
            mock.enqueue(
                MockResponse().setHeader("Content-Type", "image/png").setBody("png"),
            )
            mock.start()
            val client = SearchClient(testClient(), resolver = ::publicResolver)
            val local = mock.url("/secret").toString()
            val privateError = runCatching { client.fetch(local) }.exceptionOrNull()
            assertTrue(privateError is IOException)
            assertTrue(privateError!!.message!!.contains("private or local"))

            val badScheme = runCatching { client.fetch("file:///etc/passwd") }.exceptionOrNull()
            assertTrue(badScheme is IOException)

            val credentials = runCatching {
                client.fetch("http://user:pass@public.test:${mock.port}/page")
            }.exceptionOrNull()
            assertTrue(credentials is IOException)
            assertTrue(credentials!!.message!!.contains("credentials"))

            val imageUrl = mock.url("/image").newBuilder().host("public.test").build().toString()
            val typeError = runCatching { client.fetch(imageUrl) }.exceptionOrNull()
            assertTrue(typeError is IOException)
            assertTrue(typeError!!.message!!.contains("Unsupported content type"))
        }
    }

    @Test fun fetchRevalidatesRedirectTarget() = runBlocking {
        MockWebServer().use { mock ->
            mock.start()
            mock.enqueue(
                MockResponse()
                    .setResponseCode(302)
                    .setHeader("Location", mock.url("/secret").toString()),
            )
            val client = SearchClient(testClient(), resolver = ::publicResolver)
            val url = mock.url("/start").newBuilder().host("public.test").build().toString()
            val error = runCatching { client.fetch(url) }.exceptionOrNull()
            assertTrue(error is IOException)
            assertTrue(error!!.message!!.contains("private or local"))
            assertEquals(1, mock.requestCount)
        }
    }

    @Test fun publicAddressCheckBlocksLocalRanges() {
        assertTrue(isPublicAddress(InetAddress.getByName("93.184.216.34")))
        for (address in listOf(
            "127.0.0.1", "10.0.0.1", "172.16.5.4", "192.168.1.10", "169.254.1.1",
            "100.64.0.1", "0.0.0.0", "224.0.0.1", "::1", "fc00::1", "fe80::1",
            "::127.0.0.1", "::10.0.0.1", "::ffff:127.0.0.1", "::ffff:192.168.1.1",
        )) {
            assertFalse(address, isPublicAddress(InetAddress.getByName(address)))
        }
    }

    @Test fun webToolExecutesSearchAndFormatsErrors() = runBlocking {
        MockWebServer().use { mock ->
            mock.enqueue(MockResponse().setBody(ddgHtml))
            mock.start()
            val client = SearchClient(
                testClient(),
                ddgHtmlUrl = mock.url("/html").toString(),
            )
            val result = WebTools.execute(
                ToolCall(id = "c1", name = WebTools.TOOL_SEARCH, arguments = """{"query":"example"}"""),
                client,
            )
            assertTrue(result.contains("Example Page"))
            assertTrue(result.contains("https://example.com/page?a=1"))

            val missing = WebTools.execute(
                ToolCall(id = "c2", name = WebTools.TOOL_SEARCH, arguments = "{}"),
                client,
            )
            assertTrue(missing.startsWith("Tool error"))

            val unknown = WebTools.execute(
                ToolCall(id = "c3", name = "nope", arguments = "{}"),
                client,
            )
            assertTrue(unknown.startsWith("Tool error"))

            val fetchBlocked = WebTools.execute(
                ToolCall(
                    id = "c4",
                    name = WebTools.TOOL_FETCH,
                    arguments = """{"url":"http://127.0.0.1:${mock.port}/x"}""",
                ),
                client,
            )
            assertTrue(fetchBlocked.startsWith("Tool error"))
        }
    }

    @Test fun toolResultFormattersRespectCaps() {
        val results = List(20) { index ->
            SearchResult("Title $index", "https://example.com/$index", "s".repeat(SearchClient.MAX_SNIPPET_CHARS))
        }
        val formatted = SearchClient.formatResults("q", results)
        assertTrue(formatted.length <= SearchClient.MAX_SEARCH_OUTPUT_CHARS)
        assertTrue(formatted.contains("truncated"))
    }
}
