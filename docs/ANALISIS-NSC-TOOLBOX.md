# Analisis NSC-Toolbox (TheLeonX) dan penerapannya di CPK Editor

Sumber: https://github.com/TheLeonX/NSC-Toolbox (rilis 2.1.2.1, Toolbox 1.70 / ASBR 1.09). Repo ini **tidak punya file LICENSE sendiri**
(hanya vgmstream di dalamnya), jadi kode C#-nya tidak disalin. Yang dipakai hanya *fakta format file* (offset, ukuran record, arti field)
yang diverifikasi ulang ke file referensi Storm 4, lalu ditulis ulang dengan kode sendiri (Kotlin). Hormati kredit: format ini hasil kerja TheLeonX dan komunitas.

## Apa itu NSC-Toolbox
Aplikasi desktop Windows (C#/WPF, ±57 ribu baris) untuk **mengedit file param `.xfbin`** Naruto Storm 4 dan Storm Connections. Bukan trainer
dan tidak mengubah memori game. Menu "Moveset" adalah **PRM Editor** (`prm.bin.xfbin`). Fungsi baru di rilis 2.1.2.1
("Switch Projectiles Target") adalah salah satu fungsi gerakan di editor itu.

## File yang didukung Toolbox (26) dan status di CPK Editor
| Bagian | File | Status |
|---|---|---|
| Karakter | characode, playerSettingParam, characterSelectParam, costumeBreakParam, costumeBreakColorParam | **Ada (v1.6.0)** |
| Karakter | costumeParam, duelPlayerParam, player_icon, awakeAura, appearanceAnm, playerDoubleEffectParam, afterAttachObject | Belum |
| Skill | skillCustomizeParam, spSkillCustomizeParam, skillIndexSettingParam, pairSpSkillCombinationParam, spTypeSupportParam, supportActionParam, supportSkillRecoverySpeedParam | Tahap 2 |
| Teks/Stage | messageInfo, StageInfo.bin | Tahap 3 |
| Moveset | prm.bin, prm_load.bin, damageeff, damageprm, effectprm, cmnparam, privateCamera, conditionprm | Tahap 4 |
Alat lain di Toolbox (Export Mod untuk ModManager, NUS3BANK/suara, wizard Tambah Kostum / Tambah Team Ultimate Jutsu) belum dibuat.

## Format yang terbukti (file referensi NS4)
Container NUCC (sama dengan yang dibaca 3D previewer) berisi chunk `nuccChunkBinary`. Data chunk = `u32 big-endian ukuran payload` + payload little-endian:

    payload:  header (16 byte: u32 versi, u32 jumlah record, u32 = 8, u32 = 0)
              jumlah x record (ukuran tetap)
              pool string: tiap string diakhiri NUL dan dipadatkan ke kelipatan 8 byte
    field string = 8 byte: i32 offset *relatif terhadap slot itu sendiri* ke string di pool (+ 4 byte nol)

`characode` lebih sederhana: `u32 jumlah` lalu `jumlah x 8 byte` teks. Ukuran record: playerSettingParam 0x38, characterSelectParam 0xD8,
costumeBreakParam 0x20, costumeBreakColorParam 0x24. Pada file referensi: characode 230, playerSettingParam 333, characterSelectParam 292,
costumeBreakParam 212, costumeBreakColorParam 320 record.

Cara menyimpan: hanya data chunk binary dan field ukuran chunk-nya yang diganti; seluruh tabel container dan chunk lain disalin apa adanya
(Toolbox asli membangun ulang header dari templat tetap). Byte record yang belum dipahami dipertahankan. Tes: splice tanpa edit menghasilkan file
**identik byte-per-byte**; `costumeBreakParam` hasil encode ulang juga identik; sisanya identik secara semantik (pool string disusun ulang).

## Yang belum diketahui / risiko
- Belum diuji dengan file param dari **game port** milikmu; hanya dengan file Storm 4 PC. Jika port memakai layout lain, decoder akan menolak dengan pesan jelas.
- Arti beberapa field (mis. kanal "A" pada costumeBreakColorParam) mengikuti penamaan Toolbox, bukan kepastian.
- Moveset (PRM) punya offset berbeda untuk tiap game (Storm 1/2/3/4/Connections) dan ±8 ribu baris logika; dikerjakan bertahap.
- UI baru diuji lewat build CI, belum di perangkat.

## Cara menguji
`NSC_REF_DIR=/folder/berisi/file/NS4 gradle :app:testDebugUnitTest` (tanpa variabel itu tes file referensi dilewati; file referensi tidak ikut repo).
