package com.perol.asdpl.pixivez.feature.novel

import java.net.URI
import java.net.URISyntaxException

// ============================================================
// 正文标记解析:纯 Kotlin、零 Android 依赖,JVM 单测直跑。
// 管线:chunkNovel 切块(页界/图片/长页)→ Text 块 bind 时 tokenize
// ============================================================

// 单块字符上限:单个 TextView 的 StaticLayout 测量在主线程,块太大长文必卡
private const val CHUNK_LIMIT = 3000

// page 为 [newpage] 页号(0 起),[jump:N] 目标 = 首个 page==N-1 的块
sealed class NovelChunk {
    abstract val page: Int

    data class Text(
        override val page: Int,
        val text: String,
    ) : NovelChunk()

    // illustId 非空 = [pixivimage:](可点跳插画);url 空 = 未解析,UI 给占位
    data class Image(
        override val page: Int,
        val url: String?,
        val illustId: Int?,
    ) : NovelChunk()
}

private val IMAGE_MARK = Regex("""\[pixivimage:(\d+)(?:-\d+)?\]|\[uploadedimage:(\d+)\]""")

fun chunkNovel(
    raw: String,
    resolvePixiv: (Int) -> String? = { null },
    resolveUploaded: (String) -> String? = { null },
): List<NovelChunk> {
    val chunks = mutableListOf<NovelChunk>()
    raw.split("[newpage]").forEachIndexed { page, body ->
        var last = 0
        for (m in IMAGE_MARK.findAll(body)) {
            val pixivId =
                m.groups[1]
                    ?.value
                    ?.toIntOrNull()
                    ?.takeIf { it > 0 }
            val uploadedId = m.groups[2]?.value
            if (pixivId == null && uploadedId == null) continue
            addTextChunks(chunks, page, body.substring(last, m.range.first))
            chunks +=
                if (pixivId != null) {
                    NovelChunk.Image(page, resolvePixiv(pixivId), pixivId)
                } else {
                    NovelChunk.Image(page, resolveUploaded(requireNotNull(uploadedId)), null)
                }
            last = m.range.last + 1
        }
        addTextChunks(chunks, page, body.substring(last))
    }
    return chunks
}

// 文本段过滤空白后按 CHUNK_LIMIT 切段落,页号透传
private fun addTextChunks(
    out: MutableList<NovelChunk>,
    page: Int,
    text: String,
) {
    val t = text.trim()
    if (t.isBlank()) return
    val parts = if (t.length <= CHUNK_LIMIT) listOf(t) else splitByParagraph(t)
    parts.filter { it.isNotBlank() }.forEach { out += NovelChunk.Text(page, it) }
}

private fun splitByParagraph(page: String): List<String> {
    val chunks = mutableListOf<String>()
    val sb = StringBuilder()
    for (line in page.lineSequence()) {
        if (sb.isNotEmpty() && sb.length + line.length > CHUNK_LIMIT) {
            chunks += sb.toString().trim()
            sb.clear()
        }
        sb.appendLine(line)
    }
    if (sb.isNotBlank()) chunks += sb.toString().trim()
    return chunks
}

// Text 块 bind 时的行内标记;Ruby 显示为 base(rt),Jump* 转 ClickableSpan
sealed class NovelToken {
    data class Plain(
        val text: String,
    ) : NovelToken()

    data class Chapter(
        val title: String,
    ) : NovelToken()

    data class Ruby(
        val base: String,
        val rt: String,
    ) : NovelToken()

    data class JumpUri(
        val title: String,
        val url: String,
    ) : NovelToken()

    data class ArtworkLink(
        val title: String,
        val id: Int,
    ) : NovelToken()

    data class JumpPage(
        val page: Int,
    ) : NovelToken()
}

/**
 * Text appended for a chapter heading and the range that may receive heading
 * spans. The leading newline separates the previous paragraph, while the span
 * starts on the title so it cannot also align text that precedes the heading.
 * Keeping this calculation here makes that invariant testable without Android.
 */
data class NovelChapterSpanAppend(
    val text: String,
    val start: Int,
    val endExclusive: Int,
)

fun chapterSpanAppend(
    existingLength: Int,
    existingEndsWithNewline: Boolean,
    title: String,
): NovelChapterSpanAppend {
    val leadingBreak = if (existingLength > 0 && !existingEndsWithNewline) "\n" else ""
    val start = existingLength + leadingBreak.length
    val text = leadingBreak + title + "\n"
    return NovelChapterSpanAppend(text, start, start + title.length)
}

private const val URL_QUERY = """[A-Za-z0-9_%~!$&'*+,;=:@/?#.-]*"""
private val TOKEN_MARK =
    Regex(
        """\[chapter:(.*?)\]|\[\[rb:(.*?)>(.*?)\]\]|\[\[jumpuri:(.*?)>(.*?)\]\]|\[jump:(\d+)\]|""" +
            """https?://(?:www\.)?pixiv\.net/(?:[a-z]{2}/)?artworks/\d+/?(?![A-Za-z0-9_/-])(?:[?#]$URL_QUERY)?|""" +
            """https?://(?:www\.)?pixiv\.net/member_illust\.php\?$URL_QUERY""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
private val ARTWORK_PATH = Regex("""/(?:[a-z]{2}/)?artworks/(\d+)/?""")
private val ARTWORK_QUERY = Regex("""(?:^|&)illust_id=(\d+)(?:&|$)""")
private val CHAPTER_HEADING =
    Regex(
        """^[ \t\u3000]*((?:第[0-9０-９〇零一二三四五六七八九十百千两兩]+[章節节話话回幕]|Chapter[ \t]+\d+\b)[^\r\n]*)""",
        setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE),
    )

fun tokenize(text: String): List<NovelToken> {
    val tokens = mutableListOf<NovelToken>()
    var last = 0
    for (m in TOKEN_MARK.findAll(text)) {
        if (m.range.first > last) tokens += NovelToken.Plain(text.substring(last, m.range.first))
        val g = m.groups
        tokens +=
            when {
                g[1] != null -> NovelToken.Chapter(g[1]!!.value.trim())
                g[2] != null -> NovelToken.Ruby(g[2]!!.value, g[3]?.value ?: "")
                g[4] != null -> {
                    val url = g[5]?.value?.trim().orEmpty()
                    parseArtworkId(url)?.let { NovelToken.ArtworkLink(g[4]!!.value.trim().ifBlank { url }, it) }
                        ?: NovelToken.JumpUri(g[4]!!.value.trim(), url)
                }
                g[6] != null -> g[6]!!.value.toIntOrNull()?.let(NovelToken::JumpPage) ?: NovelToken.Plain(m.value)
                else -> {
                    val url = m.value.trimEnd('.', ',', ';', '!', '?', ':')
                    val id = parseArtworkId(url)
                    if (id != null) {
                        tokens += NovelToken.ArtworkLink(url, id)
                        if (url.length < m.value.length) tokens += NovelToken.Plain(m.value.substring(url.length))
                        last = m.range.last + 1
                        continue
                    }
                    NovelToken.Plain(m.value)
                }
            }
        last = m.range.last + 1
    }
    if (last < text.length) tokens += NovelToken.Plain(text.substring(last))
    return tokens
}

fun parseArtworkId(url: String): Int? {
    val uri =
        try {
            URI(url)
        } catch (_: URISyntaxException) {
            return null
        }
    if (uri.scheme?.lowercase() !in listOf("http", "https")) return null
    val host = uri.host?.lowercase()
    if (host != "pixiv.net" && host != "www.pixiv.net") return null
    val id =
        if (uri.path == "/member_illust.php") {
            ARTWORK_QUERY.find(uri.rawQuery.orEmpty())?.groupValues?.get(1)
        } else {
            ARTWORK_PATH.matchEntire(uri.path)?.groupValues?.get(1)
        }
    return id?.toIntOrNull()?.takeIf { it > 0 }
}

internal fun NovelToken.visibleText(previous: CharSequence): String =
    when (this) {
        is NovelToken.Plain -> text
        is NovelToken.Chapter -> chapterSpanAppend(previous.length, previous.endsWith('\n'), title).text
        is NovelToken.Ruby -> "$base($rt)"
        is NovelToken.JumpUri -> title.ifBlank { url }
        is NovelToken.ArtworkLink -> title
        is NovelToken.JumpPage -> "▶ P$page"
    }

data class NovelChapter(
    val title: String,
    val adapterPosition: Int,
    val textOffset: Int,
)

fun extractNovelChapters(chunks: List<NovelChunk>): List<NovelChapter> =
    chunks.flatMapIndexed { index, chunk ->
        if (chunk !is NovelChunk.Text) return@flatMapIndexed emptyList()
        val rendered = StringBuilder()
        val headings = sortedMapOf<Int, String>()
        for (token in tokenize(chunk.text)) {
            if (token is NovelToken.Chapter && token.title.isNotBlank()) {
                val heading = chapterSpanAppend(rendered.length, rendered.endsWith('\n'), token.title)
                headings[heading.start] = token.title
            }
            rendered.append(token.visibleText(rendered))
        }
        for (match in CHAPTER_HEADING.findAll(rendered)) {
            val heading = requireNotNull(match.groups[1])
            headings.getOrPut(heading.range.first) { heading.value.trimEnd() }
        }
        headings.map { (offset, title) -> NovelChapter(title, index + 1, offset) }
    }
