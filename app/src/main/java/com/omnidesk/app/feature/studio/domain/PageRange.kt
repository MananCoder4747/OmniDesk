package com.omnidesk.app.feature.studio.domain

/** Parses "1-3, 5" into zero-based page indexes in the order typed. Null if anything is invalid. */
fun parsePageRange(text: String, pageCount: Int): List<Int>? {
    val pages = mutableListOf<Int>()
    for (part in text.split(',')) {
        val bounds = part.split('-').map { it.trim().toIntOrNull() ?: return null }
        if (bounds.size > 2) return null
        val first = bounds.first()
        val last = bounds.last()
        if (first < 1 || last > pageCount || first > last) return null
        for (page in first..last) pages += page - 1
    }
    return pages.distinct()
}
