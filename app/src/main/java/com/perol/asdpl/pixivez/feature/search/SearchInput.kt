package com.perol.asdpl.pixivez.feature.search

import com.perol.asdpl.pixivez.app.PixivLink
import com.perol.asdpl.pixivez.app.parsePixivLink

internal sealed interface SearchInput {
    data object Empty : SearchInput

    data class Digits(
        val text: String,
    ) : SearchInput

    data class Link(
        val target: PixivLink,
    ) : SearchInput

    data class Text(
        val text: String,
    ) : SearchInput
}

internal fun classifySearchInput(input: String): SearchInput {
    val text = input.trim()
    if (text.isEmpty()) return SearchInput.Empty
    if (text.all { it.isDigit() }) return SearchInput.Digits(text)
    return parsePixivLink(text)?.let(SearchInput::Link) ?: SearchInput.Text(text)
}

internal fun lastSearchWord(input: String): String = input.substring(input.indexOfLast(Char::isWhitespace) + 1)

internal fun replaceLastSearchWord(
    input: String,
    tag: String,
): String = input.substring(0, input.indexOfLast(Char::isWhitespace) + 1).trimStart() + tag
