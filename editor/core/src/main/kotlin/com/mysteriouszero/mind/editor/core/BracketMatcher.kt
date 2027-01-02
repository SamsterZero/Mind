package com.mysteriouszero.mind.editor.core

data class BracketMatch(
    val openOffset: Int,
    val closeOffset: Int,
    val isMatched: Boolean,
)

/**
 * Comment- and string-aware bracket matcher for `()`, `[]`, and `{}`.
 */
object BracketMatcher {

    private val openToClose = mapOf('(' to ')', '[' to ']', '{' to '}')
    private val closeToOpen = mapOf(')' to '(', ']' to '[', '}' to '{')

    fun findMatch(
        text: CharSequence,
        cursorOffset: Int,
        supportsBracketIdentifiers: Boolean = false,
    ): BracketMatch? {
        if (text.isEmpty()) return null
        val clamped = cursorOffset.coerceIn(0, text.length)
        val candidateOffset = pickBracketOffset(text, clamped) ?: return null

        val codeOffsets = collectCodeBracketOffsets(text, supportsBracketIdentifiers)
        if (candidateOffset !in codeOffsets) return null

        val ch = text[candidateOffset]
        return if (ch in openToClose) {
            matchForward(text, candidateOffset, ch, openToClose.getValue(ch), codeOffsets)
        } else {
            matchBackward(text, candidateOffset, ch, closeToOpen.getValue(ch), codeOffsets)
        }
    }

    private fun pickBracketOffset(text: CharSequence, cursorOffset: Int): Int? {
        if (cursorOffset > 0 && isBracket(text[cursorOffset - 1])) {
            return cursorOffset - 1
        }
        if (cursorOffset < text.length && isBracket(text[cursorOffset])) {
            return cursorOffset
        }
        return null
    }

    private fun isBracket(ch: Char): Boolean = ch in openToClose || ch in closeToOpen

    private fun matchForward(
        text: CharSequence,
        openOffset: Int,
        openChar: Char,
        closeChar: Char,
        codeOffsets: Set<Int>,
    ): BracketMatch {
        var depth = 0
        for (i in openOffset until text.length) {
            if (i !in codeOffsets) continue
            when (text[i]) {
                openChar -> depth++
                closeChar -> {
                    depth--
                    if (depth == 0) {
                        return BracketMatch(openOffset = openOffset, closeOffset = i, isMatched = true)
                    }
                }
            }
        }
        return BracketMatch(openOffset = openOffset, closeOffset = openOffset, isMatched = false)
    }

    private fun matchBackward(
        text: CharSequence,
        closeOffset: Int,
        closeChar: Char,
        openChar: Char,
        codeOffsets: Set<Int>,
    ): BracketMatch {
        var depth = 0
        for (i in closeOffset downTo 0) {
            if (i !in codeOffsets) continue
            when (text[i]) {
                closeChar -> depth++
                openChar -> {
                    depth--
                    if (depth == 0) {
                        return BracketMatch(openOffset = i, closeOffset = closeOffset, isMatched = true)
                    }
                }
            }
        }
        return BracketMatch(openOffset = closeOffset, closeOffset = closeOffset, isMatched = false)
    }

    private fun collectCodeBracketOffsets(
        text: CharSequence,
        supportsBracketIdentifiers: Boolean,
    ): Set<Int> {
        val offsets = HashSet<Int>()
        var i = 0
        val len = text.length
        while (i < len) {
            val ch = text[i]
            when {
                ch == '\'' || ch == '"' || ch == '`' -> {
                    val quote = ch
                    i++
                    while (i < len) {
                        if (text[i] == quote) {
                            if (i + 1 < len && text[i + 1] == quote) {
                                i += 2
                            } else {
                                i++
                                break
                            }
                        } else {
                            i++
                        }
                    }
                }
                supportsBracketIdentifiers && ch == '[' -> {
                    i++
                    while (i < len) {
                        if (text[i] == ']') {
                            if (i + 1 < len && text[i + 1] == ']') {
                                i += 2
                            } else {
                                i++
                                break
                            }
                        } else {
                            i++
                        }
                    }
                }
                ch == '-' && i + 1 < len && text[i + 1] == '-' -> {
                    i += 2
                    while (i < len && text[i] != '\n') i++
                }
                ch == '/' && i + 1 < len && text[i + 1] == '*' -> {
                    i += 2
                    while (i + 1 < len && !(text[i] == '*' && text[i + 1] == '/')) i++
                    i = if (i + 1 < len) i + 2 else len
                }
                isBracket(ch) -> {
                    offsets.add(i)
                    i++
                }
                else -> i++
            }
        }
        return offsets
    }
}
