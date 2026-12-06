package io.github.waydefu.nyxel.data

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.LocalDate

class LogRetentionTest {
    @Test fun `keeps three days and ignores foreign files`() {
        val names = listOf("2026-12-07.log", "2026-12-06.log", "2026-12-05.log", "2026-12-04.log", "2026-01-01.log", "notes.txt", "x.log")
        assertEquals(listOf("2026-12-04.log", "2026-01-01.log"), LogRetention.expired(names, LocalDate.of(2026, 12, 7)))
    }
}
