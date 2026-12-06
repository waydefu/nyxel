package io.github.waydefu.nyxel.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource

class SourceUrlTest {
    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = [
            "https://youtu.be/abc123|https://youtu.be/abc123|youtu.be",
            "看看這個 https://www.youtube.com/watch?v=x1&t=3 很好笑|https://www.youtube.com/watch?v=x1&t=3|www.youtube.com",
            "Title (https://x.com/u/status/1).|https://x.com/u/status/1|x.com",
            "HTTP://Example.com/a|HTTP://Example.com/a|Example.com",
        ],
    )
    fun `extracts the first http url`(text: String, url: String, host: String) {
        val parsed = SourceUrl.parse(text)!!
        assertEquals(url, parsed.value)
        assertEquals(host, parsed.host)
    }

    @ParameterizedTest
    @ValueSource(strings = ["", "沒有網址", "ftp://example.com/f", "file:///sdcard/a.mp4", "https://localhost/x", "javascript:alert(1)"])
    fun `rejects anything that is not a public http url`(text: String) {
        assertNull(SourceUrl.parse(text))
    }
}
