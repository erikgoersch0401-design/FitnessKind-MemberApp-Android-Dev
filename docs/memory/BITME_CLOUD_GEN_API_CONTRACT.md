# BitMe Cloud-Generierung — Verbindlicher API-Vertrag & Job-Datenmodell (v1.0.0)

- **Version:** `1.0.0` (festgeschrieben am **19.12.2026, 18:28 Uhr MEZ**, `Europe/Berlin`)
- **Gültigkeit:** Einziger verbindlicher Vertrag für **Cloud Run Worker** (`WebToolFK/bitme-3d-worker`), **WebApp & Studio Manager** (`WebToolFK`), **Windows Studio Manager** (`WebToolFKWindowsApp`), **Windows Member App** (`WebAppFKWindowsApp`) und **Android App** (`FitnessKindV6`).
- **Aufbauend auf (nicht doppelt gebaut):** Bestehende Cloud-Sprites (`bitme_templates`, `BitMeCloudCatalog.kt`, `BitMeRenderer.kt`, `bitme-engine.js`, Release `v2.1-b13`).

---

## 1. Endpunkte (Cloud Run Service `fitnesskind-bitme-3d-worker`, Region `europe-west3`)

Basis-URL wird **niemals** in Clients hartcodiert, sondern dynamisch aus Firestore `public_config/bitme_generator.workerBaseUrl` gelesen.

| Methode & Pfad | Authentifizierung | Zweck | Antwortzeit-Ziel |
|---|---|---|---|
| `GET /api/bitme/health` | Öffentlich / optional Admin-Token | Live-Gesundheitsprüfung: aktive Region, Motor-Status (`disabled`, `motor_a_meshy`, `motor_a_tripo`, `motor_b_gpu_phase2`), ob Secret Manager Key vorhanden (`hasMotorASecret: true/false`, **niemals** der Key selbst!), Vertex-Status, Queue-Modus, `checkedAtBerlin`. | `< 300 ms` |
| `POST /api/bitme/generate` | Pflicht: `Authorization: Bearer <Firebase ID-Token>` | Prüft `accountStatus`, globale Sperre/Kill-Switch, Monats-Kostenlimit, Tarif-Kontingent + max. 1 aktiver Job in einer **atomaren Firestore-Transaktion** (idempotent via `idempotencyKey`), stellt Job asynchron in die **Job-Queue** ein und gibt sofort `202 Accepted` + `jobId` zurück. **Kein synchroner 45–90s Langläufer!** | `< 800 ms` |
| `GET /api/bitme/jobs/active` | Pflicht: `Authorization: Bearer <Firebase ID-Token>` | Liefert den aktuell aktiven (oder zuletzt abgeschlossenen) Job des eingeloggten Nutzers plus sein berechnetes Restkontingent (`remaining`, `limit`, `used`, `monthKey`, `tariffId`, `source`, `checkedAtBerlin`) zur **Wiederaufnahme nach App-Neustart / Prozess-Tod**. | `< 400 ms` |
| `POST /api/bitme/cleanup-selfie` | Pflicht: `Authorization: Bearer <Firebase ID-Token>` | Löscht ein verwaistes Roh-Selfie (`bitme_selfie_inputs/{uid}/...`) sofort, falls der Client nach Upload abbricht oder der Jobstart fehlschlägt. | `< 400 ms` |
| `POST /api/bitme/cleanup-account` | Pflicht: `Authorization: Bearer <Firebase ID-Token>` (Owner oder Admin) | Löscht alte persönliche BitMe-Renders (`bitme_renders/{uid}/`) und private GLBs (`bitme_private_glb/{uid}/`) bei Konto-Löschung oder Reset (berührt `profilePicUrl` niemals). | `< 1500 ms` |
| `POST /internal/process-job` | Intern (Cloud Pub/Sub Push OIDC oder Cloud Tasks OIDC + internes Worker-Token) | Asynchroner Queue-Worker: führt Vertex-Stilisierung → Motor A (Meshy/Tripo3D) → GLB-Normalisierung & 512×512 Sprite-Rendering → Qualitäts-Check → Storage-Upload (GLB privat, Sprites versioniert) → Profil-Update → Selfie-Löschung aus. Bei jedem Fehler: automatische **Kontingent-Rückbuchung** & Selfie-Löschung. | Asynchron (`<= 300 s`) |
| `POST /internal/cleanup-orphans` | Intern (Cloud Scheduler OIDC oder Admin-Token) | Räumt verwaiste `queued`/`running`-Jobs (`> 15 Min.`) inkl. Kontingent-Rückbuchung sowie verwaiste Selfies in `bitme_selfie_inputs/` (`> 2 Std.`) auf. | Asynchron |

---

## 2. Feste Statuswerte, Presets & Fehlercodes

### 2.1 Job-Statuswerte (`bitme_generation_jobs/{jobId}.status`)
- `queued` (`10 %`): In Warteschlange eingereiht
- `stylizing` (`30 %`): Vertex-AI erstellt FitnessKind-Ganzkörper-Vorlage
- `generating_3d` (`55 %`): Motor A (Meshy / Tripo3D) erzeugt 3D-Modell (GLB)
- `rendering_sprites` (`85 %`): Headless Three.js normalisiert GLB, rendert `512×512` Voll- & Kopf-Sprites und führt Qualitäts-Check durch
- `completed` (`100 %`): Fertig – Sprites im Profil gespeichert, Roh-Selfie gelöscht, alte Renders bereinigt
- `failed` (`0 %`): Abgebrochen – deutsche Ursache + nächster Schritt gesetzt, Kontingent automatisch zurückgebucht, Roh-Selfie gelöscht

### 2.2 Stil-Presets (`stylePreset`)
- `sport_fitness`: **Sport & Fitness** (Studio-Sportoutfit, athletischer FitnessKind-Stil)
- `casual_street`: **Casual Street** (moderner Alltagslook, Sneaker, lockere Passform)
- `studio_coach`: **Studio Coach** (dunkler Trainer-Look mit klaren Kontraststreifen)
- `athletic`: **Athletisch** (betont sportliche Figur im Trainings-Look)

### 2.3 Verbindliche Fehlercodes (`errorCode`)
| Fehlercode | HTTP | Kontingent-Wirkung | Deutsche Meldung & nächster Schritt |
|---|---|---|---|
| `SYSTEM_DISABLED` | 503 | Kein Abzug | System ist im Studio Manager derzeit deaktiviert. Nächster Schritt: Admin-Freischaltung abwarten. |
| `KILL_SWITCH_ACTIVE` | 503 | Kein Abzug | Not-Aus-Schalter aktiv – 3D-Generierung vorübergehend pausiert. |
| `GLOBAL_BUDGET_REACHED` | 503 | Kein Abzug | Globales Monats-Kostenlimit erreicht. Nächster Schritt: Studio-Admin informiert und prüft Budget. |
| `MEMBERSHIP_REQUIRED` | 403 | Kein Abzug, kein Job | Die 3D-BitMe-Erstellung ist aktiven FitnessKind-Mitgliedern vorbehalten. Interessenten, Gäste und ehemalige Mitglieder können keine Generierung starten. |
| `QUOTA_EXCEEDED` | 429 | Kein Abzug | Monatliches Kontingent für deinen Tarif ist aufgebraucht. Nächster Schritt: Nächsten Monat erneut versuchen oder Tarif im Studio anfragen. |
| `ACTIVE_JOB_EXISTS` | 409 | Kein Abzug | Es läuft bereits eine BitMe-Generierung für dein Konto (max. 1 aktiver Job). Der laufende Job wird wieder aufgenommen. |
| `CONSENT_REQUIRED` | 400 | Kein Abzug | Bitte bestätige zuerst die Einwilligung zur Verarbeitung des Fotos (inkl. Übermittlung an Meshy/Tripo3D bei Motor A). |
| `INVALID_SELFIE_INPUT` | 400 | Kein Abzug | Foto ungültig, zu groß (> 5 MB) oder nicht im privaten Upload-Pfad gefunden. |
| `PROVIDER_SECRET_MISSING` | 503 | Rückbuchung | Motor-A-API-Key ist im Google Cloud Secret Manager noch nicht eingerichtet. Nächster Schritt: Admin hinterlegt Secret `MESHY_API_KEY` oder `TRIPO_API_KEY`. |
| `MOTOR_B_PHASE_2_ONLY` | 501 | Rückbuchung | Motor B (eigene Open-Source-GPU Hunyuan3D-2/TRELLIS) ist als Phase 2 vorbereitet und noch nicht live. Nächster Schritt: Im Studio Manager Motor A wählen. |
| `STYLIZATION_FAILED` | 502 | Rückbuchung | Vertex-AI-Stilisierung fehlgeschlagen oder Foto ungeeignet (kein stiller Qualitätsverlust). Kontingent wurde zurückgebucht; bitte klares Frontal-Foto bei gutem Licht wählen. |
| `PROVIDER_TIMEOUT` | 504 | Rückbuchung | Zeitüberschreitung beim 3D-Anbieter (Meshy/Tripo3D). Kontingent wurde automatisch zurückgebucht; bitte in einigen Minuten erneut versuchen. |
| `SPRITE_QUALITY_FAILED` | 502 | Rückbuchung | Qualitäts-Check des gerenderten Sprites nicht bestanden (leer, abgeschnitten oder zu dunkel). Kontingent wurde automatisch zurückgebucht. |

---

## 3. Firestore-Datenmodell & Sicherheitsgrenzen

### 3.1 `public_config/bitme_generator` (Lesbar für alle angemeldeten Standard-Nutzer, **ZERO Secrets**, Schreiben nur Admin)
```json
{
  "contractVersion": "1.0.0",
  "enabled": false,
  "killSwitch": false,
  "workerBaseUrl": "https://fitnesskind-bitme-3d-worker-...run.app",
  "activeMotor": "disabled",
  "activeMotorLabel": "Deaktiviert (interner Test)",
  "stylizeEnabled": true,
  "monthlyLimitDefault": 3,
  "tariffLimits": {
    "standard": 3,
    "basic": 3,
    "premium": 5,
    "vip": 8
  },
  "privacyNoticeText": "Dein Foto wird privat hochgeladen, über Google Vertex AI in eine FitnessKind-Ganzkörper-Vorlage umgewandelt und bei Motor A zur 3D-Erzeugung an Meshy / Tripo3D übermittelt (Aufbewahrung beim Anbieter nur für die Auftragsverarbeitung gemäß Anbieter-Richtlinie). Dein Roh-Selfie wird sofort nach Abschluss oder Fehler automatisch gelöscht (zusätzlich 24h-Bucket-Lifecycle). Dein normales Profilbild bleibt unberührt.",
  "updatedAt": 1797701280000,
  "updatedAtBerlin": "19.12.2026, 18:28 Uhr (MEZ)",
  "updatedBy": "Studio Admin"
}
```

### 3.2 `webtool_config/bitme_render_provider` (**Strikt nur Admin lesen/schreiben**, **ZERO Klartext-Secrets**)
```json
{
  "contractVersion": "1.0.0",
  "activeMotor": "disabled",
  "enabled": false,
  "killSwitch": false,
  "workerBaseUrl": "https://fitnesskind-bitme-3d-worker-...run.app",
  "stylizeEnabled": true,
  "stylizeModel": "gemini-2.5-flash-image",
  "stylizeRegion": "europe-west4",
  "monthlyLimitDefault": 3,
  "tariffLimits": { "standard": 3, "basic": 3, "premium": 5, "vip": 8 },
  "globalMonthlyBudgetEur": 50.0,
  "estimatedCostPerJobEur": 0.25,
  "motorAPreferred": "meshy",
  "motorBStatus": "phase_2_prepared",
  "secretRefMeshy": "projects/fitnessapp-c2e81/secrets/MESHY_API_KEY",
  "secretRefTripo": "projects/fitnessapp-c2e81/secrets/TRIPO_API_KEY",
  "updatedAt": 1797701280000,
  "updatedAtBerlin": "19.12.2026, 18:28 Uhr (MEZ)",
  "updatedBy": "Studio Admin"
}
```

### 3.3 `bitme_generation_jobs/{jobId}` (Lesen: nur Owner oder Admin; **Schreiben: ausschließlich Server Admin SDK**)
```json
{
  "contractVersion": "1.0.0",
  "jobId": "job_...",
  "idempotencyKey": "idem_...",
  "uid": "<firebase_uid>",
  "accountStatusChecked": "active",
  "tariffKey": "standard",
  "isAdminRun": false,
  "motor": "motor_a_meshy",
  "stylePreset": "sport_fitness",
  "stylizeEnabled": true,
  "consentAccepted": true,
  "consentVersion": "2026-12-19-v1",
  "status": "queued",
  "progressPercent": 10,
  "stageLabel": "Auftrag in Warteschlange…",
  "inputStoragePath": "bitme_selfie_inputs/<uid>/selfie_....jpg",
  "selfieDeletedAt": 0,
  "privateGlbStoragePath": "",
  "spriteFullUrl": "",
  "spriteHeadUrl": "",
  "spriteFullPath": "",
  "spriteHeadPath": "",
  "spriteVersion": 0,
  "qualityCheck": null,
  "quotaMonthKey": "2026-12",
  "quotaConsumed": true,
  "quotaRefunded": false,
  "estimatedCostEur": 0.25,
  "errorCode": "",
  "errorGerman": "",
  "nextStepGerman": "",
  "source": "Cloud Run Worker (europe-west3)",
  "createdAt": 1797701280000,
  "createdAtBerlin": "19.12.2026, 18:28 Uhr (MEZ)",
  "updatedAt": 1797701280000,
  "updatedAtBerlin": "19.12.2026, 18:28 Uhr (MEZ)"
}
```

### 3.4 `bitme_usage/{uid}_{YYYY-MM}` & `bitme_global_usage/{YYYY-MM}` (Schreiben ausschließlich Server Admin SDK)
- `bitme_usage/{uid}_{YYYY-MM}` (Lesen: Owner oder Admin): `uid`, `monthKey`, `usedCount`, `limitAtLastCheck`, `activeJobId`, `activeJobUpdatedAt`, `updatedAt`, `updatedAtBerlin`.
- `bitme_global_usage/{YYYY-MM}` (Lesen: nur Admin): `monthKey`, `totalJobsCompleted`, `totalJobsFailed`, `totalEstimatedCostEur`, `budgetLimitEur`, `updatedAt`, `updatedAtBerlin`.

---

## 4. Mitgliedschaftsprüfung (`accountStatus` als einzige Quelle)
- Der Worker liest serverseitig ausschließlich `users/{uid}.accountStatus` (plus Admin-Rolle `role` / Custom Claim `admin == true` für unbegrenzte Admin-Tests).
- **Erlaubt:** `active`, `aktiv`, `member`, `mitglied`, `vip` (oder Admin-Rolle).
- **Strikt abgelehnt (`403 MEMBERSHIP_REQUIRED`, kein Job, keine Kosten):** `prospect`, `interessent`, `guest`, `gast`, `inactive`, `inaktiv`, `cancelled`, `gekuendigt`, `expired`, `former`, `ehemalig`, `suspended`, `gesperrt`, `pending`, leer/fehlend.

---

## 5. GLB-Privatsphäre, Sprite-Auslieferung & Bereinigung
- **GLB-Ablage (`bitme_private_glb/{uid}/gen_{jobId}.glb`):** **Strikt privat**, `storage.rules` verbietet jeglichen Client-Zugriff (`allow read, write: if false;`), Upload erfolgt per Admin SDK **ohne** `firebaseStorageDownloadTokens`-Metadaten → es existiert **keine** öffentliche Download-URL.
- **Sprite-Auslieferung (`bitme_renders/{uid}/gen_{jobId}_v{ver}_full.png` & `_head.png`):** Entscheidung = **versionierte, eindeutig benannte Firebase-Storage-Sprite-URLs** (mit neuem Pfad + frischem Token pro Version → sicheres Cache-Busting, CORS `*`, direkt kompatibel mit `BitMeCloudCatalog.kt` & `bitme-engine.js`, kein Ablaufproblem wie bei kurzlebigen 15-Minuten-Signed-URLs).
- **Löschen alter Renders:** Nach erfolgreichem Profil-Update löscht der Worker automatisch die vorherige `bitMeImagePath`-Sprite-Datei sowie frühere `gen_*_full.png`/`_head.png`/`bitme_private_glb/{uid}/gen_*.glb` des Nutzers; bei Konto-Löschung löscht `POST /api/bitme/cleanup-account` alle zugehörigen Renders & privaten GLBs.

---

## 6. Vertex-AI-Stilisierung & Fallback-Politik
- **Modell:** `gemini-2.5-flash-image` (Vertex AI Generative AI, `aiplatform.googleapis.com`), **Region:** `europe-west4` (EU-Datenresidenz).
- **Geschätzte Kosten pro Stilisierung:** ca. `0,03 – 0,04 €` pro Bild.
- **Quota:** Standard Vertex AI RPM-Quota des Projekts `fitnessapp-c2e81` (abgesichert durch Worker-Queue + max. 1 Job/Nutzer + globales Budget).
- **Fallback-Entscheidung (kein stiller Qualitätsverlust):** Schlägt die Vertex-Stilisierung fehl oder weist der Safety-/Plausibilitäts-Check das Bild ab (z. B. kein Gesicht / unähnlich / Fehler), **bricht der Job sauber mit `STYLIZATION_FAILED` ab**, bucht das Kontingent automatisch zurück und nennt dem Mitglied den nächsten Schritt (*„Bitte ein klares, gut beleuchtetes Frontal-Foto hochladen“*). Ein stilles Durchreichen eines ungeeigneten Fotos ohne Nutzerhinweis findet nicht statt. (Nur wenn ein Admin `stylizeEnabled: false` im Studio Manager bewusst deaktiviert, wird das Bild direkt an Motor A übergeben.)
