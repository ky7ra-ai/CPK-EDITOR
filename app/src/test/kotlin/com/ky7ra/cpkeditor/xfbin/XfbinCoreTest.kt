package com.ky7ra.cpkeditor.xfbin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class XfbinCoreTest {
    private val quad = listOf(
        floatArrayOf(0f, 0f, 0f), floatArrayOf(1f, 0f, 0f), floatArrayOf(0f, 0f, 1f), floatArrayOf(1f, 0f, 1f),
    )

    @Test fun halfFloatsDecode() {
        assertEquals(1f, Bin.halfToFloat(0x3C00), 0f)
        assertEquals(-2f, Bin.halfToFloat(0xC000), 0f)
        assertEquals(0.5f, Bin.halfToFloat(0x3800), 0f)
        assertEquals(0f, Bin.halfToFloat(0), 0f)
        assertEquals(5.9604645e-8f, Bin.halfToFloat(1), 1e-12f)
        assertTrue(Bin.halfToFloat(0x7C00).isInfinite())
    }

    @Test fun stripsBecomeTrianglesWithAlternatingWinding() {
        val (t, dropped) = MeshBuilder.stripToTriangles(intArrayOf(0, 1, 2, 3), 4)
        assertEquals(0, dropped)
        assertEquals(listOf(0, 1, 2, 2, 1, 3), t.toList())
    }

    @Test fun restartsDegeneratesAndBadIndices() {
        val (t, dropped) = MeshBuilder.stripToTriangles(intArrayOf(0, 1, 2, 0xFFFF, 3, 4, 5, 9), 6)
        // 0,1,2 | 3,4,5 then (5,4,9): 9 is outside the 6 vertices
        assertEquals(listOf(0, 1, 2, 3, 4, 5), t.take(6))
        assertEquals(1, dropped)
    }

    @Test fun containerUsesPageLocalMapNumbers() {
        val f = XfbinParser.parse(SyntheticXfbin.singleModelFile(quad))
        assertEquals(3, f.chunks.size)
        assertEquals(listOf("nuccChunkNull", "nuccChunkModel", "nuccChunkPage"), f.chunks.map { it.type })
        assertEquals("quad", f.chunks[1].name)
        assertEquals(1, f.pages.size)
    }

    @Test fun pageLocalNumbersDifferFromGlobalOnLaterPages() {
        // page 1: Null, Texture(global 1), Page ; page 2: Null, Model(global 3), Page, and a slot 3 that points back at the texture.
        val types = listOf("nuccChunkNull", "nuccChunkPage", "nuccChunkTexture", "nuccChunkModel")
        val maps = listOf(Triple(0, 0, 0), Triple(2, 0, 1), Triple(1, 0, 2), Triple(3, 0, 3))
        val idx = listOf(0, 1, 2, /* page 2 */ 0, 3, 2, 1)
        val bytes = SyntheticXfbin.build(
            types, listOf(""), listOf("", "tex", "Page0", "mdl"), maps, idx,
            listOf(
                SynChunk(0, ByteArray(0)), SynChunk(1, ByteArray(4)), SynChunk(2, SyntheticXfbin.pageData(3)),
                SynChunk(0, ByteArray(0)), SynChunk(1, ByteArray(4)), SynChunk(2, SyntheticXfbin.pageData(4)),
            ),
        )
        val f = XfbinParser.parse(bytes)
        assertEquals(2, f.pages.size)
        // the same local number 1 names the texture on page 1 and the model on page 2
        assertEquals("tex", f.chunks[1].name)
        assertEquals("mdl", f.chunks[4].name)
        // a reference written on page 2 resolves through page 2's slice and can reach a chunk of page 1
        assertEquals("tex", f.resolveRef(f.chunks[4], 3)?.name)
        assertNull(f.resolveRef(f.chunks[4], 9))
    }

    @Test fun loadsRigidMeshWithoutClump() {
        val r = XfbinLoader.load(SyntheticXfbin.singleModelFile(quad), "quad")
        assertNull(r.fatal)
        val m = r.model!!
        assertEquals(1, m.meshes.size)
        assertEquals(4, m.vertexCount)
        assertEquals(2, m.triangleCount)
        assertTrue(r.report.notes.any { it.contains("no clump") })
        // viewer space: (x, y, z) -> (x, z, -y); the quad lay in the XZ plane so it now lies in XY
        val p = m.meshes[0].positions
        assertEquals(1f, p[3], 1e-6f); assertEquals(0f, p[4], 1e-6f)
        assertEquals(1f, p[7], 1e-6f) // vertex 2: z=1 -> y=1
    }

    @Test fun notXfbinGivesCleanError() {
        val r = XfbinLoader.load("hello world, definitely not an xfbin".toByteArray(), "x")
        assertNull(r.model)
        assertEquals(XfbinErrorKind.UNSUPPORTED_STRUCTURE, r.fatal?.kind)
        assertTrue(XfbinDebug.report(r, "t").contains("Unsupported XFBIN structure"))
    }

    @Test fun truncatedAndCorruptedInputNeverCrashes() {
        val good = SyntheticXfbin.singleModelFile(quad)
        for (cut in 0 until good.size step 3) {
            XfbinLoader.load(good.copyOf(cut), "cut$cut") // must return, not throw
        }
        val rnd = java.util.Random(7)
        repeat(400) {
            val b = good.copyOf()
            repeat(1 + rnd.nextInt(4)) { b[rnd.nextInt(b.size)] = rnd.nextInt(256).toByte() }
            XfbinLoader.load(b, "fuzz$it")
        }
    }

    @Test fun invalidIndexBufferIsReportedPerMesh() {
        val bytes = SyntheticXfbin.singleModelFile(quad).copyOf()
        // corrupt the mesh header's index count (u16 at NDP3+0x80) so it overruns the buffer
        val f = XfbinParser.parse(bytes)
        val model = f.chunks[1]
        val at = f.bin.find("NDP3", model.dataOffset, 0x40)
        bytes[at + 0x60 + 0x20] = 0x7F
        val r = XfbinLoader.load(bytes, "bad")
        assertNull(r.model)
        assertTrue(r.report.issues.any { it.kind == XfbinErrorKind.INVALID_INDEX_BUFFER })
    }

    @Test fun unsupportedVertexTypeIsExplained() {
        val bytes = SyntheticXfbin.singleModelFile(quad).copyOf()
        val f = XfbinParser.parse(bytes)
        val at = f.bin.find("NDP3", f.chunks[1].dataOffset, 0x40)
        bytes[at + 0x60 + 0x0E] = 0x33
        val r = XfbinLoader.load(bytes, "bad")
        assertTrue(r.report.issues.any { it.kind == XfbinErrorKind.INVALID_VERTEX_BUFFER && it.detail.contains("0x33") })
    }

    // ---- textures ---------------------------------------------------------------------------

    @Test fun dxt1SolidBlocks() {
        // colour0 = pure red (0xF800), colour1 = 0, all indices 0 -> every pixel red
        val block = byteArrayOf(0x00, 0xF8.toByte(), 0, 0, 0, 0, 0, 0)
        val rgba = TextureDecoder.decodeDxt(block, 0, 4, 4, 0)
        for (i in 0 until 16) {
            assertEquals(255, rgba[i * 4].toInt() and 0xFF); assertEquals(0, rgba[i * 4 + 1].toInt()); assertEquals(255, rgba[i * 4 + 3].toInt() and 0xFF)
        }
    }

    @Test fun dxt5AlphaInterpolation() {
        val block = ByteArray(16)
        block[0] = 255.toByte(); block[1] = 0 // alpha0 > alpha1, all alpha indices 0 -> alpha 255
        val rgba = TextureDecoder.decodeDxt(block, 0, 4, 4, 2)
        assertEquals(255, rgba[3].toInt() and 0xFF)
    }

    @Test fun nutWithRgb565Decodes() {
        val b = Be()
        b.ascii("NTP3").u16(0x100).u16(1).pad(8)
        val pixels = 4 * 4 * 2
        b.i32(0x50 + pixels).i32(0).i32(pixels).u16(0x50).u16(0)
        b.u8(0).u8(1).u8(0).u8(8).u16(4).u16(4).i32(0).i32(0).pad(0x50 - 0x20)
        repeat(16) { b.u16(0x07E0) } // pure green
        val bin = Bin(b.toByteArray())
        val imgs = TextureDecoder.parseNut(bin, 0)
        assertEquals(1, imgs.size)
        val d = TextureDecoder.decodeNut(bin, imgs[0], 1024)
        assertEquals(4, d.width)
        assertEquals(0, d.rgba[0].toInt() and 0xFF); assertEquals(255, d.rgba[1].toInt() and 0xFF)
    }

    @Test fun unknownNutFormatIsUnsupportedNotGuessed() {
        val b = Be()
        b.ascii("NTP3").u16(0x100).u16(1).pad(8)
        b.i32(0x50 + 64).i32(0).i32(64).u16(0x50).u16(0)
        b.u8(0).u8(1).u8(0).u8(0x0E).u16(4).u16(4).i32(0).i32(0).pad(0x50 - 0x20).pad(64)
        val bin = Bin(b.toByteArray())
        try {
            TextureDecoder.decodeNut(bin, TextureDecoder.parseNut(bin, 0)[0], 1024)
            fail("expected an exception")
        } catch (e: XfbinException) {
            assertEquals(XfbinErrorKind.UNSUPPORTED_FORMAT, e.kind)
        }
    }

    @Test fun largeTexturesAreShrunkForPreview() {
        // 8x8 DXT1 DDS (4 blocks, all red) limited to 4 pixels -> 4x4, source size remembered
        val dds = ByteArray(128 + 4 * 8)
        "DDS ".forEachIndexed { i, c -> dds[i] = c.code.toByte() }
        fun le(o: Int, v: Int) { for (k in 0..3) dds[o + k] = (v shr (8 * k)).toByte() }
        le(4, 124); le(12, 8); le(16, 8); le(28, 1); le(76, 32); le(80, 4)
        "DXT1".forEachIndexed { i, c -> dds[84 + i] = c.code.toByte() }
        for (blk in 0 until 4) { dds[128 + blk * 8 + 1] = 0xF8.toByte() }
        val d = TextureDecoder.decodeDds(dds, 4)
        assertEquals(4, d.width); assertEquals(4, d.height)
        assertEquals(8, d.sourceWidth)
        assertEquals(255, d.rgba[0].toInt() and 0xFF)
    }

    @Test fun localMatrixMatchesEulerXyz() {
        val m = NucCChunkParser.localMatrix(floatArrayOf(1f, 2f, 3f), floatArrayOf(0f, 0f, 90f), floatArrayOf(1f, 1f, 1f))
        // rotating (1,0,0) by 90 degrees about Z gives (0,1,0), then translate
        val x = m[0] * 1 + m[12]; val y = m[1] * 1 + m[13]
        assertEquals(1f, x, 1e-5f); assertEquals(3f, y, 1e-5f)
    }
}
