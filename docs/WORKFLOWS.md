# Workflows (draft, Tahap 1)

Workflow = file JSON berisi langkah-langkah. Tidak ada kode di dalamnya.

## Contoh

```json
{
  "schema": 1,
  "id": "find-song-duration",
  "name": "Cari durasi lagu",
  "inputs": ["song"],
  "steps": [
    {"id": "open", "action": "open_app", "args": {"name": "Playlists"}},
    {"id": "type", "action": "type_text", "args": {"target": "Song", "text": "{{song}}"}},
    {"id": "read", "action": "read_row", "args": {"label": "{{song}}"}, "saveAs": "row"},
    {"id": "show", "action": "show_result", "args": {"text": "{{row}}"}}
  ]
}
```

## Aturan

- `inputs`: nilai yang diminta sebelum dijalankan, dipakai lewat `{{nama}}`.
- `saveAs`: simpan output langkah ke variabel untuk langkah berikutnya.
- `runIf`: `{"var": "found", "op": "equals|not_equals|contains", "value": "true"}`.
- `onError`: `stop` (default) atau `continue`.
- Maksimal 50 langkah. Variabel harus sudah didefinisikan sebelum dipakai.

## Keamanan (tidak bisa diubah dari file workflow)

1. Aksi yang mengubah sesuatu (`mutating`) selalu minta konfirmasi.
2. Aksi tak dikenal, argumen kurang, atau variabel tak terselesaikan membatalkan eksekusi.
3. Nilai variabel (misalnya teks dari layar) tidak pernah diperlakukan sebagai template lagi.
4. Batalkan kapan saja lewat `isCancelled`.

## Menyambungkan ke aplikasi

1. Sesuaikan nama dan flag `mutating` di `ActionRegistry.default()` dengan aksi Control yang asli.
2. Implementasikan `ActionExecutor` yang memanggil aksi tersebut.
3. Implementasikan `Confirmer` memakai UI konfirmasi yang sudah ada (preview + tombol Stop).
4. Jalankan `WorkflowRunner.run(...)` di luar main thread.

Dependensi: `org.json` sudah ada di Android. Untuk unit test JVM, `build.gradle.kts` sudah memuat
`testImplementation("org.json:json:20240303")`; JUnit 4 sudah ada.

Status: belum dikompilasi atau dijalankan. Jalankan `./gradlew testTypedDebugUnitTest` dan laporkan hasilnya.
