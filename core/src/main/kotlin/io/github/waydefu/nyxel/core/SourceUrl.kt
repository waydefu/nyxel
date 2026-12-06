package io.github.waydefu.nyxel.core

/**
 * The trust boundary for shared text: everything that reaches the engine is a SourceUrl.
 * Only http(s) is accepted; the first URL found in the shared text wins (share sheets often add a title around it).
 */
@JvmInline
value class SourceUrl private constructor(val value: String) {
    /** Host only, for logs (SPEC §8: URLs are reduced to their domain). */
    val host: String get() = value.substringAfter("://").substringBefore('/').substringBefore('?').substringAfter('@').substringBefore(':')

    companion object {
        private val URL = Regex("""https?://[^\s<>"]+""", RegexOption.IGNORE_CASE)

        fun parse(text: String): SourceUrl? {
            val raw = URL.find(text)?.value?.trimEnd('.', ',', ')', '」', '』', '。', '，') ?: return null
            val host = raw.substringAfter("://").substringBefore('/').substringBefore('?')
            if (host.isBlank() || !host.contains('.')) return null
            return SourceUrl(raw)
        }
    }
}
