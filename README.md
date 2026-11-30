# CPK Editor (Android)

Editor arsip **CRI CPK** untuk Android — versi mobile dari alur kerja "buka CPK, tambah/ganti file, simpan CPK baru"
yang biasa dipakai modder game (mis. Naruto Storm 4).

> **Catatan soal [ns4moddingapi](https://github.com/zealottormunds/ns4moddingapi):** repo itu adalah *Modding API* untuk game
> (proxy DLL yang **memuat** CPK custom ke game), bukan editor CPK, dan tidak berisi kode baca/tulis CPK.
> Jadi parser dan penulis CPK di sini ditulis dari nol berdasarkan format CRI CPK. CPK yang dihasilkan aplikasi ini
> bisa dipakai sebagai CPK mod yang dimuat oleh API tersebut (belum diuji di game, lihat "Batasan").

## Fitur

- Buka file `.cpk` (juga lewat "Buka dengan" dari file manager) dan jelajahi isinya, lengkap dengan pencarian.
- Ekstrak satu file, beberapa file, atau semuanya (struktur folder dipertahankan). File terkompresi CRILAYLA otomatis didekompresi.
- Tambah file atau seluruh folder ke dalam CPK, pilih folder tujuan di dalam CPK. Path yang sudah ada akan **diganti**.
- Hapus file dari CPK.
- Halaman **Editor CPK**: jelajah per folder (ketuk folder untuk masuk, tekan lama untuk memilih seluruh isinya), kartu info arsip, tombol Ganti / Ekstrak / Hapus, serta kartu progres dengan persentase, file yang sedang diproses, ukuran dan perkiraan waktu.
- Buat CPK baru dari nol.
- Ganti tema gelap/terang/sistem dengan transisi warna yang halus. Menekan Back di halaman utama menampilkan dialog konfirmasi keluar (Ya/Tidak).
- Logo **Versixty "V6"** (V putih + angka 6 oranye) sebagai ikon aplikasi dan animasi pembuka: tiga potongan logo meluncur masuk dengan garis kecepatan, mengunci sambil logo berputar tegak, lalu segitiga-segitiga kecil meledak keluar dan nama muncul (ketuk untuk melewati). Navbar juga beranimasi saat pindah tab. Logo dibuat dari satu definisi di `tools/gen_logo.py` (jalankan `python3 tools/gen_logo.py` untuk membuat ulang ikon dan `VersixtyArt.kt`).
- **3D Preview XFBIN** (v1.5.0): pilih satu file `.xfbin` di editor → tombol **3D Preview**. Model, material, texture dan skeleton dibaca dari file lalu digambar realtime dengan OpenGL ES 3.0 (tanpa dependensi baru). Putar (1 jari), zoom (cubit), geser (2 jari), Reset, Fit, Auto-rotate, toggle Wireframe / Skeleton / Texture / Normals / Vertex color / filter texture, daftar mesh yang bisa disembunyikan, panel MODEL INFO (angka nyata dari file) dan tombol **COPY DEBUG INFO**. Lihat bagian "XFBIN" di bawah.
- **Toolbox** (v1.6.0, tab ke-4): editor param Storm 4 ala NSC-Toolbox dengan navbar sendiri (Karakter · Skill · Teks · Moveset). Saat ini: characode, playerSettingParam, characterSelectParam, costumeBreakParam, costumeBreakColorParam; buka dari CPK yang terbuka atau dari file, simpan balik ke CPK atau sebagai `.xfbin`. Analisis lengkap dan peta fitur: [docs/ANALISIS-NSC-TOOLBOX.md](docs/ANALISIS-NSC-TOOLBOX.md).
- Simpan sebagai CPK baru. File asli tidak pernah diubah; data file ditulis secara streaming (aman untuk file besar).
- UI modern bernuansa shinobi (oren, putih, hitam) dengan layar sambutan "Siapa kamu?", navbar melayang 3 tab
  (Beranda, Pengaturan, Tentang), dan tema Gelap / Terang / Bawaan sistem.
- Indonesia + Inggris, tanpa izin storage (memakai Storage Access Framework).

## Membangun APK

**Tanpa Android Studio:** push ke GitHub, buka tab *Actions* → *Build APK* → unduh artifact `cpk-editor-debug-apk`.

**Dengan Android Studio:** *File → Open* folder ini, lalu *Run*. Atau lewat terminal (butuh Gradle 8.9+ dan Android SDK):

```
gradle :app:assembleDebug
```

Menjalankan tes parser/writer CPK (JVM murni, tanpa emulator):

```
gradle :app:testDebugUnitTest
```

## Gambar di layar sambutan

Layar "Siapa kamu?" menampilkan gambar yang kamu simpan sebagai `welcome_character` di folder
`app/src/main/res/drawable-nodpi/` (format `.png`, `.webp`, atau `.jpg`; gambar transparan paling bagus).
Contoh: `app/src/main/res/drawable-nodpi/welcome_character.png`. Tanpa file itu, layar menampilkan logo Versixty.
Setelah menambahkannya, build ulang (push, atau jalankan workflow *Build APK*). Perhatikan bahwa repo ini publik,
jadi gambar yang kamu unggah ikut terlihat publik.

## Struktur

| Path | Isi |
|---|---|
| `app/src/main/kotlin/.../cpk/` | Inti CPK tanpa dependensi Android: `CpkArchive` (baca), `CpkWriter` (tulis), `Utf` (tabel @UTF), `Layla` (dekompresi), `Editing` (tambah/ganti/hapus) |
| `app/src/main/kotlin/.../data/SafStorage.kt` | Akses file Android lewat SAF |
| `app/src/main/kotlin/.../ui/` | `CpkViewModel`, tema, layar (sambutan, beranda/proyek, pengaturan, tentang) dan komponen Jetpack Compose |
| `app/src/main/kotlin/.../xfbin/` | Pembaca XFBIN tanpa dependensi Android: `XfbinParser` (kontainer NUCC) → `NucCChunkParser` / `Ndp3` (model) → `MeshBuilder` → `TextureDecoder` → `XfbinLoader` (model antara `XfbinModel`) + `XfbinDebug` (laporan) |
| `app/src/main/kotlin/.../preview/` | Penampil 3D: `ModelRenderer` (GLES30), `ModelGlView` (gestur), `OrbitCamera`, `PreviewViewModel`, `PreviewScreen`. Parsing sepenuhnya terpisah dari rendering |
| `app/src/test/` | Tes JUnit untuk inti CPK dan XFBIN |

## Cara kerja penyimpanan

**Mode patch (otomatis bila kamu hanya mengganti file).** CPK asli disalin byte demi byte: header, tabel ETOC/ITOC, urutan
dan perataan file tidak berubah. Yang berubah hanya baris TOC file yang diganti. Data baru menimpa slot lama bila muat
(ukuran file CPK tidak berubah), kalau tidak ditaruh di akhir file. Data yang dipakai bersama beberapa entri tidak pernah
ditimpa. Ini yang paling aman untuk game yang rewel terhadap struktur CPK.

**Mode tulis ulang (bila ada file ditambah/dihapus).** CPK ditulis ulang utuh ke file baru: area header 0x800 byte, tabel `TOC` di 0x800, lalu setiap file diratakan ke
kelipatan 0x800. Byte file lama disalin apa adanya (file terkompresi tetap terkompresi); file yang ditambahkan disimpan
tanpa kompresi. Nama file di dalam CPK tidak peka huruf besar/kecil saat menimpa.

## XFBIN

Struktur yang **terbukti dari dua file contoh** (`3kksacc1.xfbin`, `3kksbod1.xfbin`) dan dipakai parser:

- Kontainer NUCC big-endian: tabel tipe/path/nama/peta chunk, lalu halaman (page) berisi chunk. Indeks peta chunk bersifat lokal per halaman.
- Chunk: Null, Page, Texture (NTP3/NUT), Model (NDP3), Clump, Coord (tulang), Material, Dynamics.
- NDP3: vertex tipe `0x06` (kaku) dan `0x11` (skin, 4 bone + weight) dengan UV `0x12`/`0x22`; indeks berupa triangle strip dengan restart `0xFFFF`. Normal = half float.
- Texture: DXT1/DXT3/DXT5 dan RGB565 (NUT); DDS (DXT) bila ditemukan di CPK yang sama.
- Koordinat Z-up dikonversi ke Y-up; rotasi Coord = Euler derajat Rx·Ry·Rz.
- Hasil pada contoh: 247 chunk, 26 mesh, 17.603 vertex, 18.388 segitiga, 191 bone, 5 texture, 9 material.

**Belum diketahui / tidak ditebak** (daftar lengkapnya ada di COPY DEBUG INFO): beberapa field header (`0x14..0x1b`, `0x40`), field Clump dan Coord yang belum jelas fungsinya, flag material, isi chunk Dynamics, field prefix Model, blok material/flag di NDP3, tipe vertex dan UV selain yang di atas, serta **format animasi** (contoh tidak berisi chunk animasi, jadi panel animasi dinonaktifkan dengan pesan "Animation parser belum tersedia untuk format ini."). Bagian yang tak bisa dibaca tidak dipalsukan: mesh itu dilewati, peringatan dicatat (Unsupported XFBIN structure / Unknown chunk / Invalid vertex buffer / Invalid index buffer / Missing texture / Unsupported compression) dan bagian lain tetap ditampilkan. Texture dicari di dalam XFBIN lalu di CPK yang sama (nama file `.nut`/`.dds`); jika tidak ada, material default dipakai dengan peringatan "Texture tidak ditemukan".

Batas keamanan memori: XFBIN maksimal 160 MiB, texture preview maksimal 1024 px, parsing di thread latar, GPU dibebaskan saat layar ditutup.

**Menguji:** `gradle :app:testDebugUnitTest` menjalankan tes sintetis; untuk tes file asli letakkan kedua `.xfbin` di satu folder lalu `XFBIN_SAMPLE_DIR=/folder gradle :app:testDebugUnitTest` (tanpa variabel itu tes sampel dilewati). Di aplikasi: buka CPK berisi `.xfbin` → ketuk file → **3D Preview**; hasil yang diharapkan untuk contoh: angka MODEL INFO di atas dan model tampil utuh.

## Batasan (jujur)

- **3D Preview baru diverifikasi lewat tes Kotlin pada dua file contoh; kode OpenGL/UI hanya diuji lewat build CI, belum di perangkat.** `targetSdk` tetap 35.

- **Belum diuji dengan CPK asli maupun di dalam game.** Inti CPK diuji dengan tes round-trip (tulis → baca) dan
  dekompresi CRILAYLA dengan data buatan, bukan dengan file CPK dari game. Coba dulu dengan salinan file.
- CPK berbasis ID tanpa nama file (tabel `ITOC`) belum didukung; aplikasi menampilkan pesan jelas.
- Tabel `ETOC`/`ITOC`/`GTOC`/`HTOC` tidak ikut ditulis ulang, dan flag `Sorted` dimatikan bila ada file baru ditambahkan
  (urutan file asli dipertahankan, file baru ditaruh di akhir).
- Satu entri maksimal 4 GiB (batas format). Entri terkompresi dibaca penuh ke memori saat diekstrak.
- Nama dalam CPK dibaca sebagai UTF-8.
- Untuk "menimpa" CPK asli, simpan dengan nama lain lalu ganti manual; aplikasi menolak menulis ke file yang sedang dibuka.
