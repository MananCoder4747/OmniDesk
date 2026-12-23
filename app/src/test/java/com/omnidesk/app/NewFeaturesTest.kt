package com.omnidesk.app

import com.omnidesk.app.feature.camera.domain.*
import com.omnidesk.app.feature.compress.domain.*
import com.omnidesk.app.feature.khata.domain.*
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NewFeaturesTest {
    private val encode = { w: Int, h: Int, q: Int -> ByteArray(w * h * q / 400) }

    @Test fun fitsUnderLimit() {
        val result = fitToSize(2000, 1000, 100_000, false, encode)!!
        assertTrue(result.bytes.size <= 100_000 && result.width < 2000 && result.quality >= 40)
        val fixed = fitToSize(200, 230, 20_000, true, encode)!!
        assertEquals(200, fixed.width)
        assertNull("impossible", fitToSize(2000, 1000, 1000, true, encode))
    }

    @Test fun padsAndSetsDpi() {
        val jpeg = byteArrayOf(-1, -40, -1, -32, 0, 16, 74, 70, 73, 70, 0, 1, 1, 0, 0, 1, 0, 1, 0, 0, -1, -39)
        listOf(23, 26, 500, 70_000, 200_000).forEach {
            val padded = padJpeg(jpeg, it)
            assertTrue(padded.size >= it && padded.size < it + 5)
        }
        assertEquals(44, setJpegDpi(jpeg, 300)[15].toInt())
    }

    @Test fun capturesOnceWhenSteady() {
        val detector = AutoCaptureDetector()
        val page = IntArray(48 * 48) { if ((it / 3 + it / 144) % 2 == 0) 220 else 60 }
        val other = IntArray(48 * 48) { if (it % 2 == 0) 90 else 200 }
        assertEquals(1, (1..40).count { detector.feed(page) == CaptureState.CAPTURE })
        assertEquals(1, (1..40).count { detector.feed(other) == CaptureState.CAPTURE })
        detector.reset()
        assertEquals(CaptureState.TOO_DARK, detector.feed(IntArray(48 * 48)))
    }

    @Test fun peopleAndCsv() {
        val day = LocalDate.of(2026, 1, 1)
        val entries = listOf(
            LedgerEntry(person = "Ravi", type = LedgerType.LENT, amountMinor = 500, date = day),
            LedgerEntry(person = "ravi ", type = LedgerType.BORROWED, amountMinor = 200, date = day, note = "=1+1"),
        )
        assertEquals(listOf(PersonBalance("Ravi", 300, 2)), byPerson(entries))
        assertTrue(ledgerCsv(entries).contains("\"'=1+1\""))
    }
}
