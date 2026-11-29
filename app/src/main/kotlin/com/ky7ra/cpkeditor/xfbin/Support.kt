package com.ky7ra.cpkeditor.xfbin

/** Failure classes shown to the user; the names match the messages requested for the previewer. */
enum class XfbinErrorKind(val title: String) {
    UNSUPPORTED_STRUCTURE("Unsupported XFBIN structure"),
    UNKNOWN_CHUNK("Unknown chunk"),
    INVALID_VERTEX_BUFFER("Invalid vertex buffer"),
    INVALID_INDEX_BUFFER("Invalid index buffer"),
    MISSING_TEXTURE("Missing texture"),
    UNSUPPORTED_COMPRESSION("Unsupported compression"),
    UNSUPPORTED_FORMAT("Unsupported format"),
}

/** Thrown for structures that cannot be read; callers decide whether the rest can still be shown. */
class XfbinException(val kind: XfbinErrorKind, message: String) : Exception(message)

/** One thing worth telling the user (and the debug report) about. */
class XfbinIssue(val kind: XfbinErrorKind, val where: String, val detail: String, val fatal: Boolean = false) {
    override fun toString(): String = "[${kind.title}] $where: $detail"
}

/** Collects issues and free-form notes while a file is loaded. Not thread safe on purpose. */
class XfbinReport {
    val issues = ArrayList<XfbinIssue>()
    val notes = ArrayList<String>()

    fun issue(kind: XfbinErrorKind, where: String, detail: String, fatal: Boolean = false) {
        issues.add(XfbinIssue(kind, where, detail, fatal))
    }

    fun note(text: String) {
        notes.add(text)
    }
}

/**
 * Bounds-checked big-endian reader. Every access validates the range and throws
 * [XfbinException] instead of an index error, so hostile or truncated files cannot crash the app.
 */
class Bin(val data: ByteArray) {
    val size: Int get() = data.size

    private fun need(o: Int, n: Int) {
        if (o < 0 || n < 0 || o.toLong() + n > data.size) {
            throw XfbinException(XfbinErrorKind.UNSUPPORTED_STRUCTURE, "read of $n bytes at 0x${o.toString(16)} is outside the data (size 0x${data.size.toString(16)})")
        }
    }

    fun has(o: Int, n: Int): Boolean = o >= 0 && n >= 0 && o.toLong() + n <= data.size

    fun u8(o: Int): Int { need(o, 1); return data[o].toInt() and 0xFF }
    fun u16(o: Int): Int { need(o, 2); return (u8(o) shl 8) or u8(o + 1) }
    fun u32(o: Int): Long { need(o, 4); return (u16(o).toLong() shl 16) or u16(o + 2).toLong() }

    /** A u32 that must fit a non-negative Int (offsets and sizes). */
    fun int(o: Int): Int {
        val v = u32(o)
        if (v > Int.MAX_VALUE) throw XfbinException(XfbinErrorKind.UNSUPPORTED_STRUCTURE, "value 0x${v.toString(16)} at 0x${o.toString(16)} is too large")
        return v.toInt()
    }

    fun f32(o: Int): Float = java.lang.Float.intBitsToFloat(u32(o).toInt())

    fun half(o: Int): Float = halfToFloat(u16(o))

    fun ascii(o: Int, n: Int): String {
        need(o, n)
        val sb = StringBuilder(n)
        for (i in 0 until n) sb.append((data[o + i].toInt() and 0xFF).toChar())
        return sb.toString()
    }

    /** Finds [magic] (ASCII) starting at [from], searching at most [limit] bytes; -1 when absent. */
    fun find(magic: String, from: Int, limit: Int): Int {
        val end = minOf(data.size - magic.length, from + limit)
        var o = from
        while (o <= end) {
            var ok = true
            for (i in magic.indices) if ((data[o + i].toInt() and 0xFF) != magic[i].code) { ok = false; break }
            if (ok) return o
            o++
        }
        return -1
    }

    companion object {
        /** IEEE 754 half precision to single precision. */
        fun halfToFloat(h: Int): Float {
            val sign = (h shr 15) and 1
            val exp = (h shr 10) and 0x1F
            val man = h and 0x3FF
            val v = when (exp) {
                0 -> if (man == 0) 0f else man * (1f / 16384f / 1024f) * 1f
                31 -> if (man == 0) Float.POSITIVE_INFINITY else Float.NaN
                else -> Math.scalb(1f + man / 1024f, exp - 15)
            }
            return if (sign == 1) -v else v
        }
    }
}
