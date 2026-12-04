package com.stayboard.keyboard.ime

class SuggestEngine(rawWords: List<String>) {

    private data class Entry(val word: String, val rank: Int)

    private val entries: List<Entry>
    private val known: HashSet<String>

    init {
        val seen = HashSet<String>()
        val list = ArrayList<Entry>()
        for (raw in rawWords) {
            val word = raw.trim().lowercase()
            if (word.isEmpty() || !seen.add(word)) continue
            list.add(Entry(word, list.size))
        }
        entries = list
        known = HashSet(seen)
    }

    fun isKnown(word: String): Boolean = known.contains(word.lowercase())

    fun suggest(input: String, maxResults: Int): List<String> {
        val query = input.trim().lowercase()
        if (query.length < 2) return emptyList()

        val results = ArrayList<String>()

        for (entry in entries) {
            if (entry.word.startsWith(query)) {
                if (!results.contains(entry.word)) results.add(entry.word)
                if (results.size >= maxResults) return results
            }
        }

        val scored = ArrayList<Triple<Int, Int, String>>()
        for (entry in entries) {
            if (entry.word.startsWith(query)) continue
            val distance = boundedDistance(query, entry.word, MAX_DISTANCE) ?: continue
            val lengthPenalty = kotlin.math.abs(entry.word.length - query.length)
            scored.add(Triple(distance * 2 + lengthPenalty, entry.rank, entry.word))
        }
        scored.sortWith(compareBy({ it.first }, { it.second }))
        for (item in scored) {
            if (results.size >= maxResults) break
            if (!results.contains(item.third)) results.add(item.third)
        }
        return results
    }

    private fun boundedDistance(a: String, b: String, limit: Int): Int? {
        if (kotlin.math.abs(a.length - b.length) > limit) return null
        var previous = IntArray(b.length + 1) { it }
        val current = IntArray(b.length + 1)
        for (i in 1..a.length) {
            current[0] = i
            var rowMin = current[0]
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(
                    previous[j] + 1,
                    current[j - 1] + 1,
                    previous[j - 1] + cost
                )
                if (current[j] < rowMin) rowMin = current[j]
            }
            if (rowMin > limit) return null
            System.arraycopy(current, 0, previous, 0, current.size)
        }
        return if (previous[b.length] <= limit) previous[b.length] else null
    }

    private companion object {
        const val MAX_DISTANCE = 2
    }
}
