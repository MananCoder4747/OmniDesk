package com.omnidesk.app

import com.omnidesk.app.feature.calculator.domain.*
import com.omnidesk.app.feature.notes.domain.*
import com.omnidesk.app.feature.office.domain.*
import com.omnidesk.app.feature.studio.domain.parsePageRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolsLogicTest {
    private fun sheet(vararg cells: Pair<String, String>) =
        cells.fold(Sheet()) { s, (name, value) -> s.set(CellRef.parse(name)!!, value) }

    private fun show(s: Sheet, name: String) = Evaluator(s).display(CellRef.parse(name)!!)

    @Test fun formulas() {
        val s = sheet("A1" to "10", "A2" to "20", "A3" to "text", "B1" to "=sum(A1:A3)", "B2" to "=AVERAGE(A1:A3, 30)",
            "B3" to "=(A1+A2)*2-4/2^2", "B4" to "=A1/0", "B5" to "=B6", "B6" to "=B5", "B7" to "=FOO(1)",
            "B8" to "=0.1+0.2", "B9" to "=-2^2", "B10" to "=A3+1", "B11" to "=1+")
        val expected = mapOf("B1" to "30", "B2" to "20", "B3" to "59", "B4" to "#DIV/0!", "B5" to "#CYCLE!",
            "B7" to "#NAME?", "B8" to "0.3", "B9" to "4", "B10" to "#VALUE!", "B11" to "#ERROR!")
        expected.forEach { (cell, value) -> assertEquals(cell + " " + value, cell + " " + show(s, cell)) }
        assertEquals(s, Sheet.deserialize(s.serialize()))
    }

    @Test fun csv() {
        assertEquals("\"a,b\",\"say \"\"hi\"\"\"\r\n,3\r\n", toCsv(sheet("A1" to "a,b", "B1" to "say \"hi\"", "B2" to "=1+2")))
    }

    @Test fun documents() {
        val doc = RichDoc("# Title\n• one two", listOf(Span(Style.BOLD, 10, 13)))
        val parts = doc.paragraphs()
        assertEquals(ParagraphKind.HEADING, parts[0].kind)
        assertEquals("Title", parts[0].runs.single().text)
        assertEquals(listOf(Run("one", true, false), Run(" two", false, false)), parts[1].runs)
        assertEquals(doc, RichDoc.deserialize(doc.serialize()))
    }

    @Test fun sizes() {
        assertEquals("16:9", aspectRatio(1920.0, 1080.0))
        assertEquals("1.414:1", aspectRatio(297.0, 210.0))
        assertEquals(2480L, pixelsFor(210.0, LengthUnit.MM, 300.0))
        assertEquals("30.48", trimNumber(convert(1.0, LengthUnit.FOOT, LengthUnit.CM)))
    }

    @Test fun ranges() {
        assertEquals(listOf(0, 1, 2, 4), parsePageRange("1-3, 5", 5))
        listOf("", "0", "6", "3-1", "1-2-3", "a").forEach { assertEquals(null, parsePageRange(it, 5)) }
    }

    @Test fun checklist() {
        val items = listOf(CheckItem(true, "milk"), CheckItem(false, "bread"))
        assertEquals(items, parseChecklist(formatChecklist(items)))
        assertEquals("milk\nbread", plainText(formatChecklist(items)))
    }

    @Test fun moreFormulas() {
        val s = sheet("A1" to "hello world", "A2" to "10", "A3" to "-5",
            "B1" to "=UPPER(A1)", "B2" to "=LOWER(A1)", "B3" to "=LEN(A1)",
            "B4" to "=LEFT(A1,5)", "B5" to "=RIGHT(A1,5)", "B6" to "=MID(A1,7,5)",
            "B7" to "=TRIM(A1)", "B8" to "=CONCAT(A1,A2)", "B9" to "=CONCATENATE(A1,\" \",A2)",
            "B10" to "=ABS(A3)", "C1" to "=ROUND(3.14159,2)", "C2" to "=SQRT(144)",
            "C3" to "=MOD(10,3)", "C4" to "=INT(3.7)", "C5" to "=POWER(2,10)",
            "C6" to "=PI()", "C7" to "=IF(A2,\"yes\",\"no\")", "C8" to "=IF(0,\"yes\",\"no\")")
        mapOf("B1" to "HELLO WORLD", "B2" to "hello world", "B3" to "11",
            "B4" to "hello", "B5" to "world", "B6" to "world", "B7" to "hello world",
            "B8" to "hello world10", "B9" to "hello world 10",
            "B10" to "5", "C1" to "3.14", "C2" to "12", "C3" to "1",
            "C4" to "3", "C5" to "1024", "C7" to "yes", "C8" to "no"
        ).forEach { (cell, v) -> assertEquals("$cell=$v", "$cell=${show(s, cell)}") }
        assertTrue(kotlin.math.abs(kotlin.math.PI - show(s, "C6").toDouble()) < 1e-10)
    }

    @Test fun interestCalc() {
        val r = com.omnidesk.app.feature.khata.domain.simpleInterest(
            100000L, java.time.LocalDate.of(2026, 1, 1), java.time.LocalDate.of(2026, 7, 1), 12.0)
        assertEquals(181L, r.days)
        assertEquals(5951L, r.interestMinor) // 1000 * 12% * 181/365
    }
}
