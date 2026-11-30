package com.ky7ra.cpkeditor.toolbox

import com.ky7ra.cpkeditor.xfbin.XfbinErrorKind
import com.ky7ra.cpkeditor.xfbin.XfbinException

enum class FieldType {
    /** 32-bit signed integer. */
    INT,
    /** IEEE 754 single. */
    FLOAT,
    /** 0 / 1 stored as a 32-bit integer. */
    BOOL,
    /** 8 byte slot holding an offset (relative to the slot itself) to a NUL terminated string in the string pool. */
    STRING,
    /** Fixed width ASCII text stored inside the record, NUL padded (see [Field.length]). */
    TEXT,
}

class Field(
    val key: String,
    val label: String,
    val offset: Int,
    val type: FieldType,
    /** Section the field is shown under; empty = main section. */
    val group: String = "",
    /** For [FieldType.TEXT]: width in bytes including the terminating NUL. */
    val length: Int = 0,
    val note: String = "",
) {
    val size: Int get() = when (type) {
        FieldType.INT, FieldType.FLOAT, FieldType.BOOL -> 4
        FieldType.STRING -> 8
        FieldType.TEXT -> length
    }
}

/**
 * Describes one table layout. All tables handled so far share one shape (proven on the NS4 reference files):
 *
 *     header (headerSize bytes): ... u32 count at [countOffset] ...
 *     count * recordSize bytes of records
 *     string pool: NUL terminated strings, each padded to 8 bytes
 *
 * Bytes of a record that no [Field] describes are kept untouched when saving, so partially understood
 * tables can be edited safely.
 */
class TableSchema(
    val id: String,
    val title: String,
    /** The binary chunk is chosen by name: the first one whose name contains this text. */
    val chunkName: String,
    val recordSize: Int,
    val fields: List<Field>,
    val headerSize: Int = 16,
    val countOffset: Int = 4,
    /** Keys of the fields used to build the one-line name of a record in lists. */
    val titleKeys: List<String> = emptyList(),
    /** Keys of integer fields whose values should be unique ids (used when adding records). */
    val idKey: String? = null,
    val description: String = "",
    /** Shown number of the first record (characode ids start at 1). */
    val indexBase: Int = 0,
) {
    val stringFields: List<Field> = fields.filter { it.type == FieldType.STRING }
    fun field(key: String): Field = fields.firstOrNull { it.key == key } ?: error("no field '$key' in $id")
    private val stringSlot: Map<String, Int> = stringFields.withIndex().associate { it.value.key to it.index }
    fun stringIndex(f: Field): Int = stringSlot.getValue(f.key)
}

/** One record: its raw bytes (string slots are rewritten on save) plus the decoded strings. */
class ParamRow(val raw: ByteArray, val strings: MutableList<String>) {
    fun copy() = ParamRow(raw.copyOf(), strings.toMutableList())
}

class ParamTable(
    val schema: TableSchema,
    private val header: ByteArray,
    val rows: MutableList<ParamRow>,
) {
    // ---- reading and editing values -----------------------------------------------------------------------

    fun getInt(row: ParamRow, f: Field): Int = le32(row.raw, f.offset)
    fun getFloat(row: ParamRow, f: Field): Float = java.lang.Float.intBitsToFloat(le32(row.raw, f.offset))
    fun getString(row: ParamRow, f: Field): String = when (f.type) {
        FieldType.STRING -> row.strings[schema.stringIndex(f)]
        FieldType.TEXT -> readText(row.raw, f)
        else -> error("${f.key} is not a text field")
    }

    fun setInt(row: ParamRow, f: Field, v: Int) = putLe32(row.raw, f.offset, v)
    fun setFloat(row: ParamRow, f: Field, v: Float) = putLe32(row.raw, f.offset, java.lang.Float.floatToRawIntBits(v))

    /** Text shown in an edit box for this field. */
    fun valueText(row: ParamRow, f: Field): String = when (f.type) {
        FieldType.INT -> getInt(row, f).toString()
        FieldType.BOOL -> if (getInt(row, f) != 0) "1" else "0"
        FieldType.FLOAT -> formatFloat(getFloat(row, f))
        FieldType.STRING, FieldType.TEXT -> getString(row, f)
    }

    /** Parses [text] into the field. Returns an error message, or null when the value was accepted. */
    fun setValueText(row: ParamRow, f: Field, text: String): String? {
        val t = text.trim()
        when (f.type) {
            FieldType.INT -> {
                val v = t.toLongOrNull() ?: parseHex(t) ?: return "bukan bilangan bulat"
                if (v < Int.MIN_VALUE || v > 0xFFFFFFFFL) return "di luar jangkauan 32-bit"
                setInt(row, f, v.toInt())
            }
            FieldType.BOOL -> {
                val v = when (t.lowercase()) { "1", "true", "ya", "on" -> 1; "0", "false", "tidak", "off" -> 0; else -> return "isi 0 atau 1" }
                setInt(row, f, v)
            }
            FieldType.FLOAT -> {
                val v = t.replace(',', '.').toFloatOrNull() ?: return "bukan bilangan desimal"
                if (v.isNaN() || v.isInfinite()) return "bukan bilangan terhingga"
                setFloat(row, f, v)
            }
            FieldType.STRING -> {
                if (text.any { it.code !in 0x20..0x7E }) return "hanya karakter ASCII"
                row.strings[schema.stringIndex(f)] = text
            }
            FieldType.TEXT -> {
                if (text.any { it.code !in 0x20..0x7E }) return "hanya karakter ASCII"
                if (text.length > f.length - 1) return "maksimal ${f.length - 1} karakter"
                writeText(row.raw, f, text)
            }
        }
        return null
    }

    /** One line naming the record in a list, e.g. `#12  1nrt00`. */
    fun title(index: Int): String {
        val row = rows[index]
        val parts = schema.titleKeys.map { k ->
            val f = schema.field(k)
            valueText(row, f).ifEmpty { "–" }
        }
        return "#${index + schema.indexBase}  " + parts.joinToString("  ·  ")
    }

    // ---- structure ----------------------------------------------------------------------------------------

    /** A new record copied from [template] (or all zeros / empty strings) and, if the schema has an id, numbered after the highest id. */
    fun newRow(template: ParamRow?): ParamRow {
        val row = template?.copy() ?: ParamRow(ByteArray(schema.recordSize), MutableList(schema.stringFields.size) { "" })
        schema.idKey?.let { k ->
            val f = schema.field(k)
            val next = (rows.maxOfOrNull { getInt(it, f) } ?: -1) + 1
            setInt(row, f, next)
        }
        return row
    }

    /** Builds the payload (without the big endian size prefix that [ParamContainer] adds). */
    fun encode(): ByteArray {
        val n = rows.size
        val recordsStart = schema.headerSize
        val recordsEnd = recordsStart + n * schema.recordSize
        val pool = java.io.ByteArrayOutputStream()
        val body = ByteArray(recordsEnd)
        System.arraycopy(header, 0, body, 0, schema.headerSize)
        putLe32(body, schema.countOffset, n)
        for ((i, row) in rows.withIndex()) {
            val base = recordsStart + i * schema.recordSize
            System.arraycopy(row.raw, 0, body, base, schema.recordSize)
            for ((si, f) in schema.stringFields.withIndex()) {
                val bytes = row.strings[si].toByteArray(Charsets.ISO_8859_1)
                val target = recordsEnd + pool.size()
                pool.write(bytes)
                pool.write(0)
                while (pool.size() % 8 != 0) pool.write(0)
                val slot = base + f.offset
                putLe32(body, slot, target - slot)
                putLe32(body, slot + 4, 0)
            }
        }
        return body + pool.toByteArray()
    }

    companion object {
        fun decode(payload: ByteArray, schema: TableSchema): ParamTable {
            fun bad(msg: String): Nothing = throw XfbinException(XfbinErrorKind.UNSUPPORTED_STRUCTURE, "${schema.id}: $msg")
            if (payload.size < schema.headerSize) bad("payload is only ${payload.size} bytes, header needs ${schema.headerSize}")
            val count = le32(payload, schema.countOffset)
            if (count < 0 || count > 1_000_000) bad("implausible record count $count")
            val end = schema.headerSize.toLong() + count.toLong() * schema.recordSize
            if (end > payload.size) bad("$count records of ${schema.recordSize} bytes do not fit in ${payload.size} bytes")
            val header = payload.copyOf(schema.headerSize)
            val rows = ArrayList<ParamRow>(count)
            for (i in 0 until count) {
                val base = schema.headerSize + i * schema.recordSize
                val raw = payload.copyOfRange(base, base + schema.recordSize)
                val strings = ArrayList<String>(schema.stringFields.size)
                for (f in schema.stringFields) {
                    val slot = base + f.offset
                    val abs = slot.toLong() + le32(payload, slot)
                    if (abs < 0 || abs >= payload.size) bad("record $i, '${f.key}': string pointer leaves the file")
                    var e = abs.toInt()
                    while (e < payload.size && payload[e].toInt() != 0) e++
                    if (e >= payload.size) bad("record $i, '${f.key}': string is not terminated")
                    strings.add(String(payload, abs.toInt(), e - abs.toInt(), Charsets.ISO_8859_1))
                }
                rows.add(ParamRow(raw, strings))
            }
            return ParamTable(schema, header, rows)
        }

        fun le32(b: ByteArray, o: Int): Int =
            (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8) or ((b[o + 2].toInt() and 0xFF) shl 16) or ((b[o + 3].toInt() and 0xFF) shl 24)

        fun putLe32(b: ByteArray, o: Int, v: Int) {
            b[o] = v.toByte(); b[o + 1] = (v ushr 8).toByte(); b[o + 2] = (v ushr 16).toByte(); b[o + 3] = (v ushr 24).toByte()
        }

        private fun readText(raw: ByteArray, f: Field): String {
            var e = f.offset
            val end = f.offset + f.length
            while (e < end && raw[e].toInt() != 0) e++
            return String(raw, f.offset, e - f.offset, Charsets.ISO_8859_1)
        }

        private fun writeText(raw: ByteArray, f: Field, text: String) {
            java.util.Arrays.fill(raw, f.offset, f.offset + f.length, 0)
            val b = text.toByteArray(Charsets.ISO_8859_1)
            System.arraycopy(b, 0, raw, f.offset, b.size)
        }

        private fun parseHex(t: String): Long? =
            if (t.startsWith("0x", ignoreCase = true)) t.substring(2).toLongOrNull(16) else null

        fun formatFloat(v: Float): String {
            if (v == Math.rint(v.toDouble()).toFloat() && Math.abs(v) < 1e9f) return v.toLong().toString()
            return v.toString()
        }
    }
}
