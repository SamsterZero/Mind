package com.mysteriouszero.mind.editor.core

data class SearchMatch(
    val start: Int,
    val end: Int,
)

/**
 * Pure-Kotlin search and replace engine operating directly on [CharSequence]
 * without full-document string copies.
 */
object FindReplaceEngine {

    fun findAll(
        text: CharSequence,
        query: String,
        matchCase: Boolean = false,
    ): List<SearchMatch> {
        if (query.isEmpty() || text.isEmpty() || query.length > text.length) return emptyList()
        val matches = ArrayList<SearchMatch>()
        var index = 0
        while (index <= text.length - query.length) {
            val found = text.indexOf(query, startIndex = index, ignoreCase = !matchCase)
            if (found < 0) break
            matches.add(SearchMatch(found, found + query.length))
            index = found + query.length
        }
        return matches
    }

    fun findNextIndex(matches: List<SearchMatch>, fromOffset: Int): Int {
        if (matches.isEmpty()) return -1
        for (i in matches.indices) {
            if (matches[i].start >= fromOffset) return i
        }
        return 0
    }

    fun findPreviousIndex(matches: List<SearchMatch>, fromOffset: Int): Int {
        if (matches.isEmpty()) return -1
        for (i in matches.indices.reversed()) {
            if (matches[i].start < fromOffset) return i
        }
        return matches.lastIndex
    }

    fun replaceAll(
        text: CharSequence,
        query: String,
        replacement: String,
        matchCase: Boolean = false,
    ): Pair<String, Int> {
        val matches = findAll(text, query, matchCase)
        if (matches.isEmpty()) return text.toString() to 0
        val result = buildString(text.length + matches.size * (replacement.length - query.length).coerceAtLeast(0)) {
            var last = 0
            for (match in matches) {
                append(text, last, match.start)
                append(replacement)
                last = match.end
            }
            append(text, last, text.length)
        }
        return result to matches.size
    }
}
