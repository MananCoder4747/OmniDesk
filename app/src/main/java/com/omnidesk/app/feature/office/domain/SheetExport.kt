package com.omnidesk.app.feature.office.domain

import java.io.OutputStream

private fun Sheet.lastRow() = cells.keys.maxOfOrNull { it.row } ?: -1
private fun Sheet.lastCol() = cells.keys.maxOfOrNull { it.col } ?: -1

fun toCsv(sheet: Sheet): String {
    val evaluator = Evaluator(sheet)
    return (0..sheet.lastRow()).joinToString("") { row ->
        (0..sheet.lastCol()).joinToString(",") { col ->
            val value = evaluator.display(CellRef(row, col))
            if (value.any { it == ',' || it == '"' || it == '\n' }) "\"${value.replace("\"", "\"\"")}\"" else value
        } + "\r\n"
    }
}

fun writeXlsx(sheet: Sheet, out: OutputStream) {
    val evaluator = Evaluator(sheet)
    val rows = sheet.cells.keys.groupBy { it.row }.toSortedMap().entries.joinToString("") { (row, refs) ->
        val cells = refs.sortedBy { it.col }.joinToString("") { ref ->
            val raw = sheet.cells.getValue(ref)
            val shown = evaluator.display(ref)
            val number = shown.toDoubleOrNull()?.takeIf { it.isFinite() }
            when {
                raw.startsWith("=") && number != null ->
                    """<c r="${ref.name}"><f>${xmlEscape(raw.drop(1).uppercase())}</f><v>$shown</v></c>"""
                // Keep leading zeros (phone numbers, codes) as text.
                number != null && !raw.matches(Regex("0[0-9]+.*")) -> """<c r="${ref.name}"><v>$number</v></c>"""
                else -> """<c r="${ref.name}" t="inlineStr"><is><t xml:space="preserve">${xmlEscape(shown)}</t></is></c>"""
            }
        }
        """<row r="${row + 1}">$cells</row>"""
    }
    val main = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    val type = "application/vnd.openxmlformats-officedocument.spreadsheetml"
    writeZip(
        out,
        linkedMapOf(
            "[Content_Types].xml" to """<Types xmlns="$PKG/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="$type.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="$type.worksheet+xml"/></Types>""",
            "_rels/.rels" to """<Relationships xmlns="$PKG/relationships"><Relationship Id="rId1" Type="$REL/officeDocument" Target="xl/workbook.xml"/></Relationships>""",
            "xl/workbook.xml" to """<workbook xmlns="$main" xmlns:r="$REL"><sheets><sheet name="Sheet1" sheetId="1" r:id="rId1"/></sheets></workbook>""",
            "xl/_rels/workbook.xml.rels" to """<Relationships xmlns="$PKG/relationships"><Relationship Id="rId1" Type="$REL/worksheet" Target="worksheets/sheet1.xml"/></Relationships>""",
            "xl/worksheets/sheet1.xml" to """<worksheet xmlns="$main"><sheetData>$rows</sheetData></worksheet>""",
        ),
    )
}
