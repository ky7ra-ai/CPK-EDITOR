package com.ky7ra.cpkeditor.toolbox

import com.ky7ra.cpkeditor.xfbin.XfbinChunk
import com.ky7ra.cpkeditor.xfbin.XfbinErrorKind
import com.ky7ra.cpkeditor.xfbin.XfbinException
import com.ky7ra.cpkeditor.xfbin.XfbinFile
import com.ky7ra.cpkeditor.xfbin.XfbinParser

/**
 * A param file (`playerSettingParam.xfbin`, `characode.bin.xfbin`, ...): an NUCC container whose useful
 * content is one or more `nuccChunkBinary` chunks. Each of those chunk's data is
 *
 *     u32 big endian  payload size
 *     payload         little endian table (see [ParamTable])
 *
 * Verified on the Naruto Storm 4 reference param files. Editing replaces only that chunk's data and its
 * chunk size field; the container tables and every other chunk are copied byte for byte.
 */
class ParamContainer private constructor(
    private val original: ByteArray,
    val xfbin: XfbinFile,
    val binaries: List<XfbinChunk>,
) {
    fun binaryName(index: Int): String = binaries[index].name

    /** Index of the first binary chunk whose name contains [part] (case-insensitive), or -1. */
    fun findBinary(part: String): Int = binaries.indexOfFirst { it.name.contains(part, ignoreCase = true) }

    fun payload(index: Int = 0): ByteArray {
        val c = binaries[index]
        return original.copyOfRange(c.dataOffset + 4, c.dataEnd)
    }

    /** Returns a whole new file in which binary chunk [index] carries [newPayload]. */
    fun replacePayload(index: Int, newPayload: ByteArray): ByteArray {
        val c = binaries[index]
        val newSize = 4 + newPayload.size
        val out = java.io.ByteArrayOutputStream(original.size - c.size + newSize)
        out.write(original, 0, c.offset)
        writeBe(out, newSize)
        out.write(original, c.offset + 4, 8)                     // local map, version, flags
        writeBe(out, newPayload.size)
        out.write(newPayload)
        out.write(original, c.dataEnd, original.size - c.dataEnd)
        return out.toByteArray()
    }

    companion object {
        const val TYPE_BINARY = "nuccChunkBinary"

        fun open(bytes: ByteArray): ParamContainer {
            val file = XfbinParser.parse(bytes)
            val bins = file.chunks.filter { it.type == TYPE_BINARY }
            if (bins.isEmpty()) {
                throw XfbinException(XfbinErrorKind.UNKNOWN_CHUNK, "this XFBIN has no nuccChunkBinary chunk, so it is not a param file")
            }
            for (c in bins) {
                if (c.size < 4) throw XfbinException(XfbinErrorKind.UNSUPPORTED_STRUCTURE, "binary chunk '${c.name}' is too small (${c.size} bytes)")
                val declared = readBe(bytes, c.dataOffset)
                if (declared != c.size - 4) {
                    throw XfbinException(
                        XfbinErrorKind.UNSUPPORTED_STRUCTURE,
                        "binary chunk '${c.name}': declared payload size $declared does not match chunk size ${c.size} - 4",
                    )
                }
            }
            return ParamContainer(bytes, file, bins)
        }

        private fun readBe(b: ByteArray, o: Int): Int =
            ((b[o].toInt() and 0xFF) shl 24) or ((b[o + 1].toInt() and 0xFF) shl 16) or ((b[o + 2].toInt() and 0xFF) shl 8) or (b[o + 3].toInt() and 0xFF)

        private fun writeBe(out: java.io.ByteArrayOutputStream, v: Int) {
            out.write(v ushr 24); out.write(v ushr 16); out.write(v ushr 8); out.write(v)
        }
    }
}
