package io.github.waydefu.nyxel.core

/**
 * Masks everything a log must not keep (docs/SPEC.md §8, AGENTS.md): cookies, auth headers, account details and
 * full URLs (host only). Every logged string goes through [redact].
 */
object Redactor {
    private const val MASK = "<redacted>"

    private val url = Regex("""(?i)\b(https?)://([^/\s?#"'<>]+)[^\s"'<>]*""")
    private val header = Regex("""(?im)^([ \t]*(?:set-cookie|cookie|authorization|proxy-authorization))([ \t]*[:=][ \t]*).*$""")
    // Same-line only ([ \t], not \s), so a mask never swallows the next line; quoted keys cover Python dict reprs.
    private val inlineHeader =
        Regex("""(?i)\b((?:set-)?cookie|authorization)(['"]?[ \t]*[:=][ \t]*)(?![ \t]*<redacted>)("[^"]*"|'[^']*'|[^\n,}]+)""")
    private val secretParam = Regex("""(?i)\b(token|access_token|key|sig|signature|password|passwd|pwd|session|sid|auth)=([^&\s]+)""")
    private val email = Regex("""[\w.+-]+@[\w-]+(?:\.[\w-]+)+""")
    // Netscape cookie-file lines: domain, flag, path, secure, expiry, name, value (tab-separated).
    private val cookieLine = Regex("""(?m)^(\S+\t(?:TRUE|FALSE)\t\S*\t(?:TRUE|FALSE)\t\d+\t[^\t]*\t).*$""")

    fun redact(text: String): String = text
        .replace(cookieLine) { "${it.groupValues[1]}$MASK" }
        .replace(header) { "${it.groupValues[1]}${it.groupValues[2]}$MASK" }
        .replace(inlineHeader) { "${it.groupValues[1]}${it.groupValues[2]}$MASK" }
        .replace(url) { "${it.groupValues[1].lowercase()}://${hostOnly(it.groupValues[2])}/…" }
        .replace(secretParam) { "${it.groupValues[1]}=$MASK" }
        .replace(email, "<email>")

    /** Drops `user:password@` and the port; keeps the host so a failing site is still identifiable. */
    private fun hostOnly(authority: String): String {
        val hostPort = authority.substringAfterLast('@')
        val host = if (hostPort.startsWith("[")) hostPort.substringBefore(']') + "]" else hostPort.substringBefore(':')
        return host.lowercase()
    }
}
