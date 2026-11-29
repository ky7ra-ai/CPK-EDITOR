package com.ky7ra.cpkeditor.xfbin

/** Turns parsed buffers into drawable data and does the geometry maths (kept free of any GL code). */
object MeshBuilder {

    /**
     * Converts a strip with 0xFFFF restarts into a triangle list. Degenerate triangles (repeated index) are skipped
     * and triangles with an index >= [vertexCount] are dropped and counted.
     */
    fun stripToTriangles(strip: IntArray, vertexCount: Int): Pair<IntArray, Int> {
        val out = IntArray(strip.size * 3)
        var n = 0
        var dropped = 0
        var run = 0
        for (i in strip.indices) {
            val v = strip[i]
            if (v == 0xFFFF) { run = 0; continue }
            if (run >= 2) {
                val a = strip[i - 2]; val b = strip[i - 1]
                val even = (run - 2) % 2 == 0
                val t0 = if (even) a else b
                val t1 = if (even) b else a
                if (t0 != t1 && t1 != v && t0 != v) {
                    if (t0 >= vertexCount || t1 >= vertexCount || v >= vertexCount) {
                        dropped++
                    } else {
                        out[n++] = t0; out[n++] = t1; out[n++] = v
                    }
                }
            }
            run++
        }
        return out.copyOf(n) to dropped
    }

    /** Applies a column-major 4x4 to [p] (3 floats per vertex), in place. */
    fun transformPoints(p: FloatArray, m: FloatArray) {
        var i = 0
        while (i < p.size) {
            val x = p[i]; val y = p[i + 1]; val z = p[i + 2]
            p[i] = m[0] * x + m[4] * y + m[8] * z + m[12]
            p[i + 1] = m[1] * x + m[5] * y + m[9] * z + m[13]
            p[i + 2] = m[2] * x + m[6] * y + m[10] * z + m[14]
            i += 3
        }
    }

    /** Applies only the rotation/scale part of [m] to direction vectors and renormalises them. */
    fun transformNormals(n: FloatArray, m: FloatArray) {
        var i = 0
        while (i < n.size) {
            val x = n[i]; val y = n[i + 1]; val z = n[i + 2]
            var nx = m[0] * x + m[4] * y + m[8] * z
            var ny = m[1] * x + m[5] * y + m[9] * z
            var nz = m[2] * x + m[6] * y + m[10] * z
            val len = Math.sqrt((nx * nx + ny * ny + nz * nz).toDouble()).toFloat()
            if (len > 1e-8f) { nx /= len; ny /= len; nz /= len }
            n[i] = nx; n[i + 1] = ny; n[i + 2] = nz
            i += 3
        }
    }

    /** The files are Z-up (3ds Max); the viewer is Y-up. (x, y, z) -> (x, z, -y) is a pure rotation. */
    fun zUpToYUp(p: FloatArray) {
        var i = 0
        while (i < p.size) {
            val y = p[i + 1]; val z = p[i + 2]
            p[i + 1] = z
            p[i + 2] = -y
            i += 3
        }
    }

    /** minX, minY, minZ, maxX, maxY, maxZ over several point arrays; null when there are no points. */
    fun bounds(arrays: List<FloatArray>): FloatArray? {
        val r = floatArrayOf(Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
        var any = false
        for (a in arrays) {
            var i = 0
            while (i < a.size) {
                for (k in 0..2) {
                    val v = a[i + k]
                    if (v < r[k]) r[k] = v
                    if (v > r[3 + k]) r[3 + k] = v
                }
                any = true
                i += 3
            }
        }
        return if (any) r else null
    }

    /** Like [bounds] but trimmed to the [trim]..(1-[trim]) quantile per axis. */
    fun robustBounds(arrays: List<FloatArray>, trim: Float = 0.005f): FloatArray? {
        val total = arrays.sumOf { it.size / 3 }
        if (total == 0) return null
        val axis = Array(3) { FloatArray(total) }
        var n = 0
        for (a in arrays) {
            var i = 0
            while (i < a.size) { axis[0][n] = a[i]; axis[1][n] = a[i + 1]; axis[2][n] = a[i + 2]; n++; i += 3 }
        }
        val lo = (total * trim).toInt().coerceIn(0, total - 1)
        val hi = (total - 1 - lo).coerceIn(lo, total - 1)
        val r = FloatArray(6)
        for (k in 0..2) { axis[k].sort(); r[k] = axis[k][lo]; r[3 + k] = axis[k][hi] }
        return r
    }
}
