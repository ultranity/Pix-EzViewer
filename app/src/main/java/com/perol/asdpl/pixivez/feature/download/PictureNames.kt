package com.perol.asdpl.pixivez.feature.download

import com.perol.asdpl.pixivez.data.appSettings
import java.util.regex.Matcher
import java.util.regex.Pattern

/**
 * Work ID and page parsed from a saved file name; [part] is null when the name carries no page.
 * [guessed] names matched only the digit heuristic: good enough to find a local file, not evidence of a download.
 */
internal data class PictureName(
    val pid: Int,
    val part: Int?,
    val guessed: Boolean = false,
)

/**
 * Parses saved file names. The current save format is tried first, then pixiv's own `<id>_p<page>` names, then a
 * heuristic for names saved under older formats. Avatars (`user_…`) are not pictures. A page number outside
 * [MAX_PAGES] means the name is not a page of a work (a format or pixiv match is rejected; the heuristic drops the page).
 */
internal class PictureNameParser(
    val saveFormat: String,
) {
    private val template: Template? = template(saveFormat.substringAfterLast('/'))

    // Creating a Matcher is costly on Android (a native ICU peer per call), so each thread reuses one.
    private val matchers =
        template?.let {
            object : ThreadLocal<Matcher>() {
                override fun initialValue(): Matcher = it.pattern.matcher("")
            }
        }

    fun parse(name: String): PictureName? {
        if (name.startsWith("user_")) return null
        return matchTemplate(name) ?: pixivName(name) ?: guess(name)
    }

    private fun matchTemplate(name: String): PictureName? {
        val template = template ?: return null
        val matcher = matchers!!.get()!!.reset(name)
        if (!matcher.matches()) return null
        val pidDigits = matcher.group(template.pidGroup)
        val pid = workId(pidDigits, 0, pidDigits.length) ?: return null
        val pageDigits = if (template.partGroup > 0) matcher.group(template.partGroup) else null
        if (pageDigits == null) return PictureName(pid, null)
        return page(pageDigits, 0, pageDigits.length)?.let { PictureName(pid, it) }
    }

    /** pixiv's own `<id>_p<page>…` names. */
    private fun pixivName(name: String): PictureName? {
        val idEnd = digitsEnd(name, 0)
        if (idEnd == 0 || !name.startsWith("_p", idEnd)) return null
        val pageEnd = digitsEnd(name, idEnd + 2)
        val pid = workId(name, 0, idEnd) ?: return null
        return page(name, idEnd + 2, pageEnd)?.let { PictureName(pid, it) }
    }

    /** The first 7–9 digit number is the work ID; trailing `_<page>` or `_p<page>` before the extension is the page. */
    private fun guess(name: String): PictureName? {
        var pid: Int? = null
        var index = 0
        while (index < name.length && pid == null) {
            if (name[index] in '0'..'9') {
                val end = digitsEnd(name, index)
                if (end - index in 7..9) pid = name.substring(index, end).toInt()
                index = end
            } else {
                index++
            }
        }
        pid ?: return null
        val stemEnd = name.lastIndexOf('.').takeIf { it >= 0 } ?: name.length
        var pageStart = stemEnd
        while (pageStart > 0 && name[pageStart - 1] in '0'..'9') pageStart--
        val prefixed = name.startsWith("_", pageStart - 1) || name.startsWith("_p", pageStart - 2)
        val part = if (pageStart < stemEnd && prefixed) page(name, pageStart, stemEnd) else null
        return PictureName(pid, part, guessed = true)
    }

    private fun digitsEnd(
        text: String,
        start: Int,
    ): Int {
        var end = start
        while (end < text.length && text[end] in '0'..'9') end++
        return end
    }

    private fun workId(
        text: String,
        start: Int,
        end: Int,
    ): Int? {
        if (end <= start || end - start > 10) return null
        return text
            .substring(start, end)
            .toLong()
            .takeIf { it in 1..Int.MAX_VALUE }
            ?.toInt()
    }

    private fun page(
        text: String,
        start: Int,
        end: Int,
    ): Int? {
        // More digits than any valid page also guards the conversion against overflow.
        if (end <= start || end - start > 4) return null
        return text.substring(start, end).toInt().takeIf(::isValidPage)
    }

    /** A file-name pattern and the indices of its work ID and page groups; 0 means no page group. */
    private class Template(
        val pattern: Pattern,
        val pidGroup: Int,
        val partGroup: Int,
    )

    private companion object {
        val placeholder = Regex("""\{[^{}]*\}""")
        const val EXTENSION = """\.[A-Za-z0-9]+"""

        /**
         * Mirrors `Works.parseSaveFormat`: single-page works drop `_p{part}`, `_{part}` or `{part}`, and works with more
         * than 10 pages pad the page to two digits.
         */
        fun template(format: String): Template? {
            if ("{illustid}" !in format) return null
            val pattern = StringBuilder("^")
            // Numbered groups: named ones need API 26. Literals are quoted and the rest is non-capturing.
            var groups = 0
            var pidGroup = 0
            var partGroup = 0
            var literalStart = 0

            fun literal(end: Int) {
                if (end > literalStart) pattern.append(Regex.escape(format.substring(literalStart, end)))
            }
            for (match in placeholder.findAll(format)) {
                var start = match.range.first
                val token =
                    when (match.value) {
                        "{illustid}" -> if (pidGroup > 0) "[0-9]+" else "([0-9]+)".also { pidGroup = ++groups }
                        "{userid}" -> "[0-9]+"
                        "{type}" -> EXTENSION
                        "{part}" -> {
                            val prefix =
                                when {
                                    format.startsWith("_p", start - 2) && start - 2 >= literalStart -> "_p"
                                    format.startsWith("_", start - 1) && start - 1 >= literalStart -> "_"
                                    else -> ""
                                }
                            start -= prefix.length
                            val group = if (partGroup > 0) "[0-9]+" else "([0-9]+)".also { partGroup = ++groups }
                            "(?:${Regex.escape(prefix).takeIf { prefix.isNotEmpty() } ?: ""}$group)?"
                        }
                        else -> ".*?"
                    }
                literal(start)
                pattern.append(token)
                literalStart = match.range.last + 1
            }
            literal(format.length)
            if ("{type}" !in format) pattern.append("(?:$EXTENSION)?")
            return Template(Pattern.compile(pattern.append('$').toString()), pidGroup, partGroup)
        }
    }
}

internal object PictureNames {
    @Volatile private var parser: PictureNameParser? = null

    /** The parser for the current save format, built once per format. */
    fun current(): PictureNameParser {
        val format = appSettings.saveFormat
        return parser?.takeIf { it.saveFormat == format } ?: PictureNameParser(format).also { parser = it }
    }

    /** Parses [name] with the current save format. */
    fun parse(name: String): PictureName? = current().parse(name)
}
