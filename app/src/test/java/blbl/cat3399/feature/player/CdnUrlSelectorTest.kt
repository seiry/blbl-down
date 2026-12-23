package blbl.cat3399.feature.player

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CdnUrlSelectorTest {
    private val query = "e=ig8euxZM2rNcNbdlhoNvNC8BqJIzNbfq9rVEuxTEnE8L5F6VnEsSTx0vkX8fqJeYTj_lta53NCM=&deadline=1798036000&os=mcdn&upsig=abc%2Bdef&uparams=e,os,deadline"
    private val regular = "https://upos-sz-estgoss.bilivideo.com/upgcxcode/85/01/1/1-1-100050.m4s?$query"
    private val edge = "https://td3a795n.edge.mountaintoys.cn:4483/upgcxcode/85/01/1/1-1-100050.m4s?$query"
    private val edgeResource = "https://xy1x2x3x4xy.edge.mountaintoys.cn:8082/v1/resource/1-1-100050.m4s?$query"
    private val mcdn = "https://xy222x219x139x125xy.mcdn.bilivideo.cn:8082/v1/resource/1-1-100050.m4s?$query"

    private fun select(vararg urls: String, preferMcdn: Boolean = false, blockPcdn: Boolean = false) =
        selectCdnUrls(urls.toList(), preferMcdn = preferMcdn, blockPcdn = blockPcdn)

    private fun hosts(urls: List<String>) = urls.map { it.toHttpUrl().host }

    @Test
    fun pcdn_only_track_should_start_with_regular_servers_and_keep_pcdn_last() {
        assertEquals(
            listOf(
                "upos-sz-mirrorcos.bilivideo.com",
                "upos-sz-mirrorali.bilivideo.com",
                "proxy-tf-all-ws.bilivideo.com",
                "xy222x219x139x125xy.mcdn.bilivideo.cn",
                "td3a795n.edge.mountaintoys.cn",
            ),
            hosts(select(mcdn, edge)),
        )
    }

    @Test
    fun host_swap_should_drop_port_and_keep_signed_path_and_query_untouched() {
        assertEquals(
            "https://upos-sz-mirrorcos.bilivideo.com/upgcxcode/85/01/1/1-1-100050.m4s?$query",
            select(edge).first(),
        )
    }

    @Test
    fun resource_path_should_go_through_proxy_whatever_the_host_is() {
        for (url in listOf(mcdn, edgeResource)) {
            val first = select(url).first().toHttpUrl()
            assertEquals("proxy-tf-all-ws.bilivideo.com", first.host)
            assertEquals(url, first.queryParameter("url"))
        }
    }

    @Test
    fun issued_regular_url_should_come_before_derived_ones() {
        val selected = select(mcdn, edge, regular)
        assertEquals(regular, selected.first())
        assertEquals(listOf(mcdn, edge), selected.takeLast(2))
    }

    @Test
    fun regional_and_akamai_servers_should_count_as_regular() {
        val regional = "https://cn-sccd-ct-02-20.bilivideo.com/upgcxcode/1/1.m4s?$query"
        val akamai = "https://upos-hz-mirrorakam.akamaized.net/upgcxcode/1/1.m4s?$query"
        assertEquals(listOf(regional, akamai), select(regional, akamai, blockPcdn = true))
    }

    @Test
    fun lookalike_host_and_bare_ip_should_not_count_as_regular() {
        val lookalike = "https://upos-sz-mirrorcos.bilivideo.com.example.com/upgcxcode/1/1.m4s?$query"
        val bareIp = "http://1.2.3.4:8082/upgcxcode/1/1.m4s?$query"
        for (url in listOf(lookalike, bareIp)) {
            assertFalse(url in select(url, blockPcdn = true))
            assertEquals(url, select(url).last())
        }
    }

    @Test
    fun preferring_mcdn_should_put_it_first_but_keep_regular_fallback() {
        val selected = select(regular, mcdn, preferMcdn = true)
        assertEquals(mcdn, selected.first())
        assertTrue(regular in selected)
    }

    @Test
    fun preferring_mcdn_should_not_promote_other_pcdn_above_regular() {
        val selected = select(regular, edge, preferMcdn = true)
        assertEquals(regular, selected.first())
        assertEquals(edge, selected.last())
    }

    @Test
    fun issued_server_that_redirects_to_pcdn_should_be_replaced() {
        val redirecting = "https://upos-sz-mirrorhw.bilivideo.com/upgcxcode/85/01/1/1-1-100050.m4s?$query"
        assertEquals("upos-sz-mirrorcos.bilivideo.com", hosts(select(redirecting)).first())
        assertFalse(redirecting in select(redirecting, blockPcdn = true))
    }

    @Test
    fun blocking_pcdn_should_override_preference_and_remove_every_pcdn_url() {
        val selected = select(mcdn, edge, edgeResource, preferMcdn = true, blockPcdn = true)
        assertTrue(selected.isNotEmpty())
        assertTrue(hosts(selected).all { it.endsWith(".bilivideo.com") && !it.contains("mcdn") })
    }

    @Test
    fun url_that_cannot_be_converted_should_survive_blocking_when_it_is_the_only_one() {
        val unknown = "https://cdn.example.com/other/1.m4s"
        assertEquals(listOf(unknown), select(unknown, blockPcdn = true))
    }

    @Test
    fun blank_duplicate_and_malformed_urls_should_not_break_selection() {
        assertEquals(emptyList<String>(), select("", "  "))
        assertEquals(1, select(regular, " $regular ").size)
        assertEquals(regular, select("not a url", regular).first())
    }

    @Test
    fun deadline_should_be_readable_from_direct_and_proxied_urls() {
        assertEquals(1798036000L, cdnUrlDeadlineEpochSec(edge))
        assertEquals(1798036000L, cdnUrlDeadlineEpochSec(select(mcdn).first()))
        assertEquals(null, cdnUrlDeadlineEpochSec("https://cdn.example.com/1.m4s"))
    }
}
