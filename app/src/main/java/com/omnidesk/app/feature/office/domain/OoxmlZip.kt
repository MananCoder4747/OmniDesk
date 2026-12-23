package com.omnidesk.app.feature.office.domain

import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private const val HEADER = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>"""

internal fun writeZip(out: OutputStream, parts: Map<String, String>) {
    ZipOutputStream(out).use { zip ->
        parts.forEach { (name, xml) ->
            zip.putNextEntry(ZipEntry(name))
            zip.write((HEADER + xml).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
    }
}

/** Escapes text and drops the control characters XML does not allow. */
internal fun xmlEscape(text: String): String = text
    .filter { it >= ' ' || it == '\t' }
    .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

internal const val REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
internal const val PKG = "http://schemas.openxmlformats.org/package/2006"
