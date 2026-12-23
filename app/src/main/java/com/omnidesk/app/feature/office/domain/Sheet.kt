package com.omnidesk.app.feature.office.domain

const val MAX_COLUMNS = 26
const val MAX_ROWS = 500

data class CellRef(val row: Int, val col: Int) {
    val name: String get() = "${'A' + col}${row + 1}"

    companion object {
        fun parse(text: String): CellRef? {
            val match = Regex("([A-Z])([1-9][0-9]{0,2})").matchEntire(text) ?: return null
            return CellRef(match.groupValues[2].toInt() - 1, match.groupValues[1][0] - 'A')
        }
    }
}

data class Sheet(val rows: Int = 30, val cols: Int = 8, val cells: Map<CellRef, String> = emptyMap()) {
    fun set(ref: CellRef, value: String): Sheet {
        val clean = value.replace('\n', ' ').replace('\t', ' ')
        return copy(cells = if (clean.isEmpty()) cells - ref else cells + (ref to clean))
    }

    fun serialize(): String = buildString {
        append("$rows\t$cols")
        cells.forEach { (ref, value) -> append("\n${ref.name}\t$value") }
    }

    companion object {
        fun deserialize(text: String): Sheet {
            val lines = text.split('\n')
            val size = lines.first().split('\t')
            val cells = lines.drop(1).mapNotNull { line ->
                val ref = CellRef.parse(line.substringBefore('\t')) ?: return@mapNotNull null
                ref to line.substringAfter('\t')
            }.toMap()
            return Sheet(size.getOrNull(0)?.toIntOrNull() ?: 30, size.getOrNull(1)?.toIntOrNull() ?: 8, cells)
        }
    }
}
