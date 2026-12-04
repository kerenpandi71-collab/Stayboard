package com.stayboard

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.io.File
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Kamus Indonesia + Inggris (assets/dict.tsv) ditambah kata & pasangan kata yang dipelajari
 * dari ketikanmu. Dipakai untuk saran kata, autocorrect, prediksi kata berikutnya, dan gesture.
 */
class Dictionary(private val ctx: Context) {

    @Volatile
    var ready = false
        private set

    private var freq: HashMap<String, Int> = HashMap()
    private var sorted: Array<String> = emptyArray()
    private var byFirst: Map<Char, List<String>> = emptyMap()
    val user = UserDict(ctx)

    fun loadAsync() {
        Thread {
            try {
                val map = HashMap<String, Int>(80_000)
                ctx.assets.open("dict.tsv").bufferedReader().useLines { lines ->
                    for (line in lines) {
                        val tab = line.indexOf('\t')
                        if (tab <= 0) continue
                        map[line.substring(0, tab)] = line.substring(tab + 1).toIntOrNull() ?: 1
                    }
                }
                val keys = map.keys.toTypedArray()
                keys.sort()
                val first = HashMap<Char, ArrayList<String>>()
                for (w in keys) first.getOrPut(w[0]) { ArrayList() }.add(w)
                freq = map
                sorted = keys
                byFirst = first
                ready = true
            } catch (_: Exception) {
            }
        }.apply { priority = Thread.MIN_PRIORITY }.start()
    }

    /** Kata kamusmu dianggap dikenal setelah diketik minimal 2 kali (atau dipilih langsung). */
    fun isKnown(word: String): Boolean {
        val w = word.lowercase()
        return freq.containsKey(w) || user.count(w) >= 2
    }

    /** Skor gabungan: frekuensi kamus + bonus kata yang sering kamu ketik. */
    fun score(word: String): Double {
        val w = word.lowercase()
        return (freq[w] ?: 0) + user.count(w) * 3000.0
    }

    fun wordsStartingWith(c: Char): List<String> {
        val base = byFirst[c] ?: emptyList()
        val extra = user.words().filter { it.isNotEmpty() && it[0] == c && !freq.containsKey(it) && user.count(it) >= 2 }
        return if (extra.isEmpty()) base else base + extra
    }

    // ------------------------------------------------------------ completions

    fun completions(prefix: String, prev: String?, limit: Int): List<String> {
        val p = prefix.lowercase()
        if (p.isEmpty()) return emptyList()
        val scores = HashMap<String, Double>()
        if (ready) {
            var i = lowerBound(p)
            var scanned = 0
            while (i < sorted.size && scanned < 6000 && sorted[i].startsWith(p)) {
                val w = sorted[i]
                if (w.length > p.length) scores[w] = (freq[w] ?: 0).toDouble()
                i++
                scanned++
            }
        }
        for (w in user.words()) {
            if (w.length > p.length && w.startsWith(p) && user.count(w) >= 2) scores[w] = (scores[w] ?: 0.0) + user.count(w) * 3000.0
        }
        if (prev != null) {
            for ((w, c) in user.nextOf(prev)) if (w.length > p.length && w.startsWith(p)) {
                scores[w] = (scores[w] ?: 0.0) + c * 20000.0
            }
        }
        return scores.entries.sortedByDescending { it.value }.take(limit).map { matchCase(prefix, it.key) }
    }

    private fun lowerBound(p: String): Int {
        var lo = 0
        var hi = sorted.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (sorted[mid] < p) lo = mid + 1 else hi = mid
        }
        return lo
    }

    // ------------------------------------------------------------ autocorrect

    class Correction(val word: String, val cost: Double)

    /**
     * Kandidat koreksi untuk kata yang tidak dikenal, memakai jarak edit dengan bobot
     * kedekatan tombol QWERTY (salah pencet tombol sebelah dianggap lebih wajar).
     */
    fun corrections(typed: String, limit: Int): List<Correction> {
        if (!ready) return emptyList()
        val w = typed.lowercase()
        if (w.length < 2 || isKnown(w) || !w.all { it in 'a'..'z' || it == '\'' }) return emptyList()
        val best = HashMap<String, Double>()
        val first = edits(w, full = true)
        for ((e, cost) in first) consider(e, cost, best)
        if (w.length >= 4) {
            val cheap = edits(w, full = false)
            for ((e1, c1) in cheap) for ((e2, c2) in edits(e1, full = false)) consider(e2, c1 + c2, best)
        }
        return best.entries
            .map { Correction(matchCase(typed, it.key), it.value) to (ln(1.0 + score(it.key)) - it.value * 2.6) }
            .sortedByDescending { it.second }
            .take(limit)
            .map { it.first }
    }

    private fun consider(e: String, cost: Double, best: HashMap<String, Double>) {
        if (e.isEmpty() || !isKnown(e)) return
        val old = best[e]
        if (old == null || cost < old) best[e] = cost
    }

    /** Edit satu langkah. full=false hanya hapus, tukar, dan ganti dengan tombol tetangga. */
    private fun edits(w: String, full: Boolean): List<Pair<String, Double>> {
        val out = ArrayList<Pair<String, Double>>()
        for (i in w.indices) {
            out.add(w.removeRange(i, i + 1) to (if (i > 0 && w[i] == w[i - 1]) 0.5 else 1.15))
            if (i + 1 < w.length) {
                val ch = w.toCharArray()
                val t = ch[i]; ch[i] = ch[i + 1]; ch[i + 1] = t
                out.add(String(ch) to 0.8)
            }
            val near = NEIGHBORS[w[i]] ?: ""
            val subs = if (full) ALPHABET else near
            for (c in subs) {
                if (c == w[i]) continue
                out.add(w.substring(0, i) + c + w.substring(i + 1) to (if (c in near) 0.55 else 1.0))
            }
        }
        if (full) {
            for (i in 0..w.length) for (c in ALPHABET) {
                val doubled = (i > 0 && w[i - 1] == c) || (i < w.length && w[i] == c)
                out.add(w.substring(0, i) + c + w.substring(i) to (if (doubled) 0.6 else 0.9))
            }
        }
        return out
    }

    // ------------------------------------------------------------ next word

    fun predictions(prev: String, limit: Int): List<String> {
        val p = prev.lowercase()
        val scores = LinkedHashMap<String, Double>()
        for ((w, c) in user.nextOf(p)) scores[w] = c * 10.0
        SEED[p]?.forEachIndexed { i, w -> scores[w] = (scores[w] ?: 0.0) + (5 - i).coerceAtLeast(1) }
        return scores.entries.sortedByDescending { it.value }.take(limit).map { it.key }
    }

    fun learn(word: String, prev: String?, strong: Boolean = false) {
        val w = word.lowercase()
        if (w.length < 2 || !w.all { it.isLetter() || it == '\'' || it == '-' }) return
        user.addWord(w)
        if (strong && user.count(w) < 2) user.addWord(w)
        if (prev != null) user.addPair(prev.lowercase(), w)
    }

    companion object {
        private const val ALPHABET = "abcdefghijklmnopqrstuvwxyz"
        private val ROWS = listOf("qwertyuiop" to 0f, "asdfghjkl" to 0.5f, "zxcvbnm" to 1.5f)

        /** Tombol yang bersebelahan di QWERTY. */
        val NEIGHBORS: Map<Char, String> = run {
            val pos = HashMap<Char, Pair<Float, Float>>()
            ROWS.forEachIndexed { r, (row, off) -> row.forEachIndexed { i, c -> pos[c] = (i + off) to r.toFloat() } }
            pos.mapValues { (c, p) ->
                pos.filter { (o, q) ->
                    o != c && sqrt((p.first - q.first) * (p.first - q.first) + (p.second - q.second) * (p.second - q.second)) < 1.3f
                }.keys.joinToString("")
            }
        }

        fun matchCase(typed: String, w: String): String = when {
            typed.isEmpty() -> w
            typed.length > 1 && typed.all { !it.isLetter() || it.isUpperCase() } -> w.uppercase()
            typed[0].isUpperCase() -> w.replaceFirstChar { it.uppercase() }
            else -> w
        }

        /** Pasangan kata umum supaya prediksi sudah berguna sebelum keyboard belajar. */
        private val SEED: Map<String, List<String>> = mapOf(
            "terima" to listOf("kasih"),
            "makasih" to listOf("ya", "banyak", "kak"),
            "kasih" to listOf("ya", "banyak", "tahu"),
            "selamat" to listOf("pagi", "malam", "siang", "sore", "datang"),
            "apa" to listOf("kabar", "itu", "aja"),
            "lagi" to listOf("apa", "di", "dimana"),
            "sama" to listOf("sama", "aja", "kamu"),
            "aku" to listOf("mau", "juga", "lagi", "udah"),
            "saya" to listOf("mau", "sudah", "juga"),
            "kamu" to listOf("lagi", "dimana", "udah", "mau"),
            "mau" to listOf("ke", "makan", "pergi", "tanya"),
            "nggak" to listOf("apa", "bisa", "ada", "tahu"),
            "gak" to listOf("apa", "bisa", "papa", "ada"),
            "tidak" to listOf("apa", "ada", "bisa"),
            "hati" to listOf("hati"),
            "sampai" to listOf("jumpa", "ketemu", "nanti"),
            "di" to listOf("mana", "rumah", "sini", "jalan"),
            "ke" to listOf("mana", "sini", "rumah"),
            "udah" to listOf("makan", "sampai", "tidur"),
            "good" to listOf("morning", "night", "luck"),
            "thank" to listOf("you"),
            "thanks" to listOf("for", "a"),
            "how" to listOf("are", "about", "much"),
            "are" to listOf("you"),
            "i" to listOf("am", "don't", "think", "will"),
            "i'm" to listOf("not", "going", "so"),
            "see" to listOf("you"),
            "of" to listOf("the", "course"),
            "in" to listOf("the", "a"),
            "on" to listOf("the", "my"),
            "what" to listOf("is", "are", "do"),
        )
    }
}

/** Kata & pasangan kata yang dipelajari, disimpan ke file teks secara tertunda. */
class UserDict(ctx: Context) {
    private val file = File(ctx.filesDir, "user_words.tsv")
    private val words = HashMap<String, Int>()
    private val pairs = HashMap<String, HashMap<String, Int>>()
    private val handler = Handler(Looper.getMainLooper())
    private val saver = Runnable { save() }

    init {
        load()
        migrateOldPrefs(ctx)
    }

    fun count(w: String) = words[w] ?: 0
    fun words(): Set<String> = words.keys
    fun nextOf(prev: String): Map<String, Int> = pairs[prev] ?: emptyMap()

    fun addWord(w: String) {
        words[w] = (words[w] ?: 0) + 1
        scheduleSave()
    }

    fun addPair(prev: String, next: String) {
        val m = pairs.getOrPut(prev) { HashMap() }
        m[next] = (m[next] ?: 0) + 1
        scheduleSave()
    }

    fun clearMemory() {
        words.clear()
        pairs.clear()
    }

    private fun scheduleSave() {
        handler.removeCallbacks(saver)
        handler.postDelayed(saver, 3000L)
    }

    fun flush() {
        handler.removeCallbacks(saver)
        save()
    }

    private fun load() {
        if (!file.exists()) return
        try {
            file.forEachLine { line ->
                val p = line.split('\t')
                when {
                    p.size == 3 && p[0] == "u" -> words[p[1]] = p[2].toIntOrNull() ?: 1
                    p.size == 4 && p[0] == "b" -> pairs.getOrPut(p[1]) { HashMap() }[p[2]] = p[3].toIntOrNull() ?: 1
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun save() {
        try {
            // Batasi ukuran: buang pasangan yang jarang dipakai bila terlalu banyak.
            if (pairs.values.sumOf { it.size } > 20000) {
                for (m in pairs.values) m.entries.removeAll { it.value < 2 }
                pairs.entries.removeAll { it.value.isEmpty() }
            }
            val sb = StringBuilder()
            for ((w, c) in words) sb.append("u\t").append(w).append('\t').append(c).append('\n')
            for ((p, m) in pairs) for ((n, c) in m) sb.append("b\t").append(p).append('\t').append(n).append('\t').append(c).append('\n')
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(sb.toString())
            tmp.renameTo(file)
        } catch (_: Exception) {
        }
    }

    private fun migrateOldPrefs(ctx: Context) {
        val sp = ctx.getSharedPreferences("stayboard_words", Context.MODE_PRIVATE)
        val all = sp.all
        if (all.isEmpty()) return
        for ((k, v) in all) if (v is Int) words[k] = (words[k] ?: 0) + v
        sp.edit().clear().apply()
        save()
    }

    companion object {
        fun deleteAll(ctx: Context) {
            File(ctx.filesDir, "user_words.tsv").delete()
            ctx.getSharedPreferences("stayboard_words", Context.MODE_PRIVATE).edit().clear().apply()
        }
    }
}
