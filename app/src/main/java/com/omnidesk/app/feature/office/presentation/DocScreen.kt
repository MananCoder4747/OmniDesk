package com.omnidesk.app.feature.office.presentation

import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Editable
import android.text.InputType
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextWatcher
import android.text.style.BulletSpan
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.widget.EditText
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.omnidesk.app.feature.office.domain.BULLET_PREFIX
import com.omnidesk.app.feature.office.domain.HEADING_PREFIX
import com.omnidesk.app.feature.office.domain.ParagraphKind
import com.omnidesk.app.feature.office.domain.RichDoc
import com.omnidesk.app.feature.office.domain.SUBHEADING_PREFIX
import com.omnidesk.app.feature.office.domain.Span
import com.omnidesk.app.feature.office.domain.Style
import com.omnidesk.app.feature.office.domain.writeDocx
import com.omnidesk.app.ui.components.BackButton
import androidx.compose.foundation.layout.Arrangement
import java.io.OutputStream

private const val DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"

// Subclasses mark styling that comes from line prefixes, so it is never saved as user formatting.
private class LineSize(size: Float) : RelativeSizeSpan(size)
private class LineBold : StyleSpan(Typeface.BOLD)
private class MarkerColor : ForegroundColorSpan(0x80808080.toInt())

private fun Style.android() = if (this == Style.BOLD) Typeface.BOLD else Typeface.ITALIC

private fun userSpans(text: Editable): List<Span> =
    text.getSpans(0, text.length, StyleSpan::class.java)
        .filter { it.javaClass == StyleSpan::class.java }
        .mapNotNull {
            val style = when (it.style) {
                Typeface.BOLD -> Style.BOLD
                Typeface.ITALIC -> Style.ITALIC
                else -> return@mapNotNull null
            }
            val start = text.getSpanStart(it)
            val end = text.getSpanEnd(it)
            if (start < end) Span(style, start, end) else null
        }

private fun setUserSpans(text: Editable, spans: List<Span>) {
    text.getSpans(0, text.length, StyleSpan::class.java)
        .filter { it.javaClass == StyleSpan::class.java }
        .forEach(text::removeSpan)
    spans.forEach {
        text.setSpan(StyleSpan(it.style.android()), it.start, it.end, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
    }
}

private fun styleLines(text: Editable) {
    listOf(LineSize::class.java, LineBold::class.java, MarkerColor::class.java).forEach { type ->
        text.getSpans(0, text.length, type).forEach(text::removeSpan)
    }
    var start = 0
    text.toString().split('\n').forEach { line ->
        val prefix = listOf(SUBHEADING_PREFIX, HEADING_PREFIX).firstOrNull(line::startsWith)
        if (prefix != null) {
            val end = start + line.length
            val flags = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            text.setSpan(LineSize(if (prefix == HEADING_PREFIX) 1.6f else 1.3f), start, end, flags)
            text.setSpan(LineBold(), start, end, flags)
            text.setSpan(MarkerColor(), start, start + prefix.length, flags)
        }
        start += line.length + 1
    }
}

private fun toggleStyle(editor: EditText, style: Style): Boolean {
    val from = minOf(editor.selectionStart, editor.selectionEnd)
    val to = maxOf(editor.selectionStart, editor.selectionEnd)
    if (from >= to) return false
    val all = userSpans(editor.text)
    val same = all.filter { it.style == style }
    val covered = (from until to).all { i -> same.any { i >= it.start && i < it.end } }
    val rest = same.flatMap {
        listOf(it.copy(end = minOf(it.end, from)), it.copy(start = maxOf(it.start, to)))
    }.filter { it.start < it.end }
    val updated = all.filter { it.style != style } + rest + if (covered) emptyList() else listOf(Span(style, from, to))
    setUserSpans(editor.text, updated)
    return true
}

private fun togglePrefix(editor: EditText, prefix: String) {
    val text = editor.text
    val cursor = editor.selectionStart.coerceAtLeast(0)
    val start = text.lastIndexOf('\n', cursor - 1) + 1
    val line = text.substring(start)
    val current = listOf(SUBHEADING_PREFIX, HEADING_PREFIX, BULLET_PREFIX).firstOrNull(line::startsWith)
    text.replace(start, start + (current?.length ?: 0), if (current == prefix) "" else prefix)
}

private fun writePdf(doc: RichDoc, out: OutputStream) {
    val content = SpannableStringBuilder()
    doc.paragraphs().forEachIndexed { index, paragraph ->
        if (index > 0) content.append('\n')
        val start = content.length
        paragraph.runs.forEach { run ->
            val from = content.length
            content.append(run.text)
            val style = (if (run.bold) Typeface.BOLD else 0) or (if (run.italic) Typeface.ITALIC else 0)
            if (style != 0) content.setSpan(StyleSpan(style), from, content.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        val end = content.length
        when (paragraph.kind) {
            ParagraphKind.HEADING, ParagraphKind.SUBHEADING -> {
                val size = if (paragraph.kind == ParagraphKind.HEADING) 1.6f else 1.3f
                content.setSpan(RelativeSizeSpan(size), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                content.setSpan(StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            ParagraphKind.BULLET -> content.setSpan(BulletSpan(12), start, end, Spanned.SPAN_INCLUSIVE_EXCLUSIVE)
            ParagraphKind.BODY -> Unit
        }
    }
    val margin = 56
    val pageWidth = 595
    val pageHeight = 842
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11f }
    val layout = StaticLayout.Builder.obtain(content, 0, content.length, paint, pageWidth - 2 * margin)
        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
        .setLineSpacing(2f, 1f)
        .build()

    val pdf = PdfDocument()
    try {
        var line = 0
        var number = 1
        do {
            val top = layout.getLineTop(line)
            var next = line
            while (next < layout.lineCount && layout.getLineBottom(next) - top <= pageHeight - 2 * margin) next++
            if (next == line) next++
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, number++).create())
            page.canvas.translate(margin.toFloat(), (margin - top).toFloat())
            page.canvas.clipRect(-20, top, pageWidth - 2 * margin, layout.getLineBottom(next - 1))
            layout.draw(page.canvas)
            pdf.finishPage(page)
            line = next
        } while (line < layout.lineCount)
        pdf.writeTo(out)
    } finally {
        pdf.close()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocScreen(
    id: Long,
    onBack: () -> Unit,
    viewModel: EditorViewModel = hiltViewModel<EditorViewModel, EditorViewModel.Factory> { it.create(id) },
) {
    val document = viewModel.document
    var editor by remember { mutableStateOf<EditText?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val color = MaterialTheme.colorScheme.onSurface.toArgb()

    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        val data = viewModel.document?.content ?: return@rememberLauncherForActivityResult
        viewModel.export(uri) { writePdf(RichDoc.deserialize(data), it) }
    }
    val docx = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(DOCX)) { uri ->
        val data = viewModel.document?.content ?: return@rememberLauncherForActivityResult
        viewModel.export(uri) { writeDocx(RichDoc.deserialize(data), it) }
    }

    LaunchedEffect(viewModel.message) {
        viewModel.message?.let { snackbar.showSnackbar(it); viewModel.message = null }
    }

    fun save() {
        val text = editor?.text ?: return
        viewModel.change(content = RichDoc(text.toString(), userSpans(text)).serialize())
    }

    fun style(value: Style) {
        val view = editor ?: return
        if (toggleStyle(view, value)) save() else viewModel.message = "Select some text first"
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Document") },
                navigationIcon = { BackButton(onBack) },
                actions = {
                    TextButton(onClick = { pdf.launch("${document?.name}.pdf") }) { Text("PDF") }
                    TextButton(onClick = { docx.launch("${document?.name}.docx") }) { Text("DOCX") }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { inner ->
        if (document == null) return@Scaffold
        Column(Modifier.fillMaxSize().padding(inner).imePadding()) {
            OutlinedTextField(
                document.name, { viewModel.change(name = it) },
                label = { Text("Name") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            )
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                TextButton(onClick = { style(Style.BOLD) }) { Text("Bold") }
                TextButton(onClick = { style(Style.ITALIC) }) { Text("Italic") }
                TextButton(onClick = { editor?.let { togglePrefix(it, HEADING_PREFIX) } }) { Text("Heading") }
                TextButton(onClick = { editor?.let { togglePrefix(it, SUBHEADING_PREFIX) } }) { Text("Subheading") }
                TextButton(onClick = { editor?.let { togglePrefix(it, BULLET_PREFIX) } }) { Text("Bullet") }
                TextButton(onClick = {
                    editor?.let { e ->
                        val date = java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM))
                        e.text.insert(e.selectionStart.coerceAtLeast(0), date)
                    }
                }) { Text("Date") }
                TextButton(onClick = { editor?.let { it.onTextContextMenuItem(android.R.id.undo) } }) { Text("Undo") }
                TextButton(onClick = { editor?.let { it.onTextContextMenuItem(android.R.id.redo) } }) { Text("Redo") }
            }
            // Find & Replace
            var findText by rememberSaveable { mutableStateOf("") }
            var replaceText by rememberSaveable { mutableStateOf("") }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(horizontal = 8.dp)) {
                OutlinedTextField(value = findText, onValueChange = { findText = it }, label = { Text("Find") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = replaceText, onValueChange = { replaceText = it }, label = { Text("Replace") }, singleLine = true, modifier = Modifier.weight(1f))
                TextButton(onClick = {
                    editor?.let { e ->
                        val idx = e.text.toString().indexOf(findText, e.selectionStart, ignoreCase = true)
                        if (idx >= 0) { e.setSelection(idx, idx + findText.length) }
                        else { viewModel.message = "Not found" }
                    }
                }) { Text("Find") }
                TextButton(onClick = {
                    editor?.let { e ->
                        if (e.selectionStart != e.selectionEnd && findText.isNotEmpty()) {
                            e.text.replace(e.selectionStart, e.selectionEnd, replaceText)
                        }
                    }
                }) { Text("Replace") }
            }
            AndroidView(
                modifier = Modifier.fillMaxWidth().weight(1f).padding(horizontal = 16.dp),
                factory = { context ->
                    EditText(context).apply {
                        gravity = Gravity.TOP or Gravity.START
                        background = null
                        textSize = 16f
                        hint = "Start writing"
                        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                            InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                        // Read from the ViewModel: it has the newest text if the view is rebuilt.
                        val initial = RichDoc.deserialize(viewModel.document!!.content)
                        setText(initial.text)
                        setUserSpans(text, initial.spans)
                        styleLines(text)
                        addTextChangedListener(object : TextWatcher {
                            private var newline = -1
                            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                            override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {
                                newline = if (before == 0 && count == 1 && s[start] == '\n') start else -1
                            }
                            override fun afterTextChanged(s: Editable) {
                                val at = newline
                                newline = -1
                                // Pressing Enter on a bullet line starts the next bullet.
                                if (at >= 0) {
                                    val lineStart = s.lastIndexOf('\n', at - 1) + 1
                                    if (s.substring(lineStart, at).startsWith(BULLET_PREFIX)) {
                                        s.insert(at + 1, BULLET_PREFIX)
                                        return
                                    }
                                }
                                styleLines(s)
                                viewModel.change(content = RichDoc(s.toString(), userSpans(s)).serialize())
                            }
                        })
                        editor = this
                    }
                },
                update = { it.setTextColor(color) },
            )
            // Word count bar
            val text = editor?.text?.toString().orEmpty()
            val wc = text.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
            Text(
                "$wc words · ${text.length} chars · ${text.count { it == '\n' } + 1} lines",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
    }
}
