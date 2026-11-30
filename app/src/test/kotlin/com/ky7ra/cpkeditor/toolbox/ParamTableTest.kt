package com.ky7ra.cpkeditor.toolbox

import com.ky7ra.cpkeditor.xfbin.SyntheticXfbin
import com.ky7ra.cpkeditor.xfbin.XfbinException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class ParamTableTest {
    private val tiny = TableSchema(
        id = "tiny", title = "Tiny", chunkName = "tiny", recordSize = 0x18, titleKeys = listOf("id", "name"), idKey = "id",
        fields = listOf(
            Field("id", "ID", 0, FieldType.INT),
            Field("flag", "Flag", 4, FieldType.BOOL),
            Field("f", "F", 8, FieldType.FLOAT),
            Field("name", "Name", 0x10, FieldType.STRING),
        ),
    )

    private fun le(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte())

    /** Payload with two rows laid out the way the game files are: header, records, 8-aligned string pool. */
    private fun tinyPayload(): ByteArray {
        val head = le(1000) + le(2) + le(8) + le(0)
        val recordsEnd = 16 + 2 * 0x18
        val pool = "ab".toByteArray() + byteArrayOf(0, 0, 0, 0, 0, 0) + "hello world".toByteArray() + byteArrayOf(0) + ByteArray(4)
        fun rec(id: Int, flag: Int, f: Float, slotAbs: Int, strAbs: Int) =
            le(id) + le(flag) + le(java.lang.Float.floatToIntBits(f)) + le(0) + le(strAbs - slotAbs) + le(0)
        val r0 = rec(7, 1, 1.5f, 16 + 0x10, recordsEnd)
        val r1 = rec(9, 0, -2f, 16 + 0x18 + 0x10, recordsEnd + 8)
        return head + r0 + r1 + pool
    }

    @Test fun decodeReadsValuesAndStrings() {
        val t = ParamTable.decode(tinyPayload(), tiny)
        assertEquals(2, t.rows.size)
        assertEquals(7, t.getInt(t.rows[0], tiny.field("id")))
        assertEquals("ab", t.getString(t.rows[0], tiny.field("name")))
        assertEquals("hello world", t.getString(t.rows[1], tiny.field("name")))
        assertEquals(-2f, t.getFloat(t.rows[1], tiny.field("f")), 0f)
        assertEquals("#0  7  ·  ab", t.title(0))
    }

    @Test fun encodeKeepsPayloadIdenticalWhenUntouched() {
        val src = tinyPayload()
        assertArrayEquals(src, ParamTable.decode(src, tiny).encode())
    }

    @Test fun editsAddAndDeleteSurviveARoundTrip() {
        val t = ParamTable.decode(tinyPayload(), tiny)
        assertNull(t.setValueText(t.rows[0], tiny.field("name"), "a much longer name than before"))
        assertNull(t.setValueText(t.rows[0], tiny.field("f"), "3,25"))
        assertNull(t.setValueText(t.rows[0], tiny.field("id"), "0x10"))
        val added = t.newRow(t.rows[1])
        assertEquals(17, t.getInt(added, tiny.field("id")))          // highest id (16) + 1
        t.rows.add(added)
        t.rows.removeAt(1)
        val back = ParamTable.decode(t.encode(), tiny)
        assertEquals(2, back.rows.size)
        assertEquals("a much longer name than before", back.getString(back.rows[0], tiny.field("name")))
        assertEquals(3.25f, back.getFloat(back.rows[0], tiny.field("f")), 0f)
        assertEquals(16, back.getInt(back.rows[0], tiny.field("id")))
        assertEquals("hello world", back.getString(back.rows[1], tiny.field("name")))
        assertEquals(0, back.encode().size % 8)
    }

    @Test fun badInputIsRejectedWithMessages() {
        val t = ParamTable.decode(tinyPayload(), tiny)
        assertNotNull(t.setValueText(t.rows[0], tiny.field("id"), "abc"))
        assertNotNull(t.setValueText(t.rows[0], tiny.field("flag"), "2"))
        assertNotNull(t.setValueText(t.rows[0], tiny.field("f"), "NaN"))
        assertNotNull(t.setValueText(t.rows[0], tiny.field("name"), "héllo"))
        assertEquals(7, t.getInt(t.rows[0], tiny.field("id")))        // nothing was changed by the failures
    }

    @Test fun corruptTablesThrowInsteadOfCrashing() {
        val good = tinyPayload()
        val badCount = good.copyOf().also { ParamTable.putLe32(it, 4, 500) }
        val badPtr = good.copyOf().also { ParamTable.putLe32(it, 16 + 0x10, 100000) }
        val unterminated = good.copyOf(good.size - 4).also { for (i in it.size - 12 until it.size) it[i] = 'x'.code.toByte() }
        for (p in listOf(badCount, badPtr, unterminated, ByteArray(3))) {
            try { ParamTable.decode(p, tiny); fail("expected an exception") } catch (e: XfbinException) { assertTrue(e.message!!.isNotEmpty()) }
        }
    }

    @Test fun containerPayloadReplacementKeepsEverythingElse() {
        val payload = tinyPayload()
        val container = SyntheticXfbin.binaryFile("tiny", payload)
        val c = ParamContainer.open(container)
        assertEquals("tiny", c.binaryName(0))
        assertArrayEquals(payload, c.payload(0))
        assertArrayEquals(container, c.replacePayload(0, c.payload(0)))
        val bigger = payload + ByteArray(32)
        val rebuilt = ParamContainer.open(c.replacePayload(0, bigger))
        assertArrayEquals(bigger, rebuilt.payload(0))
    }

    // ---- reference files (not in the repository) -----------------------------------------------------------

    private fun ref(name: String): ByteArray? {
        val dir = System.getenv("NSC_REF_DIR") ?: return null
        val f = File(dir, name)
        return if (f.isFile) f.readBytes() else null
    }

    private fun load(file: String, schema: TableSchema): Pair<ParamContainer, ParamTable> {
        val bytes = ref(file)
        assumeTrue("reference $file not available", bytes != null)
        val c = ParamContainer.open(bytes!!)
        val idx = c.findBinary(schema.chunkName)
        assertTrue("no chunk for ${schema.id}", idx >= 0)
        return c to ParamTable.decode(c.payload(idx), schema)
    }

    @Test fun referenceCounts() {
        val (_, characode) = load("characode.bin.xfbin", Schemas.characode)
        assertEquals(230, characode.rows.size)
        assertEquals("2nrt", characode.getString(characode.rows[0], Schemas.characode.field("name")))
        val (_, psp) = load("playerSettingParam.bin.xfbin", Schemas.playerSettingParam)
        assertEquals(333, psp.rows.size)
        assertEquals("1nrt00", psp.getString(psp.rows[1], Schemas.playerSettingParam.field("code")))
        assertEquals("c_cha_109", psp.getString(psp.rows[1], Schemas.playerSettingParam.field("descMsg")))
        val (_, csp) = load("characterSelectParam.xfbin", Schemas.characterSelectParam)
        assertEquals(292, csp.rows.size)
        assertEquals("5nrt00", csp.getString(csp.rows[0], Schemas.characterSelectParam.field("code")))
        val (_, cb) = load("costumeBreakParam.xfbin", Schemas.costumeBreakParam)
        assertEquals(212, cb.rows.size)
        assertEquals("data/spc/", cb.getString(cb.rows[0], Schemas.costumeBreakParam.field("model")))
        val (_, cbc) = load("costumeBreakColorParam.xfbin", Schemas.costumeBreakColorParam)
        assertEquals(320, cbc.rows.size)
    }

    @Test fun referenceCrossChecks() {
        // every characode id used by playerSettingParam must exist in characode
        val (_, characode) = load("characode.bin.xfbin", Schemas.characode)
        val (_, psp) = load("playerSettingParam.bin.xfbin", Schemas.playerSettingParam)
        val f = Schemas.playerSettingParam.field("characode")
        val max = characode.rows.size
        val out = psp.rows.map { psp.getInt(it, f) }.filter { it < 0 || it > max }
        assertTrue("characode ids out of range: $out", out.isEmpty())
        // the codes in characterSelectParam are PSP codes
        val (_, csp) = load("characterSelectParam.xfbin", Schemas.characterSelectParam)
        val codes = psp.rows.map { psp.getString(it, Schemas.playerSettingParam.field("code")) }.toSet()
        val missing = csp.rows.map { csp.getString(it, Schemas.characterSelectParam.field("code")) }.filter { it !in codes }
        // the vanilla files really contain a couple of orphan slots (3rkv00, 2klv00); anything beyond a handful means a misread layout
        assertTrue("characterSelectParam codes unknown to playerSettingParam: ${missing.take(10)}", missing.size <= 3)
    }

    @Test fun referenceRoundTripsThroughTheContainer() {
        for ((file, schema) in listOf(
            "characode.bin.xfbin" to Schemas.characode,
            "playerSettingParam.bin.xfbin" to Schemas.playerSettingParam,
            "characterSelectParam.xfbin" to Schemas.characterSelectParam,
            "costumeBreakParam.xfbin" to Schemas.costumeBreakParam,
            "costumeBreakColorParam.xfbin" to Schemas.costumeBreakColorParam,
        )) {
            val (container, table) = load(file, schema)
            val idx = container.findBinary(schema.chunkName)
            val original = container.payload(idx)
            // identical bytes when nothing is edited (container splice alone)
            val spliced = container.replacePayload(idx, original)
            assertArrayEquals("$file splice", ref(file), spliced)
            // semantic round trip after re-encoding
            val rebuilt = ParamTable.decode(table.encode(), schema)
            assertEquals(table.rows.size, rebuilt.rows.size)
            for (i in table.rows.indices) {
                assertArrayEquals("$file raw $i", maskStrings(table.rows[i].raw, schema), maskStrings(rebuilt.rows[i].raw, schema))
                assertEquals("$file strings $i", table.rows[i].strings, rebuilt.rows[i].strings)
            }
            // the rebuilt file is still a valid container
            ParamContainer.open(container.replacePayload(idx, table.encode()))
        }
        // costumeBreakParam has no empty strings, so even the bytes match the original
        val (container, table) = load("costumeBreakParam.xfbin", Schemas.costumeBreakParam)
        assertArrayEquals(container.payload(0), table.encode())
    }

    private fun maskStrings(raw: ByteArray, schema: TableSchema): ByteArray {
        val c = raw.copyOf()
        for (f in schema.stringFields) java.util.Arrays.fill(c, f.offset, f.offset + 8, 0)
        return c
    }
}
