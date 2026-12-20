# FitnessKind – Google Play Store Release Kit (`de.fitnesskind.app`)

Stand: **21. Dezember 2026 (Europe/Berlin)** · Ziel-Paket-ID: **`de.fitnesskind.app`** · App-Name: **`FitnessKind`**

Dieses Dokument enthält **alles Copy-Paste-fertig**, was du für das Anlegen und Veröffentlichen der **FitnessKind Member App** im **Google Play Store** brauchst.

---

## 1. Technische Voraussetzungen (bereits im Code & CI erfüllt)
- **Endgültige Paket-ID (`play` Flavor):** `de.fitnesskind.app` (in Firebase `fitnessapp-c2e81` als `1:528142173067:android:f1d69b014ff3106a05658e` samt Release-SHA-256 registriert — **100 % gemeinsame Cloud-Daten**).
- **Direkt-Updater (`direct` Flavor):** `com.example.fitnesskindv6` bleibt parallel im GitHub-Release als `.apk` erhalten.
- **Signiertes App Bundle (`.aab`):** Wird bei jedem Push auf `master` automatisch von GitHub Actions als `FitnessKind-PlayStore-de.fitnesskind.app-bXX.aab` gebaut, mit dem festen Release-Keystore signiert und auf **16-KB-ELF-Konformität** + **Play-Store-Manifest-Policy** geprüft.
- **Play-Store-Policy-Bereinigung im `play`-Build:**
  - Kein `REQUEST_INSTALL_PACKAGES` (Updates laufen im Play-Build über Google Play Store)
  - Kein `ACCESS_BACKGROUND_LOCATION` und kein `FOREGROUND_SERVICE_LOCATION` (Standort nur im Vordergrund für C.Map & Studios)
  - Kein `READ_MEDIA_IMAGES` / `READ_MEDIA_VIDEO` / `READ_EXTERNAL_STORAGE` (Android System Photo Picker)
  - Pflicht-Property `PROPERTY_SPECIAL_USE_FGS_SUBTYPE` auf `TrainingService`
  - Echte **In-App-Kontolöschung** unter *Menü → System & Daten → Konto dauerhaft löschen* (`POST /api/account/delete`)
  - Melden- & Blockieren-Funktion für Nutzer/Community vorhanden

---

## 2. Live HTTPS Policy-URLs (sofort für Play Console nutzbar)
*(Später jederzeit auf deine eigene Mittwald-Domain umstellbar!)*
- **Datenschutzerklärung (Privacy Policy & Health Connect):**  
  `https://fitnesskind-bitme-3d-worker-528142173067.europe-west3.run.app/legal/privacy`
- **Konto- & Datenlöschung (Account Deletion URL):**  
  `https://fitnesskind-bitme-3d-worker-528142173067.europe-west3.run.app/legal/account-deletion`
- **Kinderschutz & CSAE-Standards (Child Safety Standards URL):**  
  `https://fitnesskind-bitme-3d-worker-528142173067.europe-west3.run.app/legal/child-safety`

---

## 3. Schritt-für-Schritt-Anleitung für Google Play Console

### Schritt 1: Entwicklerkonto anlegen
1. Öffne [https://play.google.com/console/signup](https://play.google.com/console/signup) mit deinem Google-Konto.
2. Kontotyp wählen: **Privatkonto** (oder **Unternehmen** mit D-U-N-S-Nummer — Firmenkonten sparen die 12-Tester-Pflicht!).
3. Einmalige Registrierungsgebühr (**25 USD**) bezahlen & Ausweis-/Identitätsprüfung abschließen (dauert meist 1–3 Werktage).

### Schritt 2: App in der Play Console erstellen
1. **Alle Apps → App erstellen**
2. **App-Name:** `FitnessKind`
3. **Standardsprache:** `Deutsch (Deutschland)`
4. **App oder Spiel:** `App` · **Kostenlos**
5. Richtlinien bestätigen → **App erstellen**.

### Schritt 3: `.aab` hochladen & Play App Signing aktivieren
1. Lade aus dem neuesten GitHub-Release von `FitnessKindV6` die Datei **`FitnessKind-PlayStore-de.fitnesskind.app-bXX.aab`** herunter.
2. Gehe in der Play Console zu **Testen → Geschlossener Test (Closed Testing)** *(oder erst **Interner Test** zum eigenen Sofort-Testen!)*.
3. **Play App Signing:** „Google den App-Signaturschlüssel verwalten lassen“ auswählen (unsere `.aab` ist bereits mit deinem festen Upload-Key `bb54247a...` signiert!).
   - *Wichtig:* Sobald Google den finalen Play-App-Signing-SHA-256 anzeigt (unter *Einrichtung → App-Signatur*), kopiere diesen SHA-256 zusätzlich in die Firebase Console (`fitnessapp-c2e81` → Android-App `de.fitnesskind.app` → SHA-Fingerabdrücke), damit alle Play-Store-Installationen verifiziert sind!
4. `.aab` hochladen, Versionshinweise eintragen und speichern.

---

## 4. Copy-Paste Store-Texte (Deutsch)

### App-Name (max. 30 Zeichen)
`FitnessKind`

### Kurzbeschreibung (max. 80 Zeichen — aktuell 77 Zeichen)
`Dein Trainings- & Studio-Begleiter: Pläne, Kurse, Vitalwerte, C.Map & Chat.`

### Vollständige Beschreibung (Copy-Paste)
```text
FitnessKind ist dein moderner Begleiter für Training, Fitnessstudio, Community und Gesundheit – alles in einer übersichtlichen App.

TRAINING & FORTSCHRITT
• Eigene Trainingspläne erstellen, abonnieren und live im aktiven Trainingsmodus mit Satz-, Gewichts- und Pausentimer verfolgen
• Komplette Trainingshistorie & Kalenderübersicht für deinen echten Fortschritt
• Kurse, Challenges und Studio-Wettkämpfe im Blick behalten

VITALWERTE & HEALTH CONNECT
• Optional per Android Health Connect deine echten Schritte, Herzfrequenz, verbrannten Kalorien, Schlaf- und Aktivitätswerte sicher in deinem persönlichen Vitalwerte-Bereich anzeigen
• Volle Kontrolle: Deine Gesundheitsdaten werden niemals verkauft oder für Werbung genutzt

STUDIO, C.MAP & COMMUNITY
• Finde dein Studio, öffne die interaktive Community-Karte (C.Map) und bleibe mit Freunden in Kontakt
• Direktnachrichten, Gruppenchats, Kundenservice-Chat und eigene BitMe-Avatare
• Integrierte Melden- und Blockieren-Funktionen für eine respektvolle Community

DATENSCHUTZ & KONTROLLE
• Verschlüsselte Übertragung (HTTPS/TLS)
• Keine dauerhafte Hintergrund-Standortverfolgung
• Dein Konto und deine App-Daten lassen sich jederzeit direkt in der App unter „System & Daten → Konto dauerhaft löschen“ entfernen
```

### Grafik-Checkliste (für Play Console „Store-Eintrag“)
- **App-Symbol:** `512 × 512 px`, PNG (32-Bit, ohne Transparenz-Randfehler) — Vorlage vorhanden unter `WebToolFKWindowsApp/build/splash-emblem.png`
- **Funktionsgrafik (Feature Graphic):** `1024 × 500 px`, PNG/JPG (schwarzer FitnessKind-Hintergrund, roter Akzent, Logo + Slogan)
- **Handy-Screenshots:** Mindestens **2 (besser 4–6)** echte Screenshots (16:9 oder 9:16, z. B. Homescreen, Trainingsplan, Aktives Training, Vitalwerte, C.Map, Community/Chat)

---

## 5. Pflicht-Formulare in der Play Console (App-Inhalte)

### A. Datensicherheit (Data Safety)
- **Erhebt oder teilt deine App Nutzerdaten?** → **Ja**
- **Werden alle erhobenen Nutzerdaten bei der Übertragung verschlüsselt?** → **Ja** (HTTPS/TLS)
- **Können Nutzer die Löschung ihrer Daten beantragen?** → **Ja** → Account Deletion URL eintragen:  
  `https://fitnesskind-bitme-3d-worker-528142173067.europe-west3.run.app/legal/account-deletion`
- **Erhobene Datentypen (alle: „Erhoben“, NICHT „Geteilt“ mit Werbenetzwerken, Zweck: App-Funktionen / Kontoverwaltung):**
  1. **Persönliche Daten:** Name, E-Mail-Adresse, Benutzer-IDs
  2. **Standort:** Ungefährer / Genauer Standort *(optional, nur bei geöffneter App für C.Map & Studios)*
  3. **Gesundheit & Fitness:** Fitnessinformationen / Gesundheitsinformationen *(optional, nur bei freigegebenem Health Connect)*
  4. **Nachrichten:** In-App-Nachrichten *(Chats & Support)*
  5. **Fotos & Videos:** Fotos *(optional, Profilbild / Chat-Anhang per System Photo Picker)*
  6. **App-Aktivitäten & App-Infos:** In-App-Interaktionen / Diagnose (Firebase)

### B. Gesundheits-Apps (Health Apps / Health Connect Deklaration)
- **Kategorie auswählen:** `Aktivität und Fitness` (`Activity and Fitness`)
- **Privacy Policy URL:** `https://fitnesskind-bitme-3d-worker-528142173067.europe-west3.run.app/legal/privacy`
- **Begründung für Google-Prüfer (Copy-Paste Englisch/Deutsch):**  
  `FitnessKind reads Health Connect metrics (steps, heart rate, calories burned, sleep, weight, distance, hydration, oxygen saturation) strictly in read-only mode after explicit user opt-in to display personal workout progress and daily fitness targets inside the Vitalwerte screen. Data is never sold or used for advertising.`

### C. Kinderschutz-Standards (CSAE — Pflicht für Social/Chat-Apps)
- **Öffentliche Standards-URL:** `https://fitnesskind-bitme-3d-worker-528142173067.europe-west3.run.app/legal/child-safety`
- **In-App-Meldefunktion vorhanden?** → **Ja** (Melden & Blockieren in Profilen/Community)

### D. App-Zugriff (Test-Zugang für das Google-Prüfteam — SEHR WICHTIG!)
- Da die App einen Login hat, **muss** unter *App-Inhalte → App-Zugriff* ein funktionierendes Demo-Mitgliedskonto hinterlegt werden!
- Lege dafür im Studio Manager (oder per Registrierung in der App) einen normalen Test-Nutzer an (z. B. `playreviewer`, Rolle `member`, `accountStatus = mitglied`, kein Admin!), trage Benutzername + Passwort in der Play Console unter „Anweisungen für den App-Zugriff“ ein und lösche dieses Konto **nicht**, solange Reviews laufen.

### E. Geschlossener Test (Closed Testing — Pflicht bei neuem Privatkonto)
- Google verlangt vor der „Produktion“-Freigabe bei neuen persönlichen Konten:
  - Mindestens **12 Opt-in-Tester** (Freunde, Familie, Test-Konten mit echten Google-Konten)
  - Die Tester müssen **14 Tage am Stück** im geschlossenen Test angemeldet bleiben und die App aktiv öffnen/nutzen.
- Danach wird in der Play Console der Button **„Produktionszugriff beantragen“** freigeschaltet!
