package com.github.nanaki_93.storage

private const val COMPANION_KEY = "hiragame:kontrol-site"
private val sitePattern = Regex("""https://([a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.web\.app)/?""")

/** Only a manually chosen Hosting origin. Do not retain paths, identity parameters or tokens. */
internal fun companionOrigin(input: String): String? {
    val host = sitePattern.matchEntire(input.trim())?.groupValues?.get(1) ?: return null
    if (host == "hiragame-f25ba.web.app") return null
    return "https://$host/"
}

/** This device preference is intentionally outside exported progress. */
internal class CompanionSite(private val platform: BrowserStoragePlatform = WindowStoragePlatform) {
    fun read(): String? = runCatching {
        platform.acquire().getItem(COMPANION_KEY)?.let(::companionOrigin)
    }.getOrNull()

    fun save(origin: String?): Boolean {
        val value = if (origin == null) "" else companionOrigin(origin) ?: return false
        return runCatching { platform.acquire().setItem(COMPANION_KEY, value) }.isSuccess
    }
}
