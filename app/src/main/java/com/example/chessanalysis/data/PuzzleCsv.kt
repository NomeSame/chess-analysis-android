package com.example.chessanalysis.data

/** Line format of the Lichess puzzle CSV: id, FEN, moves, rating, …, themes (8th), …, openings. */
internal object PuzzleCsv {
    const val HEADER_PREFIX = "PuzzleId,FEN,Moves,Rating"

    /** The fields a selection filters on, read without materialising the rest of the line. */
    class Summary(val id: String, val rating: Int, val themes: List<String>)

    fun parseLine(line: String): Puzzle? {
        val parts = fields(line)
        if (parts.size < 9) return null
        val rating = parts[3].toIntOrNull() ?: return null
        return Puzzle(
            id = parts[0], fen = parts[1], solutionUci = words(parts[2]), rating = rating,
            themes = words(parts[7]), openingTags = parts.getOrElse(9) { "" }
        )
    }

    /** Null for unreadable lines and for ratings outside [ratings] (checked before anything else). */
    fun summary(line: String, ratings: IntRange): Summary? {
        if ('"' in line) return parseLine(line)?.takeIf { it.rating in ratings }
            ?.let { Summary(it.id, it.rating, it.themes) }
        // commas[i] ends field i.
        val commas = IntArray(8)
        var from = 0
        for (i in commas.indices) {
            commas[i] = line.indexOf(',', from)
            if (commas[i] < 0) return null
            from = commas[i] + 1
            if (i == 3) {
                val rating = line.substring(commas[2] + 1, commas[3]).toIntOrNull() ?: return null
                if (rating !in ratings) return null
            }
        }
        return Summary(
            id = line.substring(0, commas[0]),
            rating = line.substring(commas[2] + 1, commas[3]).toInt(),
            themes = words(line.substring(commas[6] + 1, commas[7]))
        )
    }

    private fun words(field: String): List<String> = field.split(' ').filter { it.isNotBlank() }

    private fun fields(line: String): List<String> {
        if ('"' !in line) return line.split(',')
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        for (c in line) {
            when {
                c == '"' -> inQuotes = !inQuotes
                c == ',' && !inQuotes -> {
                    result.add(current.toString())
                    current.clear()
                }
                else -> current.append(c)
            }
        }
        result.add(current.toString())
        return result
    }
}
