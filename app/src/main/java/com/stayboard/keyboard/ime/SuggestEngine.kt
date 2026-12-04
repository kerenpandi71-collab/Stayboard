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
        val scored = ArrayList<Triple<Int, Int, String>>()
        for (entry in entries) {
            val distance = boundedDistance(query, entry.word, MAX_DISTANCE) ?: continue
            val prefixPenalty = if (entry.word.startsWith(query)) 0 else 1
            val lengthPenalty = kotlin.math.abs(entry.word.length - query.length)
            scored.add(Triple(distance * 2 + prefixPenalty + lengthPenalty, entry.rank, entry.word))
        }
        scored.sortWith(compareBy({ it.first }, { it.second }))
        val results = ArrayList<String>()
        for (item in scored) {
            if (results.size >= maxResults) break
            if (!results.contains(item.third)) results.add(item.third)
        }
        return results
    }

    fun bestCorrection(input: String): String? {
        val query = input.trim().lowercase()
        if (query.length < 3 || isKnown(query)) return null
        val limit = if (query.length <= 4) 1 else 2
        val first = query[0]
        var best: Pair<Int, String>? = null
        for (entry in entries) {
            val word = entry.word
            if (word.isEmpty() || word[0] != first) continue
            val distance = boundedDistance(query, word, limit) ?: continue
            val score = distance * 10000 +
                kotlin.math.abs(word.length - query.length) * 100 +
                entry.rank
            if (best == null || score < best.first) best = score to word
        }
        return best?.second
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
