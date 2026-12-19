# BitMe Altbestand-Inventar & Sicherung (19.12.2026, 03:25 Uhr MEZ)

## 1. Gefundener Altbestand (vollstaendige Liste vor Entfernung)

### A) 3D-GLB-Dateien (11 Dateien in Android = 446.05 MB; davon 10 BitMe-Standardmodelle zusaetzlich in WebToolFK & Windows-Apps)
| Datei | Groesse (MB) | Android-Pfad | WebTool/Windows-Pfad | Herkunft |
| :--- | ---: | :--- | :--- | :--- |
| `Anatomic_3D_Modell_for_TP.glb` | 48.31 MB | `FitnessKindV6/app/src/main/assets/models/Anatomic_3D_Modell_for_TP.glb` | `—` | KI-generierte 3D-GLB (Commit `d1c3cc17` / `b11d342`) |
| `BitME_Standard_F1.glb` | 40.2 MB | `FitnessKindV6/app/src/main/assets/models/BitME_Standard_F1.glb` | `WebToolFK/app/models/BitME_Standard_F1.glb` | KI-generierte 3D-GLB (Commit `d1c3cc17` / `b11d342`) |
| `BitME_Standard_F2.glb` | 36.59 MB | `FitnessKindV6/app/src/main/assets/models/BitME_Standard_F2.glb` | `WebToolFK/app/models/BitME_Standard_F2.glb` | KI-generierte 3D-GLB (Commit `d1c3cc17` / `b11d342`) |
| `BitME_Standard_F3.glb` | 35.65 MB | `FitnessKindV6/app/src/main/assets/models/BitME_Standard_F3.glb` | `WebToolFK/app/models/BitME_Standard_F3.glb` | KI-generierte 3D-GLB (Commit `d1c3cc17` / `b11d342`) |
| `BitME_Standard_F4.glb` | 35.67 MB | `FitnessKindV6/app/src/main/assets/models/BitME_Standard_F4.glb` | `WebToolFK/app/models/BitME_Standard_F4.glb` | KI-generierte 3D-GLB (Commit `d1c3cc17` / `b11d342`) |
| `BitME_Standard_F5.glb` | 31.61 MB | `FitnessKindV6/app/src/main/assets/models/BitME_Standard_F5.glb` | `WebToolFK/app/models/BitME_Standard_F5.glb` | KI-generierte 3D-GLB (Commit `d1c3cc17` / `b11d342`) |
| `BitME_Standard_M1.glb` | 39.95 MB | `FitnessKindV6/app/src/main/assets/models/BitME_Standard_M1.glb` | `WebToolFK/app/models/BitME_Standard_M1.glb` | KI-generierte 3D-GLB (Commit `d1c3cc17` / `b11d342`) |
| `BitME_Standard_M2.glb` | 45.87 MB | `FitnessKindV6/app/src/main/assets/models/BitME_Standard_M2.glb` | `WebToolFK/app/models/BitME_Standard_M2.glb` | KI-generierte 3D-GLB (Commit `d1c3cc17` / `b11d342`) |
| `BitME_Standard_M3.glb` | 45.18 MB | `FitnessKindV6/app/src/main/assets/models/BitME_Standard_M3.glb` | `WebToolFK/app/models/BitME_Standard_M3.glb` | KI-generierte 3D-GLB (Commit `d1c3cc17` / `b11d342`) |
| `BitME_Standard_M4.glb` | 49.34 MB | `FitnessKindV6/app/src/main/assets/models/BitME_Standard_M4.glb` | `WebToolFK/app/models/BitME_Standard_M4.glb` | KI-generierte 3D-GLB (Commit `d1c3cc17` / `b11d342`) |
| `BitME_Standard_M5.glb` | 37.69 MB | `FitnessKindV6/app/src/main/assets/models/BitME_Standard_M5.glb` | `WebToolFK/app/models/BitME_Standard_M5.glb` | KI-generierte 3D-GLB (Commit `d1c3cc17` / `b11d342`) |

### B) Legacy BitMe Kotlin-Dateien (5 Dateien)
- `app/src/main/java/com/example/fitnesskindv6/BitMe3DActivity.kt`
- `app/src/main/java/com/example/fitnesskindv6/BitMeActivity.kt`
- `app/src/main/java/com/example/fitnesskindv6/BitMeChatAssistantActivity.kt`
- `app/src/main/java/com/example/fitnesskindv6/BitMePhotoActivity.kt`
- `app/src/main/java/com/example/fitnesskindv6/BitMeConfiguration.kt`

### C) Legacy BitMe Layouts (5 Dateien)
- `app/src/main/res/layout/activity_bitme_3d.xml`
- `app/src/main/res/layout/activity_bit_me.xml`
- `app/src/main/res/layout/activity_bitme_chat_assistant.xml`
- `app/src/main/res/layout/activity_bitme_photo.xml`
- `app/src/main/res/layout/layout_bitme_summary_template.xml`

### D) Legacy BitMe Vector-Drawables (64 Dateien)
Alle 64 Dateien unter `app/src/main/res/drawable/` (`bg_bitme_preview.xml`, `bitme_*.xml`, `ic_bitme_*.xml`) sind vollstaendig im Archiv `bitme-legacy-sources-2026-12-19.tar.gz` gesichert (Detail-Liste in `inventory.json`).

## 2. Sicherung ausserhalb der App & Anleitung fuer Google Drive / Memory
1. **Quellcode-, Layout- & Drawable-Archiv:** Gesichert in `docs/memory/bitme-legacy-backup-2026-12-19/bitme-legacy-sources-2026-12-19.tar.gz` und zusaetzlich direkt in Eriks Google-Drive-Ordner (`1v0GTrlDL7IlYPs70mTGbwjk35cBqLTDz`) hochgeladen.
2. **Grosse 3D-GLB-Dateien (~447 MB):** Die Original-GLB-Binaerdateien bleiben dauerhaft in der Git-Historie unter Commit `b11d342` (`FitnessKindV6`) bzw. `9aebd03` (`WebToolFK`) erhalten und koennen jederzeit lokal fuer ein Google-Drive-Archiv exportiert werden:
   ```bash
   git checkout b11d342 -- app/src/main/assets/models/
   ```
   Danach den Ordner `models/` einfach in Google Drive unter `FitnessKind_Altsicherung/BitMe_3D_GLB_2026-12-19/` ablegen.
