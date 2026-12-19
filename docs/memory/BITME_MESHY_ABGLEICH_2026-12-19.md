# BitMe vs. Meshy-Referenzmodelle & Cloud-Synchronisation — Abgleich-Tabelle (19.12.2026)

- **Prüf- & Sync-Zeitpunkt:** 19.12.2026, 17:09 Uhr (Europe/Berlin, MEZ)
- **Referenzkonto:** `fk.erik23@gmail.com` (Meshy AI)
- **Seiten-Regel (unverändert):** In `Meine Generierungen` wird **ausschließlich Seite 1** betrachtet (`10/27`, `10/12`, `10/11`). **Die letzten zwei grauen Köpfe auf Seite 1** werden ignoriert (`ignoriert: nur Kopf`), **Seite 2** wird vollständig ignoriert (`nicht beachtet`).
- **Dateisuche-Beleg (alle 5 Repos):** `find ... \( -iname '*.glb' -o -iname '*.gltf' -o -iname '*.stl' \)` = **`0` Treffer** in `FitnessKindV6`, `WebToolFK`, `WebToolFKWindowsApp`, `WebAppFKWindowsApp` und `FitnessKindTogetherCoding`. Keine native 3D-Engine, kein 16-KB-Page-Size-Fehler.

---

## 1. Aufgabe 1: Abgleich-Tabelle der 7 neuen `.stl`-Dateien (`FitnessKind/05_FitnessKindTogetherCoding/Referenzbilder/`)

Alle 7 am 19.12.2026 (~17:00–17:02 Uhr MEZ) von Erik hochgeladenen `.stl`-Dateien wurden einzeln im Drive-Ordner `1rYbUWkyVU7pen9KKDaMOXd0PQG0QSBMU` geprüft (vollständig vorhanden, keine fehlend, keine beschädigt; Binär-STL-Struktur `84 + N * 50 Bytes` per Header-/Dreiecksprüfung verifiziert):

| # | Dateiname (`Referenzbilder/`) | Format | Größe (Bytes / Dreiecke) | Herkunft / Datum | Passendes GLB-Gegenstück (`BitMe_Meshy_Modelle_fk.erik23`) | Entscheidung | Grund |
|---|---|---|---|---|---|---|---|
| 1 | `Meshy_AI_athlete_stylized_avatar_3d_20261011_image-to-3d-texture.stl` | Binär-STL (ohne Textur) | 34.126.084 B (32,55 MB · 682.520 Dreiecke) | Meshy `fk.erik23` · Seite 1 (`10/11`) · Drive-Upload 19.12.2026, 17:02 MEZ (`10mi2HoM5zGiaZIGWgGvWh7BnWVS3JkwL`) | **`#09`** `09_Meshy_AI_athlete_stylized_avatar_3d_20261011_image-to-3d-texture.glb` (40,14 MB) | **nur Referenz (Geometrie)** | STL enthält keine Textur/Farbe/UVs; identisches volltexturiertes GLB `#09` vorhanden und für Cloud-GLB & 2D-Sprite benutzt. |
| 2 | `Meshy_AI_brunette_woman_fitness_avatar_3d_20261012_image-to-3d-texture.stl` | Binär-STL (ohne Textur) | 30.547.984 B (29,13 MB · 610.958 Dreiecke) | Meshy `fk.erik23` · Seite 1 (`10/12`) · Drive-Upload 19.12.2026, 17:02 MEZ (`1v8ZqEEZaQA-Td_AlGNhfMdBkay1vOnzO`) | **`#04`** `04_Meshy_AI_brunette_woman_fitness_avatar_3d_20261012_image-to-3d-texture.glb` (37,39 MB) | **nur Referenz (Geometrie)** | STL enthält keine Textur/Farbe/UVs; identisches volltexturiertes GLB `#04` vorhanden und für Cloud-GLB & 2D-Sprite benutzt. |
| 3 | `Meshy_AI_muscular_coach_avatar_3d_20261011_image-to-3d-texture.stl` | Binär-STL (ohne Textur) | 43.125.484 B (41,13 MB · 862.508 Dreiecke) | Meshy `fk.erik23` · Seite 1 (`10/11`) · Drive-Upload 19.12.2026, 17:02 MEZ (`16tGEOlDDTG7l1NcuSBvcmIM07W25Gw3U`) | **`#12`** `12_Meshy_AI_muscular_coach_avatar_3d_20261011_image-to-3d-texture.glb` (48,09 MB) | **nur Referenz (Geometrie)** | STL enthält keine Textur/Farbe/UVs; identisches volltexturiertes GLB `#12` vorhanden und für Cloud-GLB & 2D-Sprite benutzt. |
| 4 | `Meshy_AI_muscular_woman_avatar_3d_20261012_image-to-3d-texture.stl` | Binär-STL (ohne Textur) | 29.124.384 B (27,78 MB · 582.486 Dreiecke) | Meshy `fk.erik23` · Seite 1 (`10/12`) · Drive-Upload 19.12.2026, 17:00 MEZ (`1ekXvQIZZ3AtZOTjIllMca65-kFz5Iopq`) | **`#03`** `03_Meshy_AI_muscular_woman_avatar_3d_20261012_image-to-3d-texture.glb` (33,14 MB) | **nur Referenz (Geometrie)** | STL enthält keine Textur/Farbe/UVs; identisches volltexturiertes GLB `#03` vorhanden und für Cloud-GLB & 2D-Sprite benutzt. |
| 5 | `Meshy_AI_muscular_woman_lingerie_avatar_3d_20261012_image-to-3d-texture.stl` | Binär-STL (ohne Textur) | 25.943.084 B (24,74 MB · 518.860 Dreiecke, Header direkt geprüft) | Meshy `fk.erik23` · Seite 1 (`10/12`) · Drive-Upload 19.12.2026, 17:00 MEZ (`1pb7SNYSJ-TPrvD28l0TJ6C9goW9Fq-ko`) | **`#02`** `02_Meshy_AI_muscular_woman_lingerie_avatar_3d_20261012_image-to-3d-texture.glb` (32,85 MB) | **nur Referenz (Geometrie)** | STL enthält keine Textur/Farbe/UVs (direkt verifiziert); identisches volltexturiertes GLB `#02` vorhanden und für Cloud-GLB & 2D-Sprite benutzt. |
| 6 | `Meshy_AI_woman_sweatpants_avatar_3d_20261012_image-to-3d-texture.stl` | Binär-STL (ohne Textur) | 29.193.184 B (27,84 MB · 583.862 Dreiecke) | Meshy `fk.erik23` · Seite 1 (`10/12`) · Drive-Upload 19.12.2026, 17:02 MEZ (`1Kx5b9NcgYeaKunKvRMon3SsHrwQzqJua`) | **`#05`** `05_Meshy_AI_woman_sweatpants_avatar_3d_20261012_image-to-3d-texture.glb` (38,36 MB) | **nur Referenz (Geometrie)** | STL enthält keine Textur/Farbe/UVs; identisches volltexturiertes GLB `#05` vorhanden und für Cloud-GLB & 2D-Sprite benutzt. |
| 7 | `Meshy_AI_young_man_avatar_3d_20261011_image-to-3d-texture.stl` | Binär-STL (ohne Textur) | 47.914.384 B (45,69 MB · 958.286 Dreiecke) | Meshy `fk.erik23` · Seite 1 (`10/11`) · Drive-Upload 19.12.2026, 17:02 MEZ (`1kA5V_Kdp1QbfQXtpQDwwGeEUlEzi5Ygh`) | **`#10`** `10_Meshy_AI_young_man_avatar_3d_20261011_image-to-3d-texture.glb` (51,73 MB) | **nur Referenz (Geometrie)** | STL enthält keine Textur/Farbe/UVs; identisches volltexturiertes GLB `#10` vorhanden und für Cloud-GLB & 2D-Sprite benutzt. |

**Begründung Entscheidung STL vs. texturierte GLB:** STL ist ein reines Dreiecksnetz-Format für 3D-Druck/Geometrie ohne Farben, Texturen oder Materialien. Da alle 7 STL-Dateien exakte, vollständig texturierte GLB-Gegenstücke in `FitnessKind/BitMe_Meshy_Modelle_fk.erik23` haben, werden für die Cloud-Ablage und das 2D-Sprite-Rendering die **18 texturierten GLB-Dateien von Seite 1** benutzt, während die 7 STL-Dateien als geprüfte Geometrie-Referenz dokumentiert bleiben.

---

## 2. Aufgabe 2: Cloud-Ablage-Entscheidung (Firebase Storage vs. Google Drive `FitnessKind/Modelle`)

- **Gewählte Live-Cloud-Ablage für Apps & Synchronisation:** **Firebase Storage (`gs://fitnessapp-c2e81.firebasestorage.app`) + Cloud Firestore (`bitme_templates`)**
- **Warum Firebase Storage (statt direktem Google-Drive-Download in den Apps):**
  1. **Kein Virus-Scan-Blocker & kein CORS-Fehler:** Google Drive liefert für Dateien > 25 MB HTML-Bestätigungsseiten statt direkter Binärdaten und blockiert Browser-CORS (`<canvas>` / `<img>` in WebApp, Studio Manager & Windows Apps). Firebase Storage liefert direktes HTTPS-CDN (`HTTP/2 200`, `access-control-allow-origin: *`).
  2. **Eine einzige Live-Quelle für alle 4 Plattformen:** Android (`FitnessKindV6`), WebApp (`WebToolFK/app/webapp.html`), Windows Member App (`WebAppFKWindowsApp`) und Studio Manager (`WebToolFK` + `WebToolFKWindowsApp`) lesen exakt denselben Firestore-Katalog `bitme_templates` (`meshy_01`..`meshy_18`) + die dort referenzierten Firebase-Storage-URLs. Kein Hardcode, kein zweites Pflegesystem.
  3. **Cache-sichere Versionierung & Admin-Schutz:** Jeder neue Upload im Studio Manager (Admin) erzeugt eine neue Storage-Download-URL mit frischem Token, erhöht `version` und `updatedAt` (`Europe/Berlin`) und ersetzt sofort den alten Stand auf allen Clients ohne Cache-Falle. Nur Admins dürfen Modelle austauschen (`firestore.rules` `isAdmin()` + UI-Trennung Studio Manager vs. Member).
- **Rolle von Google Drive (`FitnessKind/Modelle` `1XPo1bSIEjHOfQoTQ1LVWhGXAwpi7Hx_q`):** Bleibt Eriks gut lesbares **Master-Archiv** – enthält jetzt den direkten Shortcut auf `BitMe_Meshy_Modelle_fk.erik23` (ID `1BGbBK-aDEkv8h4d6zB0VFG-2Xyoy9l26`, keine 742-MB-Duplizierung) sowie die aktuelle `meshy_catalog.json` (`1ifWC9HJ_-BsGvpE9JDU3Z1B_i8ZQTona`) und beide gerenderten 18er-Kontaktbögen (`contact_all_full.png` `1gTxGTeTKfjGagEpGQ1oGELQgzOxS1iwm`, `contact_all_head.png` `1V8hv4UgatZQUPx5tfRjpAFHe0uS5Y5QI`).

---

## 3. Vollständige Cloud-Sync-Tabelle — alle 18 Meshy-GLBs (Seite 1) & 36 gerenderten 2D-Sprites

- **Catalog-Version:** `v1.20261219.1709` · **Stand Cloud-Sync:** `19.12.2026, 17:09 Uhr (MEZ)`
- **Firebase Storage GLBs:** `gs://fitnessapp-c2e81.firebasestorage.app/bitme_meshy_glb/` (18 Dateien, `742.013.496 Bytes` ≈ `707,6 MB`)
- **Firebase Storage Sprites:** `gs://fitnessapp-c2e81.firebasestorage.app/bitme_templates/` (36 transparente `512×512` PNGs = `4.139.838 Bytes` ≈ `3,95 MB` + `meshy_catalog.json`)
- **Cloud Firestore Live-Katalog:** `bitme_templates/meshy_01` .. `bitme_templates/meshy_18` (`18/18` live verifiziert)

| # | Cloud-ID | Titel | Datum (Seite 1) | GLB-Größe | GLB SHA-256 (Präfix) | Sprite Voll / Kopf (512×512 PNG) | STL-Gegenstück |
|---|---|---|---|---|---|---|---|
| 01 | `meshy_01` | Anatomie-Muskelfigur (Textur) | 10/27 | 50.656.512 B | `02b3bb8bc49e` | 116,6 KB / 224,2 KB | — |
| 02 | `meshy_02` | Athletin Silhouette (Studio) | 10/12 | 32.850.280 B | `9bb3395944b1` | 81,0 KB / 164,8 KB | STL #5 (nur Ref) |
| 03 | `meshy_03` | Muskulöse Athletin | 10/12 | 33.144.636 B | `a107470ac3da` | 75,5 KB / 140,6 KB | STL #4 (nur Ref) |
| 04 | `meshy_04` | Fitness-Athletin (Brünett) | 10/12 | 37.385.216 B | `5d6fb1efed18` | 77,9 KB / 158,3 KB | STL #2 (nur Ref) |
| 05 | `meshy_05` | Casual Gym-Look (Jogginghose) | 10/12 | 38.363.712 B | `4e57c306f0d5` | 80,6 KB / 151,6 KB | STL #6 (nur Ref) |
| 06 | `meshy_06` | Trendy Street-Avatar | 10/11 | 37.400.592 B | `b107bb024471` | 78,5 KB / 154,2 KB | — |
| 07 | `meshy_07` | Studio-Athletin Pro | 10/11 | 42.151.216 B | `ad3f1a5060c1` | 70,9 KB / 111,7 KB | — |
| 08 | `meshy_08` | Athlet Frontal-Pose | 10/11 | 39.516.924 B | `c576cfe174a6` | 80,4 KB / 119,6 KB | — |
| 09 | `meshy_09` | Stilisierter Sport-Avatar | 10/11 | 40.135.692 B | `b7e7c951934a` | 79,8 KB / 127,6 KB | STL #1 (nur Ref) |
| 10 | `meshy_10` | Junger Studio-Athlet | 10/11 | 51.733.156 B | `d43f798ff182` | 88,8 KB / 180,8 KB | STL #7 (nur Ref) |
| 11 | `meshy_11` | Power-Bodybuilder (Stylized) | 10/11 | 47.375.504 B | `310f8b6b875a` | 103,0 KB / 185,6 KB | — |
| 12 | `meshy_12` | Muskulöser Studio-Coach | 10/11 | 48.093.816 B | `7c555de20a8b` | 101,8 KB / 190,7 KB | STL #3 (nur Ref) |
| 13 | `meshy_13` | Personal-Coach (Stylized) | 10/11 | 46.302.684 B | `c3b6061f5eb2` | 92,0 KB / 168,5 KB | — |
| 14 | `meshy_14` | Personal Avatar (Animate) | 10/11 | 45.274.920 B | `26498130cb08` | 79,6 KB / 114,2 KB | — |
| 15 | `meshy_15` | Personal Avatar (Remesh A) | 10/11 | 41.493.956 B | `adf82124eeeb` | 79,6 KB / 114,3 KB | — |
| 16 | `meshy_16` | Personal Avatar (Remesh B) | 10/11 | 41.893.776 B | `72bf79c1a362` | 79,9 KB / 113,6 KB | — |
| 17 | `meshy_17` | Personal Avatar (High-Tex) | 10/11 | 44.472.944 B | `6cc09236f994` | 79,9 KB / 118,4 KB | — |
| 18 | `meshy_18` | Anatomie-Muskelfigur (Basis-Mesh) | 10/27 | 23.767.960 B | `e825628a3561` | 68,2 KB / 87,3 KB | — |

### Ignorierte Einträge (wie vorgegeben)
- **Seite 1, letzte zwei graue Köpfe:** `ignoriert: nur Kopf` (nicht in Cloud-Katalog übernommen).
- **Seite 2 komplett:** `nicht beachtet` (nichts angesehen, heruntergeladen oder hochgeladen).
