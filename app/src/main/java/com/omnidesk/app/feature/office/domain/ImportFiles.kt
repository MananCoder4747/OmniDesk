package com.omnidesk.app.feature.office.domain

import java.io.InputStream
import java.util.zip.ZipInputStream

/** Reads a .xlsx file into our Sheet model. Handles inline strings and shared strings. */
fun parseXlsxToSheet(input: InputStream): Sheet {
    val files = mutableMapOf<String, String>()
    ZipInputStream(input).use { zip ->
        var entry = zip.nextEntry
        while (entry != null) {
            if (!entry.isDirectory && entry.name.endsWith(".xml")) {
                files[entry.name] = zip.bufferedReader().readText()
            }
            entry = zip.nextEntry
        }
    }

    val sheetXml = files.entries.firstOrNull { it.key.contains("sheet1.xml", ignoreCase = true) }?.value
        ?: return Sheet()

    // Parse shared strings if present
    val sharedStrings = mutableListOf<String>()
    files.entries.firstOrNull { it.key.contains("sharedStrings.xml", ignoreCase = true) }?.value?.let { xml ->
        val regex = Regex("<t[^>]*>(.*?)</t>", RegexOption.DOT_MATCHES_ALL)
        var current = StringBuilder()
        // Each <si> can have multiple <t> tags
        val siRegex = Regex("<si>(.*?)</si>", RegexOption.DOT_MATCHES_ALL)
        siRegex.findAll(xml).forEach { si ->
            val texts = regex.findAll(si.groupValues[1]).map { it.groupValues[1] }.joinToString("")
            sharedStrings.add(texts.unescapeXml())
        }
    }

    val cells = mutableMapOf<CellRef, String>()
    val rowRegex = Regex("<row[^>]*>(.*?)</row>", RegexOption.DOT_MATCHES_ALL)
    val cellRegex = Regex("""<c\s+r="([A-Z]+\d+)"([^>]*)>(.*?)</c>""", RegexOption.DOT_MATCHES_ALL)
    val valueRegex = Regex("<v>(.*?)</v>")
    val formulaRegex = Regex("<f>(.*?)</f>")
    val inlineRegex = Regex("<t[^>]*>(.*?)</t>", RegexOption.DOT_MATCHES_ALL)

    rowRegex.findAll(sheetXml).forEach { row ->
        cellRegex.findAll(row.groupValues[1]).forEach { cell ->
            val ref = CellRef.parse(cell.groupValues[1]) ?: return@forEach
            val attrs = cell.groupValues[2]
            val content = cell.groupValues[3]

            val formula = formulaRegex.find(content)?.groupValues?.get(1)
            if (formula != null) {
                cells[ref] = "=${formula.unescapeXml()}"
                return@forEach
            }

            val value = valueRegex.find(content)?.groupValues?.get(1)?.unescapeXml()

            when {
                attrs.contains("t=\"s\"") && value != null -> {
                    // Shared string index
                    val idx = value.toIntOrNull()
                    if (idx != null && idx in sharedStrings.indices) cells[ref] = sharedStrings[idx]
                }
                attrs.contains("t=\"inlineStr\"") -> {
                    val text = inlineRegex.findAll(content).map { it.groupValues[1].unescapeXml() }.joinToString("")
                    if (text.isNotEmpty()) cells[ref] = text
                }
                value != null -> cells[ref] = value
            }
        }
    }

    val maxRow = (cells.keys.maxOfOrNull { it.row } ?: 0) + 1
    val maxCol = (cells.keys.maxOfOrNull { it.col } ?: 0) + 1
    return Sheet(maxRow.coerceAtLeast(30), maxCol.coerceAtLeast(8), cells)
}

/** Reads a .docx file into our RichDoc model. */
fun parseDocxToRichDoc(input: InputStream): RichDoc {
    val files = mutableMapOf<String, String>()
    ZipInputStream(input).use { zip ->
        var entry = zip.nextEntry
        while (entry != null) {
            if (!entry.isDirectory && entry.name.endsWith(".xml")) {
                files[entry.name] = zip.bufferedReader().readText()
            }
            entry = zip.nextEntry
        }
    }

    val docXml = files.entries.firstOrNull { it.key.contains("document.xml", ignoreCase = true) }?.value
        ?: return RichDoc()

    val sb = StringBuilder()
    val spans = mutableListOf<Span>()

    val paraRegex = Regex("<w:p[ >](.*?)</w:p>", RegexOption.DOT_MATCHES_ALL)
    val runRegex = Regex("<w:r[ >](.*?)</w:r>", RegexOption.DOT_MATCHES_ALL)
    val textRegex = Regex("<w:t[^>]*>(.*?)</w:t>", RegexOption.DOT_MATCHES_ALL)

    paraRegex.findAll(docXml).forEachIndexed { paraIndex, para ->
        if (paraIndex > 0) sb.append('\n')
        val paraContent = para.groupValues[1]

        // Check for heading style
        val isH1 = paraContent.contains("Heading1") || paraContent.contains("heading 1")
        val isH2 = paraContent.contains("Heading2") || paraContent.contains("heading 2")
        val isBullet = paraContent.contains("<w:numPr>")

        if (isH1) sb.append(HEADING_PREFIX)
        else if (isH2) sb.append(SUBHEADING_PREFIX)
        else if (isBullet) sb.append(BULLET_PREFIX)

        runRegex.findAll(paraContent).forEach { run ->
            val runContent = run.groupValues[1]
            val isBold = runContent.contains("<w:b/>") || runContent.contains("<w:b ")
            val isItalic = runContent.contains("<w:i/>") || runContent.contains("<w:i ")

            textRegex.findAll(runContent).forEach { text ->
                val start = sb.length
                sb.append(text.groupValues[1].unescapeXml())
                val end = sb.length
                if (isBold && start < end) spans.add(Span(Style.BOLD, start, end))
                if (isItalic && start < end) spans.add(Span(Style.ITALIC, start, end))
            }
        }
    }

    return RichDoc(sb.toString(), spans)
}

private fun String.unescapeXml(): String =
    replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
        .replace("&quot;", "\"").replace("&apos;", "'")
