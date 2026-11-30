package com.ky7ra.cpkeditor.toolbox

/**
 * Field layouts of the param files, for the Naruto Storm 4 flavour (little endian "bin_le/x64" tables).
 * The offsets follow what NSC-Toolbox (TheLeonX) reads for the same files, and each one was re-checked
 * against the Storm 4 reference files (record counts, pointer targets, string contents).
 * Field meaning that is not certain is labelled as such or left out (the bytes are preserved on save).
 */
object Schemas {
    val characode = TableSchema(
        id = "characode",
        title = "Characode",
        chunkName = "characode",
        recordSize = 8,
        headerSize = 4,
        countOffset = 0,
        indexBase = 1,
        titleKeys = listOf("name"),
        description = "Daftar kode karakter (3-4 huruf). Nomor urut (mulai 1) adalah Characode ID yang dipakai file lain.",
        fields = listOf(Field("name", "Kode karakter", 0, FieldType.TEXT, length = 8)),
    )

    val playerSettingParam = TableSchema(
        id = "playerSettingParam",
        title = "Player Setting",
        chunkName = "playerSettingParam",
        recordSize = 0x38,
        titleKeys = listOf("id", "code"),
        idKey = "id",
        description = "Satu baris per karakter+kostum: kode PSP, jutsu bawaan, ID pesan nama/deskripsi, DLC.",
        fields = listOf(
            Field("id", "PSP ID", 0x00, FieldType.INT),
            Field("characode", "Characode ID", 0x04, FieldType.INT, note = "Nomor urut di characode (mulai 1)"),
            Field("costume", "Costume ID", 0x08, FieldType.INT),
            Field("code", "Kode PSP", 0x10, FieldType.STRING, note = "mis. 1nrt00"),
            Field("jutsu", "Jutsu bawaan", 0x18, FieldType.INT),
            Field("ultimate", "Ultimate jutsu bawaan", 0x1C, FieldType.INT),
            Field("nameMsg", "ID pesan nama karakter", 0x20, FieldType.STRING),
            Field("descMsg", "ID pesan deskripsi kostum", 0x28, FieldType.STRING),
            Field("dlc", "DLC ID", 0x30, FieldType.INT),
            Field("mainPsp", "PSP ID utama", 0x34, FieldType.INT),
        ),
    )

    private val players = listOf("P1", "P2")
    private val states = listOf("tidak dipilih", "dipilih", "layar VS")
    private fun xyz(n: String) = listOf("$n X", "$n Y", "$n Z")

    val characterSelectParam: TableSchema = run {
        val f = ArrayList<Field>()
        f += Field("code", "Kode", 0x00, FieldType.STRING, note = "mis. 5nrt00")
        f += Field("page", "Halaman", 0x08, FieldType.INT)
        f += Field("slot", "Slot", 0x0C, FieldType.INT)
        f += Field("costume", "Indeks kostum", 0x10, FieldType.INT)
        f += Field("costumeDesc", "Deskripsi kostum", 0x18, FieldType.STRING)
        f += Field("accessory", "Aksesori", 0x20, FieldType.STRING)
        f += Field("anim", "Animasi charsel", 0x28, FieldType.STRING)
        // positions: 3 states x 2 players x xyz, ordered state-major then player (0x30..0x77)
        for ((si, st) in states.withIndex()) for ((pi, pl) in players.withIndex()) {
            val base = 0x30 + (si * 2 + pi) * 12
            xyz("$pl $st").forEachIndexed { i, label -> f += Field("pos_${si}_${pi}_$i", label, base + i * 4, FieldType.FLOAT, group = "Posisi") }
        }
        for ((si, st) in states.withIndex()) for ((pi, pl) in players.withIndex()) {
            f += Field("rot_${si}_$pi", "$pl $st rotasi", 0x78 + (si * 2 + pi) * 4, FieldType.FLOAT, group = "Rotasi")
        }
        for ((si, st) in states.withIndex()) for ((pi, pl) in players.withIndex()) {
            val base = 0x90 + (si * 2 + pi) * 12
            xyz("$pl $st").forEachIndexed { i, label -> f += Field("light_${si}_${pi}_$i", label, base + i * 4, FieldType.FLOAT, group = "Arah cahaya") }
        }
        TableSchema(
            id = "characterSelectParam",
            title = "Character Select",
            chunkName = "characterSelectParam",
            recordSize = 0xD8,
            titleKeys = listOf("code", "page", "slot"),
            description = "Slot di layar pilih karakter: halaman, posisi slot, kostum, posisi/rotasi/cahaya model.",
            fields = f,
        )
    }

    val costumeBreakParam = TableSchema(
        id = "costumeBreakParam",
        title = "Costume Break",
        chunkName = "costumeBreakParam",
        recordSize = 0x20,
        titleKeys = listOf("characode", "costume", "model"),
        description = "Model kostum yang rusak/terlepas saat bertarung.",
        fields = listOf(
            Field("characode", "Characode ID", 0x00, FieldType.INT),
            Field("costume", "Costume ID", 0x04, FieldType.INT),
            Field("model", "Path model", 0x08, FieldType.STRING),
            Field("awakening", "Aktif saat awakening", 0x10, FieldType.BOOL),
            Field("clones", "Aktif untuk klon", 0x14, FieldType.BOOL),
            Field("cloneCount", "Jumlah klon", 0x18, FieldType.INT),
        ),
    )

    val costumeBreakColorParam = TableSchema(
        id = "costumeBreakColorParam",
        title = "Costume Break Color",
        chunkName = "costumeBreakColorParam",
        recordSize = 0x24,
        titleKeys = listOf("psp"),
        description = "Warna alternatif kostum per PSP ID. Nama kanal mengikuti pembacaan NSC-Toolbox.",
        fields = listOf(
            Field("psp", "PSP ID", 0x00, FieldType.INT),
            Field("c1r", "R", 0x04, FieldType.INT, group = "Warna 1"),
            Field("c1g", "G", 0x08, FieldType.INT, group = "Warna 1"),
            Field("c1b", "B", 0x0C, FieldType.INT, group = "Warna 1"),
            Field("c1a", "A", 0x10, FieldType.INT, group = "Warna 1"),
            Field("c2r", "R", 0x14, FieldType.INT, group = "Warna 2"),
            Field("c2g", "G", 0x18, FieldType.INT, group = "Warna 2"),
            Field("c2b", "B", 0x1C, FieldType.INT, group = "Warna 2"),
            Field("c2a", "A", 0x20, FieldType.INT, group = "Warna 2"),
        ),
    )
}

/** A file the Toolbox knows how to edit. */
class ToolFile(
    val schema: TableSchema,
    /** Lower-case file names (with extension) that identify it inside a CPK. */
    val fileNames: List<String>,
    val section: ToolSection,
)

enum class ToolSection { Karakter, Skill, Teks, Moveset }

object ToolCatalog {
    val all: List<ToolFile> = listOf(
        ToolFile(Schemas.characode, listOf("characode.bin.xfbin"), ToolSection.Karakter),
        ToolFile(Schemas.playerSettingParam, listOf("playersettingparam.bin.xfbin", "playersettingparam.xfbin"), ToolSection.Karakter),
        ToolFile(Schemas.characterSelectParam, listOf("characterselectparam.xfbin"), ToolSection.Karakter),
        ToolFile(Schemas.costumeBreakParam, listOf("costumebreakparam.xfbin"), ToolSection.Karakter),
        ToolFile(Schemas.costumeBreakColorParam, listOf("costumebreakcolorparam.xfbin"), ToolSection.Karakter),
    )

    fun forSection(s: ToolSection) = all.filter { it.section == s }

    /** Which tool edits this container, judged by the names of its binary chunks (not by the file name, which people rename). */
    fun detect(container: ParamContainer): Pair<ToolFile, Int>? {
        for (t in all) {
            val i = container.findBinary(t.schema.chunkName)
            if (i >= 0) return t to i
        }
        return null
    }

    fun forFileName(name: String): ToolFile? {
        val n = name.lowercase()
        return all.firstOrNull { n in it.fileNames }
    }
}
