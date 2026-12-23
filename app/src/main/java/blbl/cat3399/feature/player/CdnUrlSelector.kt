package blbl.cat3399.feature.player

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private const val RESOURCE_PROXY_HOST = "proxy-tf-all-ws.bilivideo.com"
private const val MCDN_LABEL = "mcdn"

// upos-sz-mirrorhw 会 302 到第三方 PCDN（*.yirujs.com），不能作为替换目标。
private val MIRROR_HOSTS = listOf("upos-sz-mirrorcos.bilivideo.com", "upos-sz-mirrorali.bilivideo.com")
private val REGULAR_HOST_SUFFIXES = listOf(".bilivideo.com", ".bilivideo.cn", ".bilivideo.net", ".akamaized.net")
private val RESOURCE_PATH = Regex("^/v\\d+/resource/.*")

internal fun selectCdnUrls(
    urls: List<String>,
    preferPcdn: Boolean,
    blockPcdn: Boolean,
): List<String> {
    val issued = urls.map { it.trim() }.filter { it.isNotBlank() }.distinct()
    val (issuedRegular, pcdn) = issued.partition(::isRegularServer)
    val regular = (issuedRegular + mirrorUrlsOf(pcdn) + proxyUrlsOf(pcdn)).distinct()
    return when {
        blockPcdn -> regular.ifEmpty { pcdn }
        preferPcdn -> pcdn + regular
        else -> regular + pcdn
    }
}

internal fun cdnUrlDeadlineEpochSec(url: String): Long? {
    val parsed = url.trim().toHttpUrlOrNull() ?: return null
    val signed = if (parsed.host == RESOURCE_PROXY_HOST) parsed.proxiedUrl() ?: parsed else parsed
    return (signed.queryParameter("deadline") ?: signed.queryParameter("expires"))?.toLongOrNull()
}

private fun HttpUrl.proxiedUrl(): HttpUrl? = queryParameter("url")?.toHttpUrlOrNull()

private fun isRegularServer(url: String): Boolean {
    val host = url.toHttpUrlOrNull()?.host ?: return false
    return REGULAR_HOST_SUFFIXES.any(host::endsWith) && MCDN_LABEL !in host.split('.')
}

private fun mirrorUrlsOf(pcdnUrls: List<String>): List<String> {
    val signedUrls = pcdnUrls.mapNotNull { it.toHttpUrlOrNull() }.filter { it.encodedPath.startsWith("/upgcxcode/") }
    return MIRROR_HOSTS.flatMap { mirror ->
        signedUrls.map { it.newBuilder().scheme("https").host(mirror).port(443).build().toString() }
    }
}

private fun proxyUrlsOf(pcdnUrls: List<String>): List<String> =
    pcdnUrls
        .filter { url -> url.toHttpUrlOrNull()?.encodedPath?.matches(RESOURCE_PATH) == true }
        .map { url ->
            HttpUrl.Builder()
                .scheme("https")
                .host(RESOURCE_PROXY_HOST)
                .addPathSegment("")
                .addQueryParameter("url", url)
                .build()
                .toString()
        }
