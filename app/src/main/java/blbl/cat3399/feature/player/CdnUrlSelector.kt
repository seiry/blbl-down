package blbl.cat3399.feature.player

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private const val RESOURCE_PROXY_HOST = "proxy-tf-all-ws.bilivideo.com"
private const val MCDN_LABEL = "mcdn"

// 这些B站域名会 302 到第三方 PCDN（*.yirujs.com）。
private val PCDN_REDIRECT_HOSTS = setOf("upos-sz-mirrorhw.bilivideo.com", "upos-sz-estghw.bilivideo.com")
private val MIRROR_HOSTS = listOf("upos-sz-mirrorcos.bilivideo.com", "upos-sz-mirrorali.bilivideo.com")
private val REGULAR_HOST_SUFFIXES = listOf(".bilivideo.com", ".bilivideo.cn", ".bilivideo.net", ".akamaized.net")
private val RESOURCE_PATH = Regex("^/v\\d+/resource/.*")

private enum class CdnKind { REGULAR, MCDN, OTHER_PCDN }

internal fun selectCdnUrls(
    urls: List<String>,
    preferMcdn: Boolean,
    blockPcdn: Boolean,
): List<String> {
    val issued = urls.map { it.trim() }.filter { it.isNotBlank() }.distinct()
    val issuedByKind = issued.groupBy(::cdnKindOf)
    val mcdn = issuedByKind[CdnKind.MCDN].orEmpty()
    val pcdn = issued - issuedByKind[CdnKind.REGULAR].orEmpty().toSet()
    val regular = (issuedByKind[CdnKind.REGULAR].orEmpty() + mirrorUrlsOf(pcdn) + proxyUrlsOf(pcdn)).distinct()
    return when {
        blockPcdn -> regular.ifEmpty { pcdn }
        preferMcdn -> (mcdn + regular + pcdn).distinct()
        else -> regular + pcdn
    }
}

internal fun cdnUrlDeadlineEpochSec(url: String): Long? {
    val parsed = url.trim().toHttpUrlOrNull() ?: return null
    val signed = if (parsed.host == RESOURCE_PROXY_HOST) parsed.proxiedUrl() ?: parsed else parsed
    return (signed.queryParameter("deadline") ?: signed.queryParameter("expires"))?.toLongOrNull()
}

private fun HttpUrl.proxiedUrl(): HttpUrl? = queryParameter("url")?.toHttpUrlOrNull()

private fun cdnKindOf(url: String): CdnKind {
    val host = url.toHttpUrlOrNull()?.host ?: return CdnKind.OTHER_PCDN
    return when {
        REGULAR_HOST_SUFFIXES.none(host::endsWith) || host in PCDN_REDIRECT_HOSTS -> CdnKind.OTHER_PCDN
        MCDN_LABEL in host.split('.') -> CdnKind.MCDN
        else -> CdnKind.REGULAR
    }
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
