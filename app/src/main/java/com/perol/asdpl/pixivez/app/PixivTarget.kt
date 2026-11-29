package com.perol.asdpl.pixivez.app

import android.content.Context
import android.content.Intent
import com.perol.asdpl.pixivez.feature.illust.PictureActivity
import com.perol.asdpl.pixivez.feature.novel.NovelActivity
import com.perol.asdpl.pixivez.feature.user.UserMActivity
import com.perol.asdpl.pixivez.feature.web.WebViewActivity
import java.net.URI
import java.net.URISyntaxException
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

internal sealed interface PixivLink {
    data object InvalidId : PixivLink
}

internal sealed interface PixivTarget : PixivLink {
    data class Work(
        val id: Int,
    ) : PixivTarget

    data class Artist(
        val id: Int,
    ) : PixivTarget

    data class Novel(
        val id: Int,
    ) : PixivTarget

    data class Profile(
        val url: String,
    ) : PixivTarget
}

internal fun parsePixivTarget(text: String): PixivTarget? = parsePixivLink(text) as? PixivTarget

internal fun parsePixivLink(text: String): PixivLink? {
    val input = text.trim()
    val address = if (barePixivHost.containsMatchIn(input)) "https://$input" else input
    val uri =
        try {
            URI(address)
        } catch (_: URISyntaxException) {
            return null
        }
    val host = uri.host?.lowercase() ?: return null
    val path =
        uri.rawPath.orEmpty().split('/').filter(String::isNotEmpty).map {
            decode(it.replace("+", "%2B"))
        }

    when (uri.scheme?.lowercase()) {
        "pixiv" ->
            return when (host) {
                "users" -> target(path.firstOrNull(), PixivTarget::Artist)
                "illusts" -> target(path.firstOrNull(), PixivTarget::Work)
                "novels" -> target(path.firstOrNull(), PixivTarget::Novel)
                else -> null
            }

        "http", "https" -> Unit
        else -> return null
    }
    if (host == "pixiv.me") return PixivTarget.Profile(address)
    val fanbox = host == "fanbox.cc" || host.endsWith(".fanbox.cc")
    if (!fanbox && host != "pixiv.net" && !host.endsWith(".pixiv.net")) return null

    val artworkIndex = path.indexOf("artworks")
    if (artworkIndex >= 0) return target(path.getOrNull(artworkIndex + 1), PixivTarget::Work)
    if (path.size in 2..3) {
        when (path[path.lastIndex - 1]) {
            "users", "u" -> return target(path.last(), PixivTarget::Artist)
            "i" -> return target(path.last(), PixivTarget::Work)
        }
    }
    if (path.takeLast(2) == listOf("novel", "show.php")) {
        return target(queryParameter(uri.rawQuery, "id"), PixivTarget::Novel)
    }
    queryParameter(uri.rawQuery, "illust_id")?.let { return target(it, PixivTarget::Work) }
    queryParameter(uri.rawQuery, "id")?.let { return target(it, PixivTarget::Artist) }

    val creatorIndex = path.indexOf("creator")
    if (creatorIndex >= 0 && (fanbox || path.getOrNull(creatorIndex - 1) == "fanbox")) {
        return target(path.getOrNull(creatorIndex + 1), PixivTarget::Artist)
    }
    return null
}

private val barePixivHost = Regex("""^(?:[a-z0-9-]+\.)*(?:pixiv\.net|pixiv\.me|fanbox\.cc)(?=[:/?#]|$)""", RegexOption.IGNORE_CASE)

private fun target(
    value: String?,
    build: (Int) -> PixivTarget,
): PixivLink = value?.toIntOrNull()?.takeIf { it > 0 }?.let(build) ?: PixivLink.InvalidId

internal fun PixivTarget.open(context: Context) {
    when (this) {
        is PixivTarget.Work -> PictureActivity.start(context, id)
        is PixivTarget.Artist -> UserMActivity.start(context, id)
        is PixivTarget.Novel -> NovelActivity.start(context, id)
        is PixivTarget.Profile ->
            context.startActivity(
                Intent(context, WebViewActivity::class.java)
                    .setAction("view.pixiv.me")
                    .putExtra("url", url),
            )
    }
}

private fun decode(value: String): String = URLDecoder.decode(value, StandardCharsets.UTF_8.name())

private fun queryParameter(
    query: String?,
    name: String,
): String? =
    query
        ?.split('&')
        ?.firstNotNullOfOrNull { field ->
            val separator = field.indexOf('=')
            if (separator < 0) return@firstNotNullOfOrNull null
            val key = decode(field.substring(0, separator))
            if (key == name) decode(field.substring(separator + 1)) else null
        }
