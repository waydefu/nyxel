package io.github.waydefu.nyxel.core

/** Saved file names: `title.ext` (docs/SPEC.md §5). */
object FileNames {
    /** Most filesystems cap a name at 255 bytes, not characters; CJK titles hit that quickly. */
    private const val MAX_BYTES = 255
    private const val FALLBACK = "Nyxel"

    // Characters Android/FAT/Windows reject in a name become their full-width twins, so the title stays readable.
    private val fullWidth = mapOf(
        '/' to '／', '\\' to '＼', ':' to '：', '*' to '＊', '?' to '？', '"' to '＂', '<' to '＜', '>' to '＞', '|' to '｜',
    )

    fun sanitize(title: String, extension: String): String {
        val ext = extension.trimStart('.').filter { it.isLetterOrDigit() }.take(10)
        val suffix = if (ext.isEmpty()) "" else ".$ext"
        val cleaned = title
            .map { fullWidth[it] ?: if (it.isWhitespace()) ' ' else it }
            .filterNot { it.isISOControl() }
            .joinToString("")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim('.', ' ') // no hidden files, no trailing dot (rejected by FAT)
        val base = truncateUtf8(cleaned.ifEmpty { FALLBACK }, MAX_BYTES - suffix.toByteArray().size).trimEnd('.', ' ')
        return base.ifEmpty { FALLBACK } + suffix
    }

    /** Cuts at a code point boundary so a surrogate pair or multi-byte character is never split. */
    private fun truncateUtf8(text: String, maxBytes: Int): String {
        var bytes = 0
        var end = 0
        while (end < text.length) {
            val cp = text.codePointAt(end)
            val size = String(Character.toChars(cp)).toByteArray().size
            if (bytes + size > maxBytes) break
            bytes += size
            end += Character.charCount(cp)
        }
        return text.substring(0, end)
    }
}
