package com.stayboard

import android.graphics.PointF
import kotlin.math.hypot
import kotlin.math.ln

/**
 * Pengenal gesture typing sederhana (mirip SHARK2): jalur jari dibandingkan dengan
 * jalur ideal tiap kata (titik tengah tombol hurufnya), lalu digabung dengan frekuensi kata.
 */
class GestureDecoder(private val dict: Dictionary) {

    fun decode(trail: List<PointF>, centers: Map<Char, PointF>, keyW: Float, limit: Int): List<String> {
        if (!dict.ready || trail.size < 2 || centers.isEmpty()) return emptyList()
        val start = trail.first()
        val end = trail.last()
        val startKeys = near(start, centers, keyW * 1.05f)
        val endKeys = near(end, centers, keyW * 1.05f).toSet()
        val pathLen = length(trail)
        val user = resample(trail, N)
        val radius = keyW * 1.25f

        val results = ArrayList<Pair<String, Double>>()
        for (c in startKeys) {
            for (w in dict.wordsStartingWith(c)) {
                if (w.length < 2 || w.last() !in endKeys) continue
                val ideal = idealPath(w, centers) ?: continue
                val il = length(ideal)
                if (il > pathLen * 1.7f + keyW || il < pathLen * 0.45f - keyW) continue
                if (!alongPath(ideal, trail, radius)) continue
                val d = meanDistance(user, resample(ideal, N)) / keyW
                val s = d * 3.2 - ln(1.0 + dict.score(w)) * 0.28
                results.add(w to s)
            }
        }
        return results.sortedBy { it.second }.take(limit).map { it.first }
    }

    private fun near(p: PointF, centers: Map<Char, PointF>, r: Float): List<Char> {
        val list = centers.filter { hypot(it.value.x - p.x, it.value.y - p.y) <= r }.keys.toMutableList()
        if (list.isEmpty()) centers.minByOrNull { hypot(it.value.x - p.x, it.value.y - p.y) }?.let { list.add(it.key) }
        return list
    }

    private fun idealPath(w: String, centers: Map<Char, PointF>): List<PointF>? {
        val pts = ArrayList<PointF>()
        var last: Char? = null
        for (ch in w) {
            if (ch == '\'' || ch == '-') continue
            if (ch == last) continue
            pts.add(centers[ch] ?: return null)
            last = ch
        }
        return if (pts.isEmpty()) null else pts
    }

    /** Setiap huruf kata harus dilewati jalur jari, berurutan. */
    private fun alongPath(ideal: List<PointF>, trail: List<PointF>, r: Float): Boolean {
        var idx = 0
        for ((n, p) in ideal.withIndex()) {
            if (n == ideal.size - 1) return hypot(trail.last().x - p.x, trail.last().y - p.y) <= r
            var found = -1
            var j = idx
            while (j < trail.size) {
                if (hypot(trail[j].x - p.x, trail[j].y - p.y) <= r) {
                    found = j
                    break
                }
                j++
            }
            if (found < 0) return false
            idx = found
        }
        return true
    }

    private fun length(pts: List<PointF>): Float {
        var l = 0f
        for (i in 1 until pts.size) l += hypot(pts[i].x - pts[i - 1].x, pts[i].y - pts[i - 1].y)
        return l
    }

    private fun resample(pts: List<PointF>, n: Int): List<PointF> {
        if (pts.size == 1) return List(n) { PointF(pts[0].x, pts[0].y) }
        val total = length(pts)
        if (total <= 0f) return List(n) { PointF(pts[0].x, pts[0].y) }
        val step = total / (n - 1)
        val out = ArrayList<PointF>(n)
        out.add(PointF(pts[0].x, pts[0].y))
        var acc = 0f
        var prev = PointF(pts[0].x, pts[0].y)
        var i = 1
        while (i < pts.size && out.size < n) {
            val cur = pts[i]
            val d = hypot(cur.x - prev.x, cur.y - prev.y)
            if (acc + d >= step && d > 0f) {
                val t = (step - acc) / d
                val q = PointF(prev.x + t * (cur.x - prev.x), prev.y + t * (cur.y - prev.y))
                out.add(q)
                prev = q
                acc = 0f
            } else {
                acc += d
                prev = PointF(cur.x, cur.y)
                i++
            }
        }
        while (out.size < n) out.add(PointF(pts.last().x, pts.last().y))
        return out
    }

    private fun meanDistance(a: List<PointF>, b: List<PointF>): Double {
        var s = 0.0
        for (i in a.indices) s += hypot((a[i].x - b[i].x).toDouble(), (a[i].y - b[i].y).toDouble())
        return s / a.size
    }

    companion object {
        private const val N = 48
    }
}
