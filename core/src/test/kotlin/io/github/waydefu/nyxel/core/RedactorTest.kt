package io.github.waydefu.nyxel.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

class RedactorTest {
    @Test fun `url keeps host only`() = assertEquals(
        "ERROR: fetching https://rr3---sn-x.googlevideo.com/… failed",
        Redactor.redact("ERROR: fetching https://rr3---sn-x.googlevideo.com/videoplayback?expire=1&sig=AB12&ip=1.2.3.4 failed"),
    )

    @Test fun `credentials and port in url are dropped`() =
        assertEquals("see http://example.com/…", Redactor.redact("see http://user:pw@Example.com:8080/a?b=c"))

    @Test fun `ipv6 host survives`() = assertEquals("http://[::1]/…", Redactor.redact("http://[::1]:8080/x"))

    @Test fun `header lines are masked`() = assertEquals(
        "Cookie: <redacted>\nAuthorization: <redacted>\nok",
        Redactor.redact("Cookie: SID=abc; HSID=def\nAuthorization: Bearer eyJhbGciOi\nok"),
    )

    @Test fun `inline headers are masked`() {
        assertEquals("headers {authorization=<redacted>}", Redactor.redact("headers {authorization=Bearer xyz}"))
        assertEquals("{'Cookie': <redacted>, 'a': 1}", Redactor.redact("{'Cookie': 'SID=x; HSID=y', 'a': 1}"))
    }

    @Test fun `secret params outside urls are masked`() =
        assertEquals("token=<redacted> and password=<redacted>", Redactor.redact("token=abc123 and password=hunter2"))

    @Test fun `email is masked`() = assertEquals("login <email> failed", Redactor.redact("login someone@example.com failed"))

    @Test fun `netscape cookie file line keeps name, masks value`() {
        val out = Redactor.redact(".youtube.com\tTRUE\t/\tTRUE\t1893456000\tSID\tsecretvalue")
        assertFalse("secretvalue" in out)
        assertEquals(".youtube.com\tTRUE\t/\tTRUE\t1893456000\tSID\t<redacted>", out)
    }

    @Test fun `yt-dlp cookies hint is left alone`() {
        val hint = "Use --cookies-from-browser or --cookies for the authentication."
        assertEquals(hint, Redactor.redact(hint))
    }
}
