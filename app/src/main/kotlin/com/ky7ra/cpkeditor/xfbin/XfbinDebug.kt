package com.ky7ra.cpkeditor.xfbin

/** Builds the text behind the "COPY DEBUG INFO" button. */
object XfbinDebug {

    /** Parts of the format that are not decoded or whose meaning is unknown; printed in every report. */
    val unknownParts = listOf(
        "header bytes 0x14..0x1b and 0x40 (values 3, 0x0079c800, 0 in the samples)",
        "nuccChunkClump: u32 at +0 (1), u16 at +6 (0x0202), float after each model group, the meaning of groups 3 and 4",
        "nuccChunkCoord: the float at +36 and the u16 at +40",
        "nuccChunkMaterial: the leading parameter floats and the flag u32 of each reference block",
        "nuccChunkDynamics: not decoded",
        "nuccChunkModel prefix: fields other than the bone index, the 6 floats of the 52-byte prefix",
        "NDP3: material blocks (blend/cull/alpha states, UV scroll), group flags, mesh flag bytes at +0x22/+0x23, bone range fields at header +0x0c/+0x0e",
        "NDP3 vertex types other than 0x06 and 0x11 and uv types other than 0x12 and 0x22",
        "which image of a multi-image NUT a material uses (the first is used)",
        "animations: no animation chunks exist in the sample files, so no animation parser was written",
    )

    fun report(r: XfbinLoadResult, appVersion: String): String = buildString {
        appendLine("CPK Editor XFBIN debug info ($appVersion)")
        appendLine("file: ${r.displayName} (${r.byteSize} bytes)")
        r.fatal?.let { appendLine("FATAL: $it") }
        appendLine()
        appendLine("== facts")
        r.facts.forEach { appendLine(it) }
        r.model?.let { m ->
            appendLine()
            appendLine("== model")
            appendLine("meshes=${m.meshes.size} vertices=${m.vertexCount} triangles=${m.triangleCount} materials=${m.materials.size} textures=${m.textures.size} bones=${m.skeleton.bones.size} animations=${m.animations.size}")
            appendLine("bounds(viewer space)=${m.bounds.joinToString { "%.2f".format(it) }}")
            m.meshes.forEachIndexed { i, mesh ->
                val mat = m.materials.getOrNull(mesh.materialIndex)
                appendLine("mesh $i '${mesh.name}' v=${mesh.vertexCount} t=${mesh.triangleCount} material=${mat?.name ?: "-"} diffuse=${mat?.let { m.textures.getOrNull(it.diffuseTexture)?.name } ?: "-"} ${mesh.formatDescription}")
            }
            m.textures.forEach { appendLine("texture '${it.name}' ${it.width}x${it.height} (source ${it.sourceWidth}x${it.sourceHeight}) ${it.format} from ${it.origin}") }
        }
        r.file?.let { f ->
            appendLine()
            appendLine("== pages")
            f.pages.forEach { appendLine("page ${it.index}: chunks ${it.firstChunk}..${it.lastChunk}, index slice ${it.indexStart}+${it.indexCount}") }
            appendLine()
            appendLine("== chunks (coords summarised)")
            var coords = 0
            for (c in f.chunks) {
                if (c.type == XfbinFile.TYPE_COORD) { coords++; continue }
                appendLine("#${c.index} @0x${c.offset.toString(16)} size=${c.size} v=${c.version} type=${c.type.removePrefix("nuccChunk")} name='${c.name}' path='${c.path}'")
            }
            appendLine("coord chunks: $coords")
        }
        appendLine()
        appendLine("== issues (${r.report.issues.size})")
        r.report.issues.forEach { appendLine(it.toString()) }
        appendLine()
        appendLine("== notes (${r.report.notes.size})")
        r.report.notes.forEach { appendLine(it) }
        appendLine()
        appendLine("== not decoded / unknown")
        unknownParts.forEach { appendLine("- $it") }
    }
}
