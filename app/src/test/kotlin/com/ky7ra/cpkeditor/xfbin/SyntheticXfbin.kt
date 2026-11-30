package com.ky7ra.cpkeditor.xfbin

import java.io.ByteArrayOutputStream

/** Builds tiny, valid XFBIN files for tests, following the layout documented on [XfbinParser]. */
class Be {
    val out = ByteArrayOutputStream()
    val size get() = out.size()
    fun u8(v: Int) = apply { out.write(v) }
    fun u16(v: Int) = apply { out.write(v shr 8); out.write(v) }
    fun u32(v: Long) = apply { u16((v shr 16).toInt() and 0xFFFF); u16((v and 0xFFFF).toInt()) }
    fun i32(v: Int) = u32(v.toLong() and 0xFFFFFFFFL)
    fun f32(v: Float) = i32(java.lang.Float.floatToIntBits(v))
    fun half(v: Float) = u16(floatToHalfBits(v))
    fun bytes(b: ByteArray) = apply { out.write(b) }
    fun ascii(s: String) = bytes(s.toByteArray(Charsets.ISO_8859_1))
    fun pad(n: Int) = apply { repeat(n) { out.write(0) } }
    fun alignTo(a: Int) = apply { while (out.size() % a != 0) out.write(0) }
    fun toByteArray(): ByteArray = out.toByteArray()
}

/** IEEE half encoder (round to nearest, no subnormal output); Float.floatToFloat16 needs JDK 20+. */
fun floatToHalfBits(v: Float): Int {
    val b = java.lang.Float.floatToIntBits(v)
    val sign = (b ushr 16) and 0x8000
    val exp = ((b ushr 23) and 0xFF) - 127 + 15
    val mant = b and 0x7FFFFF
    return when {
        v == 0f -> sign
        exp >= 31 -> sign or 0x7C00
        exp <= 0 -> sign
        else -> {
            val r = sign or (exp shl 10) or (mant shr 13)
            if ((mant and 0x1000) != 0) r + 1 else r
        }
    }
}

class SynChunk(val local: Int, val data: ByteArray, val version: Int = 122)

object SyntheticXfbin {
    private fun table(strings: List<String>): ByteArray {
        val o = ByteArrayOutputStream()
        for (s in strings) { o.write(s.toByteArray(Charsets.ISO_8859_1)); o.write(0) }
        return o.toByteArray()
    }

    /** [maps] are (type, path, name) index triples; [idx] is the whole extra-index table. */
    fun build(types: List<String>, paths: List<String>, names: List<String>, maps: List<Triple<Int, Int, Int>>, idx: List<Int>, chunks: List<SynChunk>): ByteArray {
        val t = table(types); val p = table(paths); val n = table(names)
        val body = Be()
        body.bytes(t).bytes(p).bytes(n)
        val strEnd = 0x44 + t.size + p.size + n.size
        val padN = ((strEnd + 3) and 3.inv()) - strEnd
        body.pad(padN)
        for (m in maps) body.i32(m.first).i32(m.second).i32(m.third)
        for (i in idx) body.i32(i)
        val tableSize = 0x44 - 0x1c + body.size
        val h = Be()
        h.ascii("NUCC").u32(0x79).u32(0).u32(0).i32(tableSize).u32(3).u32(0x79c800)
        h.i32(types.size).i32(t.size).i32(paths.size).i32(p.size).i32(names.size).i32(n.size)
        h.i32(maps.size).i32(maps.size * 12).i32(idx.size).u32(0)
        h.bytes(body.toByteArray())
        for (c in chunks) h.i32(c.data.size).i32(c.local).u16(c.version).u16(0).bytes(c.data)
        return h.toByteArray()
    }

    /** A param-style container: Null, Binary (u32 BE size + [payload]) and Page chunks, like the Storm 4 param files. */
    fun binaryFile(name: String, payload: ByteArray): ByteArray {
        val data = Be().i32(payload.size).bytes(payload).toByteArray()
        return build(
            types = listOf("nuccChunkNull", "nuccChunkBinary", "nuccChunkPage"),
            paths = listOf("", "bin_le/x64/$name.bin"),
            names = listOf("", name, "Page0"),
            maps = listOf(Triple(0, 0, 0), Triple(1, 1, 1), Triple(2, 0, 2)),
            idx = listOf(0, 1, 2),
            chunks = listOf(SynChunk(0, ByteArray(0)), SynChunk(1, data), SynChunk(2, pageData(3))),
        )
    }

    fun pageData(count: Int) = Be().i32(count).i32(0).toByteArray()

    /** NDP3 block with one group and one rigid mesh: a 4 vertex strip (a quad = 2 triangles). */
    fun ndp3Quad(pos: List<FloatArray>, uvType: Int = 0x12): ByteArray {
        val vc = pos.size
        val stride = 12 + 8 + 4 + 4 * (uvType shr 4)
        val strip = (0 until vc).toList()
        val polyBytes = ((strip.size * 2 + 15) / 16) * 16
        val vertBytes = ((vc * stride + 15) / 16) * 16
        val total = 0x90 + polyBytes + vertBytes
        val b = Be()
        b.ascii("NDP3").i32(total).u16(0x200).u16(1).u16(0).u16(0)
        b.i32(0x60).i32(polyBytes).i32(vertBytes).i32(0)
        repeat(4) { b.f32(0f) }
        // group
        repeat(4) { b.f32(0f) }; repeat(4) { b.f32(0f) }; b.i32(0).i32(0).u16(0xFFFF).u16(1).i32(0x60)
        // mesh header
        b.i32(0).i32(0).i32(0).u16(vc).u8(0x06).u8(uvType)
        repeat(4) { b.i32(0) }
        b.u16(strip.size).u8(0).u8(0).i32(0).i32(0).i32(0)
        for (i in strip) b.u16(i)
        b.pad(polyBytes - strip.size * 2)
        for (p in pos) {
            b.f32(p[0]).f32(p[1]).f32(p[2])
            b.half(0f).half(0f).half(1f).half(0f)
            b.u8(255).u8(255).u8(255).u8(255)
            repeat(uvType shr 4) { b.half(p[0]).half(p[1]) }
        }
        b.pad(vertBytes - vc * stride)
        return b.toByteArray()
    }

    fun modelChunkData(ndp3: ByteArray, bone: Int, materialLocalRefs: List<Int>): ByteArray {
        val b = Be()
        b.u16(1).u16(0x36).u16(0).u16(0x0803).i32(0).i32(2).i32(0).i32(bone).i32(ndp3.size)
        b.bytes(ndp3)
        b.u16(materialLocalRefs.size)
        for (r in materialLocalRefs) b.i32(r)
        return b.toByteArray()
    }

    /** One page: Null, Model, Page. */
    fun singleModelFile(pos: List<FloatArray>, bone: Int = 0): ByteArray {
        val types = listOf("nuccChunkNull", "nuccChunkPage", "nuccChunkModel")
        val maps = listOf(Triple(0, 0, 0), Triple(2, 0, 1), Triple(1, 0, 2))
        val ndp = ndp3Quad(pos)
        return build(
            types, listOf(""), listOf("", "quad", "Page0"), maps, listOf(0, 1, 2),
            listOf(SynChunk(0, ByteArray(0)), SynChunk(1, modelChunkData(ndp, bone, listOf(0))), SynChunk(2, pageData(3))),
        )
    }
}
