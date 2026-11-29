package com.perol.asdpl.pixivez.feature.download

import com.perol.asdpl.pixivez.data.appSettings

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

    fun parse(name: String): PictureName? {
        if (name.startsWith("user_")) return null
        template?.let { (regex, pidGroup, partGroup) ->
            val match = regex.matchEntire(name) ?: return@let
            val pid = match.groupValues[pidGroup].toIntOrNull()
            val digits = if (partGroup > 0) match.groupValues[partGroup] else ""
            val part = page(digits)
            if (pid != null && pid > 0 && (digits.isEmpty() || part != null)) return PictureName(pid, part)
        }
        pixivName.find(name)?.let { match ->
            val pid = match.groupValues[1].toIntOrNull()
            val part = page(match.groupValues[2])
            if (pid != null && pid > 0 && part != null) return PictureName(pid, part)
        }
        val pid = legacyId.find(name)?.value?.toIntOrNull() ?: return null
        val part =
            legacyPage
                .find(name.substringBeforeLast('.'))
                ?.groupValues
                ?.get(1)
                ?.let(::page)
        return PictureName(pid, part, guessed = true)
    }

    private fun page(digits: String): Int? {
        // More digits than any valid page also guards the conversion against overflow.
        if (digits.isEmpty() || digits.length > 4) return null
        return digits.toInt().takeIf(::isValidPage)
    }

    /** A file-name pattern and the indices of its work ID and page groups; 0 means no page group. */
    private data class Template(
        val regex: Regex,
        val pidGroup: Int,
        val partGroup: Int,
    )

    private companion object {
        val pixivName = Regex("""^([0-9]+)_p([0-9]+)""")
        val legacyId = Regex("""(?<![0-9])[0-9]{7,9}(?![0-9])""")
        val legacyPage = Regex("""_p?([0-9]+)$""")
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
            return Template(Regex(pattern.append('$').toString()), pidGroup, partGroup)
        }
    }
}

internal object PictureNames {
    @Volatile private var parser: PictureNameParser? = null

    /** Parses [name] with the current save format. */
    fun parse(name: String): PictureName? {
        val format = appSettings.saveFormat
        val current = parser?.takeIf { it.saveFormat == format } ?: PictureNameParser(format).also { parser = it }
        return current.parse(name)
    }
}
