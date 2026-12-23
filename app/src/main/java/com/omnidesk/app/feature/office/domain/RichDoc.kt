package com.omnidesk.app.feature.office.domain

import java.io.OutputStream

enum class Style { BOLD, ITALIC }
data class Span(val style: Style, val start: Int, val end: Int)
data class Run(val text: String, val bold: Boolean, val italic: Boolean)
enum class ParagraphKind { BODY, HEADING, SUBHEADING, BULLET }
data class Paragraph(val kind: ParagraphKind, val runs: List<Run>)

const val HEADING_PREFIX = "# "
const val SUBHEADING_PREFIX = "## "
const val BULLET_PREFIX = "• "

/** Plain text plus bold/italic ranges. Headings and bullets are marked by a line prefix. */
data class RichDoc(val text: String = "", val spans: List<Span> = emptyList()) {

    fun serialize(): String = spans.joinToString(";") { "${it.style.name},${it.start},${it.end}" } + "\n" + text

    fun paragraphs(): List<Paragraph> {
        var offset = 0
        return text.split('\n').map { line ->
            val (kind, prefix) = when {
                line.startsWith(SUBHEADING_PREFIX) -> ParagraphKind.SUBHEADING to SUBHEADING_PREFIX.length
                line.startsWith(HEADING_PREFIX) -> ParagraphKind.HEADING to HEADING_PREFIX.length
                line.startsWith(BULLET_PREFIX) -> ParagraphKind.BULLET to BULLET_PREFIX.length
                else -> ParagraphKind.BODY to 0
            }
            val from = offset + prefix
            val to = offset + line.length
            offset = to + 1
            // Cut the line wherever a span starts or ends.
            val cuts = (spans.flatMap { listOf(it.start, it.end) }.filter { it in (from + 1) until to } + from + to)
                .distinct().sorted()
            val runs = cuts.zipWithNext { a, b ->
                fun has(style: Style) = spans.any { it.style == style && it.start <= a && it.end >= b }
                Run(text.substring(a, b), has(Style.BOLD), has(Style.ITALIC))
            }
            Paragraph(kind, runs)
        }
    }

    companion object {
        fun deserialize(data: String): RichDoc {
            val text = data.substringAfter('\n', "")
            val spans = data.substringBefore('\n').split(';').mapNotNull {
                val p = it.split(',')
                if (p.size != 3) return@mapNotNull null
                val start = p[1].toIntOrNull() ?: return@mapNotNull null
                val end = p[2].toIntOrNull() ?: return@mapNotNull null
                if (start < 0 || end > text.length || start >= end) null else Span(Style.valueOf(p[0]), start, end)
            }
            return RichDoc(text, spans)
        }
    }
}

fun writeDocx(doc: RichDoc, out: OutputStream) {
    val w = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
    val type = "application/vnd.openxmlformats-officedocument.wordprocessingml"
    val body = doc.paragraphs().joinToString("") { paragraph ->
        val properties = when (paragraph.kind) {
            ParagraphKind.BODY -> ""
            ParagraphKind.HEADING -> """<w:pPr><w:pStyle w:val="Heading1"/></w:pPr>"""
            ParagraphKind.SUBHEADING -> """<w:pPr><w:pStyle w:val="Heading2"/></w:pPr>"""
            ParagraphKind.BULLET -> """<w:pPr><w:numPr><w:ilvl w:val="0"/><w:numId w:val="1"/></w:numPr></w:pPr>"""
        }
        val runs = paragraph.runs.joinToString("") { run ->
            val format = (if (run.bold) "<w:b/>" else "") + (if (run.italic) "<w:i/>" else "")
            """<w:r><w:rPr>$format</w:rPr><w:t xml:space="preserve">${xmlEscape(run.text)}</w:t></w:r>"""
        }
        "<w:p>$properties$runs</w:p>"
    }
    fun heading(id: String, name: String, size: Int, level: Int) =
        """<w:style w:type="paragraph" w:styleId="$id"><w:name w:val="$name"/><w:qFormat/><w:pPr><w:keepNext/><w:spacing w:before="240" w:after="120"/><w:outlineLvl w:val="$level"/></w:pPr><w:rPr><w:b/><w:sz w:val="$size"/></w:rPr></w:style>"""
    writeZip(
        out,
        linkedMapOf(
            "[Content_Types].xml" to """<Types xmlns="$PKG/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/word/document.xml" ContentType="$type.document.main+xml"/><Override PartName="/word/styles.xml" ContentType="$type.styles+xml"/><Override PartName="/word/numbering.xml" ContentType="$type.numbering+xml"/></Types>""",
            "_rels/.rels" to """<Relationships xmlns="$PKG/relationships"><Relationship Id="rId1" Type="$REL/officeDocument" Target="word/document.xml"/></Relationships>""",
            "word/_rels/document.xml.rels" to """<Relationships xmlns="$PKG/relationships"><Relationship Id="rId1" Type="$REL/styles" Target="styles.xml"/><Relationship Id="rId2" Type="$REL/numbering" Target="numbering.xml"/></Relationships>""",
            "word/document.xml" to """<w:document xmlns:w="$w"><w:body>$body<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1134" w:right="1134" w:bottom="1134" w:left="1134"/></w:sectPr></w:body></w:document>""",
            "word/styles.xml" to """<w:styles xmlns:w="$w"><w:style w:type="paragraph" w:default="1" w:styleId="Normal"><w:name w:val="Normal"/><w:rPr><w:sz w:val="22"/></w:rPr></w:style>${heading("Heading1", "heading 1", 36, 0)}${heading("Heading2", "heading 2", 28, 1)}</w:styles>""",
            "word/numbering.xml" to """<w:numbering xmlns:w="$w"><w:abstractNum w:abstractNumId="0"><w:lvl w:ilvl="0"><w:start w:val="1"/><w:numFmt w:val="bullet"/><w:lvlText w:val="•"/><w:pPr><w:ind w:left="720" w:hanging="360"/></w:pPr></w:lvl></w:abstractNum><w:num w:numId="1"><w:abstractNumId w:val="0"/></w:num></w:numbering>""",
        ),
    )
}
