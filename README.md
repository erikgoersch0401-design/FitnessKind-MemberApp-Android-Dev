# 🏋️ FitnessKind V6 - App & Dynamic Content Documentation

Willkommen im Repository von **FitnessKind V6**. Dieses Dokument dient als Hauptübersicht und Beschreibung für den GitHub Upload. Es erläutert die Architektur der 4 Haupt-Fragmente, die Navigationsstruktur sowie alle dynamischen Inhaltsbereiche der App.

> **Letzter GitHub-Upload:** Zuletzt am **19. Dezember 2026 um 02:15 Uhr (MEZ)** auf GitHub (`origin/master`) hochgeladen – **Goal erreicht: Alle hart einprogrammierten Alt-Studios & Fallbacks (`gymLocations`, `gymCoordinates`, `"Bergheim"`) aus `CommunityMapActivity`, `OtherUserStudiosActivity`, `StudiosActivity`, `CloudContentSyncManager`, `CommunityFragment`, `MessagesActivity` & `MenuHelper` komplett entfernt – Android-App nutzt jetzt zu 100 % Live-Studios aus Firestore (`studios`) inkl. `compileDebugKotlin` verifiziert (`BUILD SUCCESSFUL`).**

> **Automatisierter Monitoring- & WhatsApp-Reminder (10-Minuten-Intervall):**  
> Dieses README sowie die READMEs von [`WebToolFK`](https://github.com/erikgoersch0401-design/WebToolFK), [`WebToolFKWindowsApp`](https://github.com/erikgoersch0401-design/WebToolFKWindowsApp) und [`WebAppFKWindowsApp`](https://github.com/erikgoersch0401-design/WebAppFKWindowsApp) werden alle **10 Minuten** über GitHub ausgelesen, sodass der KI-Bot alle **10 Minuten** eine Status-Erinnerung per **WhatsApp** senden kann.  
> **GitHub-First-Workflow:** Alle Code- und Doku-Änderungen werden immer direkt gepusht, geprüft und mit aktuellem Zeitstempel in allen beteiligten READMEs festgehalten.

---

## 🏛️ 1. Navigation & Layout-Architektur (4 Haupt-Fragmente)

Die App verwendet [`ProfileActivity.kt`](app/src/main/java/com/example/fitnesskindv6/ProfileActivity.kt) als zentralen Haupt-Host-Container für die Navigation.

### Layout-Struktur:
- **Top Hotbar:** Profilbild-Schnellzugriff & Hauptmenü-BottomSheet.
- **Fragment-Container (`R.id.fragment_container`):** Dynamischer Bereich für das Auswechseln des aktiven Fragments.
- **Bottom Navigation Bar:** 4 Haupt-Tabs für den schnellen Wechsel zwischen den Kernbereichen.

```
┌─────────────────────────────────────────────────────────┐
│ [Profil-Button]             FitnessKind            [Menü]│  <- Top Hotbar
├─────────────────────────────────────────────────────────┤
│                                                         │
│                                                         │
│                [ Aktives Fragment ]                    │  <- Fragment Container
│                                                         │
│                                                         │
├─────────────┬─────────────┬──────────────┬──────────────┤
│  0: Home    │ 1: Training │ 2: Community │  3: KI-Coach │  <- Bottom Navigation
└─────────────┴─────────────┴──────────────┴──────────────┘
```

---

### Die 4 Haupt-Fragmente im Detail:

| Tab-ID | Fragment-Klasse | Position | Inhalt & Funktionsumfang |
| :--- | :--- | :--- | :--- |
| **0** | [`HomeFragment.kt`](app/src/main/java/com/example/fitnesskindv6/HomeFragment.kt) | 1. Tab (Links) | **Home & Newsfeed:** News-Banner-Carousel, Wetter-Banner, Tagesübersicht, Check-In-Status & Crown-Punkte. |
| **1** | [`TrainingFragment.kt`](app/src/main/java/com/example/fitnesskindv6/TrainingFragment.kt) | 2. Tab | **Trainingsbereich (2x2 Grid):**<br>• *Vitalwerte* ([`VitalwerteActivity.kt`](app/src/main/java/com/example/fitnesskindv6/VitalwerteActivity.kt))<br>• *Wettkämpfe & Kurse* ([`WettkampfActivity.kt`](app/src/main/java/com/example/fitnesskindv6/WettkampfActivity.kt))<br>• *Trainingspläne* ([`TrainingsplaeneActivity.kt`](app/src/main/java/com/example/fitnesskindv6/TrainingsplaeneActivity.kt))<br>• *Workout-Historie* ([`WorkoutHistoryActivity.kt`](app/src/main/java/com/example/fitnesskindv6/WorkoutHistoryActivity.kt)) |
| **2** | [`CommunityFragment.kt`](app/src/main/java/com/example/fitnesskindv6/CommunityFragment.kt) | 3. Tab | **Social & Community:** Kontakte, Freundesliste, Direkt- & Gruppen-Chats, Benutzersuche sowie Interaktive Studio-/Community-Karte. |
| **3** | [`KiCoachFragment.kt`](app/src/main/java/com/example/fitnesskindv6/KiCoachFragment.kt) | 4. Tab (Rechts) | **KI-Coach "Crownbot":** Personalisierter Chat-Assistent, 3D BitMe-Avatar-Anzeige, automatische Trainingsanalysen und Empfehlungen. |

---

## 🔄 2. Dynamische Inhaltsbereiche im Detail

### 🏠 A. Home Screen (News-Banner & Wetter)
- **News-Banner Carousel:**
  - News-Beiträge werden live aus der lokalen Room-Datenbank (`NewsDao`) bzw. Firestore geladen.
  - Bildverarbeitung via Glide mit automatischer Schlagwort-Auswertung (z.B. *Wetter, Gym, Tipp, News*) über [`NewsBannerManager.kt`](app/src/main/java/com/example/fitnesskindv6/NewsBannerManager.kt).
- **Wetter- & Studio-Banner:**
  - Dynamisches Wetter-Widget und Kontext-Banner über [`StudioWeatherManager.kt`](app/src/main/java/com/example/fitnesskindv6/StudioWeatherManager.kt) & [`WeatherBanners.kt`](app/src/main/java/com/example/fitnesskindv6/WeatherBanners.kt).

### 🏋️ B. Trainingsbereich: Trainingspläne
- **Plan-Verwaltung & Suche:**
  - Nutzer können vorgefertigte Pläne wählen, durchsuchen ([`SearchTrainingPlansActivity.kt`](app/src/main/java/com/example/fitnesskindv6/SearchTrainingPlansActivity.kt)) oder eigene Pläne erstellen ([`CreateTrainingPlanActivity.kt`](app/src/main/java/com/example/fitnesskindv6/CreateTrainingPlanActivity.kt)).
  - Individuelle Anpassung von Übungen, Sätzen, Wiederholungen, Gewichten und Maschineneinstellungen in [`TrainingsplaeneActivity.kt`](app/src/main/java/com/example/fitnesskindv6/TrainingsplaeneActivity.kt).
- **KI-Trainingsplan-Assistant:**
  - KI-gestützte Planerstellung basierend auf Muskelgruppen und Trainingszielen ([`TrainingPlanAssistantActivity.kt`](app/src/main/java/com/example/fitnesskindv6/TrainingPlanAssistantActivity.kt)).
- **Aktives Training & PDF-Export:**
  - Live-Trainingserfassung ([`ActiveTrainingActivity.kt`](app/src/main/java/com/example/fitnesskindv6/ActiveTrainingActivity.kt)) und PDF-Export ([`TrainingPlanPdfGenerator.kt`](app/src/main/java/com/example/fitnesskindv6/TrainingPlanPdfGenerator.kt)).

### 🏆 C. Trainingsbereich: Wettkämpfe & Challenges
- **Challenges & Leaderboards:**
  - Übersicht abonnierter Wettkämpfe und Teilnahme-Verwaltung in [`WettkampfActivity.kt`](app/src/main/java/com/example/fitnesskindv6/WettkampfActivity.kt).
  - Suche nach verfügbaren Challenges über [`WettkampfSearchActivity.kt`](app/src/main/java/com/example/fitnesskindv6/WettkampfSearchActivity.kt).
  - Verwaltung der Teilnehmer-Einträge via `ContestDao` & `ContestEntry`.

### 🧘 D. Trainingsbereich: Kurse
- **Studio-Kursprogramm:**
  - Dynamischer Kursplan (Zeiten, Raumangebot, Trainer, freie Plätze).
  - Kurse können im Kurs-Tab der Wettkampf-/Kurs-Ansicht direkt gebucht bzw. abonniert werden (`CourseDao` / `CourseEntity`).

### 🛠️ E. Admin-Verwaltung & Cloud Sync
- **Admin-Module:**
  - News verwalten: [`AdminNewsActivity.kt`](app/src/main/java/com/example/fitnesskindv6/AdminNewsActivity.kt)
  - Kurse verwalten: [`AdminCourseActivity.kt`](app/src/main/java/com/example/fitnesskindv6/AdminCourseActivity.kt)
  - Wettkämpfe verwalten: [`AdminContestActivity.kt`](app/src/main/java/com/example/fitnesskindv6/AdminContestActivity.kt)
  - Trainingspläne verwalten: [`AdminTrainingPlansActivity.kt`](app/src/main/java/com/example/fitnesskindv6/AdminTrainingPlansActivity.kt)
- **Echtzeit-Synchronisation:**
  - Synchronisation zwischen lokaler SQLite/Room-Datenbank und Firebase Firestore über [`CloudContentSyncManager.kt`](app/src/main/java/com/example/fitnesskindv6/CloudContentSyncManager.kt), [`CloudMediaLoader.kt`](app/src/main/java/com/example/fitnesskindv6/CloudMediaLoader.kt) und [`FirestoreSyncHelper.kt`](app/src/main/java/com/example/fitnesskindv6/FirestoreSyncHelper.kt).

---

## 🤖 Für den Agent, der das WebTool baut (bitte für die Live-Vorschau berücksichtigen)

Dieser Abschnitt beschreibt exakt, wie der gemeinsame App-Rahmen und alle **4 Haupt-Fragmente** in **FitnessKind V6** aufgebaut sind, welche **Kotlin- & XML-Dateien** jeweils dazugehören und welche **Cloud-Inhalte / Banner-Slots** live aus Firestore (`fitnessapp-c2e81`) gerendert werden. Die 1:1 Android-Live-Vorschau im WebTool (`390 × 844 px`) soll sich direkt an diesen Strukturen, IDs, Höhen und Farb-Tokens orientieren.

### 🎨 Gemeinsamer App-Rahmen & Design-Tokens
- **Host-Codes:** [`ProfileActivity.kt`](app/src/main/java/com/example/fitnesskindv6/ProfileActivity.kt), [`NavigationHelper.kt`](app/src/main/java/com/example/fitnesskindv6/NavigationHelper.kt), [`ThemeHelper.kt`](app/src/main/java/com/example/fitnesskindv6/ThemeHelper.kt), [`FitnessKindApp.kt`](app/src/main/java/com/example/fitnesskindv6/FitnessKindApp.kt)
- **Host-Layouts & Styles:** [`activity_profile.xml`](app/src/main/res/layout/activity_profile.xml), [`layout_navigation_bar.xml`](app/src/main/res/layout/layout_navigation_bar.xml), [`themes.xml`](app/src/main/res/values/themes.xml), [`values-night/themes.xml`](app/src/main/res/values-night/themes.xml), [`colors.xml`](app/src/main/res/values/colors.xml)
- **Rahmen-Aufbau (`activity_profile.xml`):**
  1. **Top Hotbar (`#topHotbar`, Höhe `60dp`, Hintergrund `?attr/hotbar_bg`):** Links Menü-Button (`btnMenu`, `48dp`), mittig **Foto/GIF-Banner** (`cardTopHotbarBanner` / `ivTopHotbarBanner`, Höhe `44dp`, volle Breite zwischen `btnMenu` und `btnProfileUser`, `10dp` Radius, `1dp` roter Rahmen `#FF0000`, `centerCrop` – das statische Logo wurde entfernt!), rechts Profil-Button (`btnProfileUser`, `48dp`), ganz unten rote Trennlinie (`?attr/selected_red` = `#FF0000`).
  2. **Fragment-Container (`#fragment_container`, `0dp` flexibel zwischen Top Hotbar und Bottom Nav):** Zeigt genau eines der 4 Fragmente an.
  3. **Bottom Navigation (`#bottomNavigationInclude` / `layout_navigation_bar.xml`, Höhe `65dp`, Hintergrund `?attr/hotbar_bg`):** Oben `2dp` rote Linie (`#FF0000`), darunter 4 gleichbreite Tabs (`weightSum="4"`): `navHome` (Home), `navTraining` (Training), `navCommunity` (Community), `navKiCoach` (Crownbot) – je `24dp` Icon + `10sp` Label.

| Token | Light Mode (`themes.xml`) | Dark Mode (`values-night/themes.xml`) | Verwendung |
| :--- | :--- | :--- | :--- |
| `app_bg` | `#FFFFFF` | `#000000` | Seitenhintergrund |
| `hotbar_bg` | `#FFFFFF` | `#000000` | Top Hotbar & Bottom Nav |
| `surface_bg` | `#F5F5F5` | `#1A1A1A` | Kacheln, Karten, Suchleiste |
| `card_bg` | `#FFFFFF` | `#252525` | Innere Cards / Dialoge |
| `text_primary` | `#000000` | `#FFFFFF` | Überschriften & Haupttext |
| `text_secondary` | `#888888` | `#888888` | Untertitel, inaktive Icons |
| `selected_red` | `#FF0000` | `#FF0000` | Trennlinien, Banner-Rahmen (`2dp–3dp`), aktive Akzente |
| `active_green` / `inactive_red` | `#4CAF50` / `#F44336` | `#4CAF50` / `#F44336` | Status / Abo-Switches |

---

### 1️⃣ Fragment 0: Home (`HomeFragment`)
- **Zugehörige Codes (Kotlin):**
  - Kern-Fragment: [`HomeFragment.kt`](app/src/main/java/com/example/fitnesskindv6/HomeFragment.kt)
  - Cloud & Medien: [`CloudContentSyncManager.kt`](app/src/main/java/com/example/fitnesskindv6/CloudContentSyncManager.kt), [`CloudMediaLoader.kt`](app/src/main/java/com/example/fitnesskindv6/CloudMediaLoader.kt), [`NewsBannerManager.kt`](app/src/main/java/com/example/fitnesskindv6/NewsBannerManager.kt), [`DashboardThemes.kt`](app/src/main/java/com/example/fitnesskindv6/DashboardThemes.kt)
  - Wetter & Details: [`StudioWeatherManager.kt`](app/src/main/java/com/example/fitnesskindv6/StudioWeatherManager.kt), [`WeatherBanners.kt`](app/src/main/java/com/example/fitnesskindv6/WeatherBanners.kt), [`NewsDetailActivity.kt`](app/src/main/java/com/example/fitnesskindv6/NewsDetailActivity.kt), [`QrCheckInBottomSheet.kt`](app/src/main/java/com/example/fitnesskindv6/QrCheckInBottomSheet.kt), [`BitMe3DActivity.kt`](app/src/main/java/com/example/fitnesskindv6/BitMe3DActivity.kt), [`StudiosActivity.kt`](app/src/main/java/com/example/fitnesskindv6/StudiosActivity.kt), [`UserUIHelper.kt`](app/src/main/java/com/example/fitnesskindv6/UserUIHelper.kt), [`FriendSearchHelper.kt`](app/src/main/java/com/example/fitnesskindv6/FriendSearchHelper.kt)
  - Daten/Room: [`NewsEntity.kt`](app/src/main/java/com/example/fitnesskindv6/NewsEntity.kt), [`NewsDao.kt`](app/src/main/java/com/example/fitnesskindv6/NewsDao.kt), [`StudioEntity.kt`](app/src/main/java/com/example/fitnesskindv6/StudioEntity.kt), [`StudioDao.kt`](app/src/main/java/com/example/fitnesskindv6/StudioDao.kt), [`CheckInDao.kt`](app/src/main/java/com/example/fitnesskindv6/CheckInDao.kt), [`CalendarDao.kt`](app/src/main/java/com/example/fitnesskindv6/CalendarDao.kt)
- **Zugehörige Layouts (XML):** [`fragment_home.xml`](app/src/main/res/layout/fragment_home.xml), [`activity_news_detail.xml`](app/src/main/res/layout/activity_news_detail.xml), [`bottom_steckbrief_menu.xml`](app/src/main/res/layout/bottom_steckbrief_menu.xml)
- **Visueller Aufbau (`fragment_home.xml` – wichtig für die 1:1 Vorschau):**
  1. **Fixierter Kopfbereich (`#clFixedHeader`):**
     - Begrüßung mittig (`tvGreeting`, `18sp` bold) + Verifiziert-Icon (`ivVerifiedHome`, `16dp`) + optionales Rollen-Label (`tvUserLabelHome`, `10sp`).
     - Rundes Profilbild mittig (`ivProfilePicContainer` / `ivProfilePicHome`, `110×110dp`, `55dp` Radius) mit 3D-BitMe-Button oben rechts (`btnBitMe`, `36dp` Kreis).
     - Links: Check-In-Icon (`btnCheckIn`, `44dp`, rot) über der „Mitglied seit“-Karte (`cvMemberSince` / `tvMemberSince`).
     - Rechts: Benachrichtigungs-Icon (`btnNotifications`) und Button-Spalte (`llHeaderButtons`: `btnSteckbrief` `42dp`, `btnStudios` `42dp`).
  2. **Trennlinie (`#headerDivider`, `1dp`).**
  3. **Scrollbarer Inhaltsbereich (`NestedScrollView`, `16dp` Padding):**
     - **Optionaler Cloud Hero-Banner (`#cardHomeHeroBanner` / `ivHomeHeroBanner`):** Höhe `150dp`, `16dp` Radius, `2dp` roter Rahmen (`#FF0000`), nur sichtbar wenn `admin_config/global_dashboard.homeHeroBannerActive == true` und `homeHeroBannerUrl` gesetzt ist (unterstützt HTTPS, Base64 & `fkblob://` GIFs).
     - **Dashboard- & News-Rotator (`#llDashboardContainer`):**
       - Karte `#cardTip`: Höhe `160dp`, `16dp` Radius, `3dp` roter Rahmen (`#FF0000`), Hintergrundbild `ivDashboardBanner` (`centerCrop` via `CloudMediaLoader`), Abdunklung `vDashboardOverlay` (`#80000000`), `tvDashboardTitle` (`18sp` bold), `tvTipText` (`14sp`), unterer Balken (`32dp`, `#99000000`).
       - Fortschrittsbalken `#cardProgress` darunter (`8dp` hoch, `4dp` Radius, weißer Balken auf `#333333`).
       - **Live-Einträge im Rotator:** `[0]` Tipp des Tages (`tipOfTheDayTitle`/`Content`/`BgColor`), `[1]` Diese Woche, `[2]` Studio-Auslastung (echte `studio.occupancy` + `openingHours` + `bannerImageUrl` aus Firestore `studios`), `[3]` Letztes Training, `[4]` Studio entdecken, `[5..N]` alle aktiven Cloud-News aus Collection `news` (inkl. `bgColor`, `imageUrl` / GIF) sowie Wetter-Banner. Intervall kommt live aus `rotatorIntervalSec` (`3–60 Sek.`).

---

### 2️⃣ Fragment 1: Training (`TrainingFragment`)
- **Zugehörige Codes (Kotlin):**
  - Kern-Fragment: [`TrainingFragment.kt`](app/src/main/java/com/example/fitnesskindv6/TrainingFragment.kt)
  - Trainingspläne: [`TrainingsplaeneActivity.kt`](app/src/main/java/com/example/fitnesskindv6/TrainingsplaeneActivity.kt), [`SearchTrainingPlansActivity.kt`](app/src/main/java/com/example/fitnesskindv6/SearchTrainingPlansActivity.kt), [`CreateTrainingPlanActivity.kt`](app/src/main/java/com/example/fitnesskindv6/CreateTrainingPlanActivity.kt), [`ActiveTrainingActivity.kt`](app/src/main/java/com/example/fitnesskindv6/ActiveTrainingActivity.kt), [`TrainingPlanAssistantActivity.kt`](app/src/main/java/com/example/fitnesskindv6/TrainingPlanAssistantActivity.kt), [`TrainingCalendarActivity.kt`](app/src/main/java/com/example/fitnesskindv6/TrainingCalendarActivity.kt), [`TrainingPlanPdfGenerator.kt`](app/src/main/java/com/example/fitnesskindv6/TrainingPlanPdfGenerator.kt)
  - Wettkämpfe & Kurse: [`WettkampfActivity.kt`](app/src/main/java/com/example/fitnesskindv6/WettkampfActivity.kt), [`WettkampfSearchActivity.kt`](app/src/main/java/com/example/fitnesskindv6/WettkampfSearchActivity.kt) (enthält `ChallengeAdapter` & `CourseAdapter`)
  - Historie & Vitalwerte: [`WorkoutHistoryActivity.kt`](app/src/main/java/com/example/fitnesskindv6/WorkoutHistoryActivity.kt), [`VitalwerteActivity.kt`](app/src/main/java/com/example/fitnesskindv6/VitalwerteActivity.kt)
  - Cloud & Daten: [`CloudContentSyncManager.kt`](app/src/main/java/com/example/fitnesskindv6/CloudContentSyncManager.kt), [`CloudMediaLoader.kt`](app/src/main/java/com/example/fitnesskindv6/CloudMediaLoader.kt), [`TrainingPlanEntity.kt`](app/src/main/java/com/example/fitnesskindv6/TrainingPlanEntity.kt), [`TrainingPlanDao.kt`](app/src/main/java/com/example/fitnesskindv6/TrainingPlanDao.kt), [`CourseEntity.kt`](app/src/main/java/com/example/fitnesskindv6/CourseEntity.kt), [`CourseDao.kt`](app/src/main/java/com/example/fitnesskindv6/CourseDao.kt), [`ChallengeEntity.kt`](app/src/main/java/com/example/fitnesskindv6/ChallengeEntity.kt), [`ChallengeDao.kt`](app/src/main/java/com/example/fitnesskindv6/ChallengeDao.kt)
- **Zugehörige Layouts (XML):** [`fragment_training.xml`](app/src/main/res/layout/fragment_training.xml), [`activity_wettkampf.xml`](app/src/main/res/layout/activity_wettkampf.xml), [`activity_wettkampf_search.xml`](app/src/main/res/layout/activity_wettkampf_search.xml), [`item_challenge_banner.xml`](app/src/main/res/layout/item_challenge_banner.xml), [`bottom_sheet_challenge_details.xml`](app/src/main/res/layout/bottom_sheet_challenge_details.xml), [`activity_trainingsplaene.xml`](app/src/main/res/layout/activity_trainingsplaene.xml)
- **Visueller Aufbau (`fragment_training.xml` & Banner-Karten – wichtig für die 1:1 Vorschau):**
  1. **Titel (`#tvTrainingTitle`):** „Dein Training“, `24sp` bold, zentriert.
  2. **Scrollbarer Bereich (`NestedScrollView`, `16dp` Padding):**
     - **Optionaler Cloud Training-Banner (`#cardTrainingBanner`):** Höhe `140dp`, `16dp` Radius, `2dp` roter Rahmen (`#FF0000`), Vollbild-Banner `ivTrainingBanner` (`CloudMediaLoader`) + unterer Text-Balken `tvTrainingBannerText` (`#AA000000`, `13sp` bold, weiß). Aktiv wenn `admin_config/global_dashboard.trainingBannerActive == true`.
     - **2×2 Kachel-Grid (`1:1` quadratisch, `8dp` Margin, `16dp` Radius, `?attr/surface_bg`, je `36dp` Icon + `16sp` bold Label):**
       - Oben links: `btnTrainingsplaene` („Trainingspläne“) – zeigt abonnierte + offizielle Cloud-Pläne (`isOfficial == true`) live.
       - Oben rechts: `btnWettkampf` („Wettkämpfe & Kurse“).
       - Unten links: `btnWorkoutHistory` („Historie“).
       - Unten rechts: `btnVitalwerte` („Vitalwerte“).
  3. **Kurs- & Wettkampf-Banner-Karten (`item_challenge_banner.xml`):** Höhe `160dp`, `16dp` Radius, `3dp` roter Rahmen (`#FF0000`), Vollbild `ivBannerImage` (`CloudMediaLoader`, Fallback `bannerColor`), unten `40dp` dunkle Leiste (`#99000000`) mit Kalender-Icon, `tvBannerDate` (Datum/Uhrzeit) und `tvBannerTheme` (Titel). Detail-Sheet (`bottom_sheet_challenge_details.xml`) zeigt `ivDetailBanner` (`180dp`, `16dp` Radius), Titel, Abo-Switch, Info (`Trainer/Dauer • Studio`) & Beschreibung.
  4. **Gast-Sperre (`#guestOverlay`):** Dunkles Overlay (`#CC000000`) mit „Exklusiv für Mitglieder“ + Button `btnOverlayLogin`.

---

### 3️⃣ Fragment 2: Community (`CommunityFragment`)
- **Zugehörige Codes (Kotlin):**
  - Kern-Fragment: [`CommunityFragment.kt`](app/src/main/java/com/example/fitnesskindv6/CommunityFragment.kt)
  - Suche & Profile: [`CommunitySearchFragment.kt`](app/src/main/java/com/example/fitnesskindv6/CommunitySearchFragment.kt), [`UserSearchManager.kt`](app/src/main/java/com/example/fitnesskindv6/UserSearchManager.kt), [`FriendSearchHelper.kt`](app/src/main/java/com/example/fitnesskindv6/FriendSearchHelper.kt), [`OtherUserProfileActivity.kt`](app/src/main/java/com/example/fitnesskindv6/OtherUserProfileActivity.kt), [`MenuHelper.kt`](app/src/main/java/com/example/fitnesskindv6/MenuHelper.kt) (`showFriendsMenu`)
  - Chats & Karte: [`MessagesActivity.kt`](app/src/main/java/com/example/fitnesskindv6/MessagesActivity.kt), [`DirectChatActivity.kt`](app/src/main/java/com/example/fitnesskindv6/DirectChatActivity.kt), [`GroupChatActivity.kt`](app/src/main/java/com/example/fitnesskindv6/GroupChatActivity.kt), [`CommunityMapActivity.kt`](app/src/main/java/com/example/fitnesskindv6/CommunityMapActivity.kt), [`DirectMessagesAdapter.kt`](app/src/main/java/com/example/fitnesskindv6/DirectMessagesAdapter.kt)
  - Cloud: [`CloudContentSyncManager.kt`](app/src/main/java/com/example/fitnesskindv6/CloudContentSyncManager.kt)
- **Zugehörige Layouts (XML):** [`fragment_community.xml`](app/src/main/res/layout/fragment_community.xml), [`fragment_community_search.xml`](app/src/main/res/layout/fragment_community_search.xml)
- **Visueller Aufbau (`fragment_community.xml` – wichtig für die 1:1 Vorschau):**
  1. **Titel (`#tvCommunityTitle`):** „Community“, `24sp` bold, zentriert.
  2. **Scrollbarer Bereich (`NestedScrollView`, `16dp` Padding):**
     - **Optionaler Cloud Community-Hinweis (`#cardCommunityNotice`):** `16dp` Radius, `2dp` roter Rahmen (`#FF0000`), `?attr/surface_bg`, `14dp` Padding, Titel `tvCommunityNoticeTitle` (`15sp` bold) + Text `tvCommunityNoticeText` (`13sp`). Aktiv wenn `admin_config/global_dashboard.communityNoticeActive == true`.
     - **Suchleiste (`#searchContainer`):** Höhe `50dp`, abgerundete Leiste (`bg_search_bar`), Such-Icon + Platzhalter „Nutzer suchen...“.
     - **Kachel-Layout (`16dp` Radius, `?attr/surface_bg`, quadratisch `1:1`):**
       - Obere Reihe (2 Kacheln nebeneinander): `cvFriends` (Freunde + roter Badge `tvFriendsCounter`) & `cvMessages` (Nachrichten + roter Badge `tvMessageCounter`).
       - Untere Reihe (mittig, `46%` Breite): `cvMap` („Community Map“).
  3. **Gast-Sperre (`#guestOverlay`):** Dunkles Overlay (`#CC000000`) mit „Exklusiv für Mitglieder“.

---

### 4️⃣ Fragment 3: KI-Coach „Crownbot“ (`KiCoachFragment`)
- **Zugehörige Codes (Kotlin):**
  - Kern-Fragment: [`KiCoachFragment.kt`](app/src/main/java/com/example/fitnesskindv6/KiCoachFragment.kt)
  - KI-Client & Helfer: [`CrownbotClient.kt`](app/src/main/java/com/example/fitnesskindv6/ai/CrownbotClient.kt), [`NotificationHelper.kt`](app/src/main/java/com/example/fitnesskindv6/ai/NotificationHelper.kt), [`ChatAdapter.kt`](app/src/main/java/com/example/fitnesskindv6/ChatAdapter.kt), [`ChatDao.kt`](app/src/main/java/com/example/fitnesskindv6/ChatDao.kt), [`TrainingPlanAssistantActivity.kt`](app/src/main/java/com/example/fitnesskindv6/TrainingPlanAssistantActivity.kt), [`BitMeChatAssistantActivity.kt`](app/src/main/java/com/example/fitnesskindv6/BitMeChatAssistantActivity.kt)
- **Zugehörige Layouts (XML):** [`fragment_ki_coach.xml`](app/src/main/res/layout/fragment_ki_coach.xml)
- **Visueller Aufbau (`fragment_ki_coach.xml` – wichtig für die 1:1 Vorschau):**
  1. **Hintergrund:** Durchgehend dunkel (`#000000`).
  2. **Header (`#kiHeader`, Höhe `40dp`):** Mittig Modell-Pille (`btnModelSwitcher` / `tvCurrentModelName`, `32dp` hoch, „Modell: Gemini 2.0 Flash“), rechts Löschen-Button (`btnDeleteChat`, `48dp`).
  3. **Inhaltsbereich (wechselnd zwischen Startscreen & Chat):**
     - **Willkommens-Ansicht (`#welcomeContainer`, `24dp` Padding):** `tvKiGreeting` („Hallo [Name]! Ich bin dein Crownbot.“, `28sp` bold), Untertitel „Womit fangen wir an?“ (`28sp` bold), darunter 3 dunkle Vorschlag-Buttons (`#1A1A1A`, `btnSuggest1` „🗓️ Trainingsplan erstellen“, `btnSuggest2` „🎯 Ziele setzen“, `btnSuggest3` „✨ Hilf mir, effizienter zu sein“).
     - **Chat-Liste (`#rvChat`):** RecyclerView mit Nutzer- & Crownbot-Nachrichten (`ChatAdapter.kt`).
  4. **Eingabeleiste unten (`#inputArea`, `#1A1A1A`):** Optionale horizontale Bildvorschau (`svImagePreview`), links runder `+`-Button (`btnAttach`, `48dp`), mittig mehrzeiliges Eingabefeld (`etChatMessage`, „Nachricht senden...“), rechts Mikrofon (`btnMic`) bzw. Senden (`btnSend`, `48dp` rund). Bei Nachrichtenauswahl ersetzt durch `#selectionArea` (`64dp`, `#252525`, Kopieren/Teilen/Neu generieren).

---

### ☁️ Weitere Live-Cloud-Screens (für WebTool-Vorschau & Sync-Check)
- **Mitglied werden / Preise ([`JoinActivity.kt`](app/src/main/java/com/example/fitnesskindv6/JoinActivity.kt)):** Beobachtet `memberships` live über Room-Flow (`isActive == true`, sortiert nach `orderIndex`).
- **Gutscheine & Aktionen ([`VoucherActivity.kt`](app/src/main/java/com/example/fitnesskindv6/VoucherActivity.kt) / [`activity_voucher.xml`](app/src/main/res/layout/activity_voucher.xml)):** Zeigt oben `#cardVoucherPromo` live aus `admin_config/global_dashboard` (`voucherPromoTitle`/`Code`/`Desc`/`Active`).
- **Studios & Live-Auslastung ([`StudiosActivity.kt`](app/src/main/java/com/example/fitnesskindv6/StudiosActivity.kt)):** Bezieht Studios, Map-Marker und echte `occupancy` live aus Firestore `studios`.
- **Meine Mitgliedschaft ([`OwnMembershipDetailsActivity.kt`](app/src/main/java/com/example/fitnesskindv6/OwnMembershipDetailsActivity.kt)):** Live-`SnapshotListener` auf `users/{docId}` inkl. der WebTool-Felder (`startDate`, `earliestTermination`, `termReason`, `webtoolBookings`, `webtoolPayments` in [`UserProfile.kt`](app/src/main/java/com/example/fitnesskindv6/UserProfile.kt)).
- **Medien-Unterstützung (`CloudMediaLoader.kt`):** Alle Banner-Slots (`MainActivity`, `LoginActivity`, `ProfileActivity`, `HomeFragment`, `NewsDetailActivity`, `TrainingFragment`, `WettkampfActivity`, `WettkampfSearchActivity`) rendern `https://`, `data:image/...;base64,...` und `fkblob://...` inkl. animierter GIFs.

---

### 🆕 WICHTIG für das WebTool: Diese 3 neuen Foto/GIF-Banner-Bereiche brauchen eine Cloud-Anbindung!

Die bisherigen statischen Fotos/Logos wurden in Android **entfernt** und durch **Cloud-gesteuerte Foto/GIF-Banner** ersetzt. Der WebTool-Agent muss für diese 3 Bereiche im **Inhalt-Editor** (inkl. GIF-Upload über `ensureCompactMediaUrl`, `https://` / `fkblob://` und 1:1 Live-Vorschau) die Cloud-Anbindung in **`admin_config/global_dashboard`** (gespiegelt in `admin_config/app_content`) implementieren:

| Bereich in Android | Layout & Kotlin-Code | Layout-Maße (für Live-Vorschau) | Erforderliche Firestore-Felder (`admin_config/global_dashboard`) |
| :--- | :--- | :--- | :--- |
| **1. Obere Taskleiste (Top Hotbar)** | [`activity_profile.xml`](app/src/main/res/layout/activity_profile.xml) (`#cardTopHotbarBanner` / `#ivTopHotbarBanner`) & [`ProfileActivity.kt`](app/src/main/java/com/example/fitnesskindv6/ProfileActivity.kt) | Höhe `44dp`, volle Breite zwischen `btnMenu` & `btnProfileUser` (`10dp` Margin), `10dp` Radius, `1dp` roter Rand `#FF0000`, `centerCrop` | `topHotbarBannerUrl: String` (`https://` \| `data:` \| `fkblob://`)<br>`topHotbarBannerActive: Boolean` |
| **2. Login-Screen Banner** | [`activity_login.xml`](app/src/main/res/layout/activity_login.xml) (`#cardLoginBanner` / `#ivLoginBanner`) & [`LoginActivity.kt`](app/src/main/java/com/example/fitnesskindv6/LoginActivity.kt) | Höhe `140dp`, volle Breite mit `16dp` Seitenabstand direkt unter der App-Version-Pille (`#containerAppVersion`), `16dp` Radius, `2dp` roter Rand `#FF0000`, `centerCrop` | `loginBannerUrl: String` (`https://` \| `data:` \| `fkblob://`)<br>`loginBannerActive: Boolean` |
| **3. App-Neustart / Startup-Effekt** | [`activity_main.xml`](app/src/main/res/layout/activity_main.xml) (`#startupRoot` / `#ivStartupBanner`) & [`MainActivity.kt`](app/src/main/java/com/example/fitnesskindv6/MainActivity.kt) | Vollbild (`match_parent × match_parent`) auf `#000000` mit `centerCrop` & `300ms` Fade-In; lokal gecacht + per `CloudMediaLoader.prefetch()` vorgeladen für sofortigen Start beim App-Neustart | `startupBannerUrl: String` (`https://` \| `data:` \| `fkblob://`)<br>`startupBannerActive: Boolean`<br>`startupDurationMs: Long` (`800–5000`, Standard `1500`) |

> **Hinweis für den WebTool-Agenten:** Alle 3 Felder werden bereits live von [`CloudContentSyncManager.kt`](app/src/main/java/com/example/fitnesskindv6/CloudContentSyncManager.kt) aus `admin_config/global_dashboard` gelesen, in `SharedPreferences` gecacht und über [`CloudMediaLoader.kt`](app/src/main/java/com/example/fitnesskindv6/CloudMediaLoader.kt) vorab geladen & animiert gerendert. Sobald das WebTool diese Felder schreibt, erscheinen Fotos und animierte GIFs sofort in der App!

---

## 👤 Nutzerstatus (`accountStatus`) – Verbindliche Regel

> Der Status eines Nutzers steht ausschließlich im Feld `accountStatus`
> seines Dokuments `users/{uid}` in Firestore. Erlaubte Werte:
> `"member"` (Mitglied), `"prospect"` (Interessent), `"guest"` (Gast).
> Jedes Programm liest nur dieses Feld. Kein Programm leitet den Status aus
> UID-Präfixen, Tier, Vertrag, Label oder alten Booleans ab. Kein Login
> schreibt einen Status. Statusänderungen passieren nur an den unten
> definierten Stellen und werden mit `accountStatusUpdatedAt` und
> `accountStatusUpdatedBy` protokolliert.

---

## 📝 GitHub Pull Request / Release Notes Summary

```markdown
## 🚀 Architecture & Dynamic Content Overview

### 🏛️ 4 Main Navigation Fragments (`ProfileActivity`)
The primary UI container (`ProfileActivity`) hosts the bottom navigation bar managing 4 core fragments:
1. **Home (`HomeFragment`)** – Tab 1: News banner carousel, weather updates, user greeting & stats.
2. **Training (`TrainingFragment`)** – Tab 2: Structured 2x2 grid leading to Vital Stats, Competitions & Courses, Training Plans, and Workout History.
3. **Community (`CommunityFragment`)** – Tab 3: Friends list, direct/group chats, member search, and studio/community map.
4. **AI Coach (`KiCoachFragment`)** – Tab 4: Crownbot AI assistant, 3D BitMe avatar integration, and dynamic coaching.

---

### 📌 Dynamic Content Areas

- **Home Screen News Banner:** Live news carousel via `NewsBannerManager` & `NewsDao`, featuring automatic fallback image assignment and Firestore synchronization.
- **Training Plans:** Interactive plan browsing, custom creation, live workout execution with set/rep tracking, AI assistant plan generation, and PDF exports (`TrainingsplaeneActivity`, `TrainingPlanAssistantActivity`).
- **Competitions (Wettkämpfe):** Real-time competition search, participation tracking, and contest entry management (`WettkampfActivity`, `WettkampfSearchActivity`).
- **Courses (Kurse):** Live course listings, schedules, and subscription states managed via `CourseDao` and `AdminCourseActivity`.
- **Admin Management & Realtime Sync:** Comprehensive CRUD interfaces for Admins (`AdminNewsActivity`, `AdminCourseActivity`, `AdminContestActivity`, `AdminTrainingPlansActivity`) paired with `FirestoreSyncHelper` for Room <-> Cloud synchronization.
```


---

## Update-Log (immer pflegen)

- [x] **19.12.2026, 01:30 Uhr (MEZ) · Goal erreicht:** `CommunityMapActivity.kt` live an den Firestore-Studio-Katalog (`collection("studios")`) angebunden (`cloudCatalogStudios`, `getMergedStudioCatalog()`, `showManageStudiosDialog()`, `renderStudioMarkers()` + sauberer Cleanup in `onDestroy()`). Neu im Studiomanager angelegte Studios stehen Mitgliedern jetzt sofort unter **Studios auswählen** und auf der Karte zur Verfügung. Gradle `:app:compileDebugKotlin` erfolgreich (`BUILD SUCCESSFUL`).
- **19.12.2026, 00:26 Uhr (MEZ) · Goal erreicht:** Trainingsplan-Erstellung (`CreateTrainingPlanActivity.kt`, `activity_create_training_plan.xml`) von 5 auf **3 kompakte Schritte** vereinfacht (1: Ort + 1-Klick-Split-Vorlagen + Live-Muskel-Suche, 2: Übungen mit Live-Suche & Auswählen/Anpassen-Tabs, 3: Details + Live-Übersicht + Biomechanik-Prüfung + Speichern); zusätzlich Play-Ablauf (`ActiveTrainingActivity.kt`, `activity_active_training.xml`, `ActiveExerciseAdapter.kt`) um echten Pause/Fortsetzen-Button, Zurück-Schritt, Ton/Vibration bei Pausenende, Display-Wakelock, dauerhaft sichtbare Gewichte/Gerätewerte, Live-Gewichts-/Wdh.-Anpassung und Beenden-Sicherheitsabfrage erweitert. (Original-Backup weiterhin sicher in `docs/memory/trainingsplan-backup-2026-12-18/`.)

- **19.12.2026, 00:12 Uhr (MEZ) · Goal erreicht:** Plandetails (`bottom_sheet_plan_details.xml`, `PlanDetailInfo.kt`, `TrainingsplaeneActivity.kt`, `SearchTrainingPlansActivity.kt`) optimiert: Ersteller-Bereich, PDF/Play/Abo/Kalender und Info/Muskeln-Tabs bleiben fest oben stehen (nur noch der Inhalt unterhalb von Info & Muskeln scrollt), plus `PlanCreatorAvatarBinder` für Profilbildrahmen, Online-/Verifiziert-/Rollen-Status und automatisches Kundenservice-Profilbild-Fallback bei System-/offiziellen oder foto-losen Erstellern. Gradle `:app:compileDebugKotlin` erfolgreich.

- [x] **18.12.2026, 23:48 Uhr MEZ – Trainingsplaner-Kern vereinheitlicht & Voll-Backup in Memory gesichert (Goal erreicht):**
  - Vollständiges Rollback-Backup aller Originaldateien vorab gesichert unter `docs/memory/trainingsplan-backup-2026-12-18/` + Anleitung in `docs/memory/TRAININGSPLAN_BACKUP_2026-12-18.md` (Pre-Refactor Commit `5b89c30`).
  - Neue zentrale Single Source of Truth `TrainingPlanDomain.kt`: einheitliches `PlanExerciseItem`, gemeinsamer `MachineSettingsCatalog` (Geräte-Polster & Isolation), rückwärtskompatibler Dual-Codec `TrainingPlanCodec` (liest Legacy-Pipe-Strings UND strukturiertes JSON, schreibt sauberes JSON ohne Trennzeichen-Fehler), `TrainingPlanValidator` (Umfang-, Home-vs.-Studio- & Push/Pull-Checks) und `TrainingPlanBuilder`.
  - Angebunden in `TrainingsplaeneActivity.kt`, `CreateTrainingPlanActivity.kt`, `TrainingPlanAssistantActivity.kt`, `PlanDetailInfo.kt` (inkl. `ActiveTrainingActivity.kt`), `TrainingPlanPdfGenerator.kt` und `CrownbotClient.kt`.
- [x] **18.12.2026, 23:28 Uhr MEZ – Health Connect Genauigkeit & Zeitstempel + CrownBot Tageszeit-Analyse & Opt-in Gemeinschaftswissen (Goal erreicht):**
  - `HealthConnectManager.kt`: Vollstaendige `pageToken`-Paginierung (`readAllRecordsPaged`), exakte `LocalDateTime`-Tagesgrenzen (`Europe/Berlin`), Messzeitraum (`windowStartMillis`) und Quellen-Aufschluesselung (`sourceBreakdown`) verhindern abgeschnittene Schritt-/Vital-Records.
  - `VitalwerteActivity.kt`: Jede sichtbare Vital-Kreiskarte und Detailansicht zeigt jetzt direkt den letzten Messzeitpunkt (`Stand: HH:mm Uhr`), die Datenquelle sowie bei Verzoegerung > 45 Min. einen deutlichen Tracker-Sync-Hinweis (`Sync vor X Std. Y Min.`). Sync in Firestore enthaelt nun auch `windowStartMillis` & `sourceBreakdown`.
  - `CrownBotVitalAdvisor.kt`: Tageszeit-Soll-Einordnung (`Europe/Berlin`, 07:00–22:00 Uhr) fuer Schritte sowie klare Sync-Lag-Erklaerung bei Schritt-Differenzen zwischen Uhr/Tracker und Health Connect.
  - `CrownBotConnectionConfig.kt`, `CrownBotConnectionDialogHelper.kt`, `CrownbotClient.kt`: Direkt im bestehenden Dialog **CrownBot Verbindung** (ohne neues Menue) 1-Klick-Opt-in-Freigabe (`Standard: Aus`) fuer anonymisiertes Gemeinschaftswissen (`crownbot_shared_knowledge`, streng ohne Name/E-Mail/UID/Einzelmesswerte) inkl. Live-Zaehler (Quelle + Zeitstempel) und Firestore-Regeln (`firestore.rules`).
  - Verifiziert via `bash gradlew :app:compileDebugKotlin --no-daemon` (`BUILD SUCCESSFUL`).
Regel: Jede erledigte Arbeit hier eintragen und mit Zeitstempel abhaken.
Format: - [x] YYYY-MM-DD HH:MM Beschreibung
Offene Punkte: - [ ] Beschreibung

- [x] 2026-12-16 12:24 Update-Log in beiden Projekten angelegt
- [x] 2026-12-16 16:48 Neuer User erstellen (erledigt, Profil erstellt sich mit kurzem Verzug)
- [x] 2026-12-16 16:48 Sprachnachrichten App (Direkt-, Gruppen- & Kundenservice-Chat): Mikrofon/Sende-Umschaltung, Live-Wellenform, Aufnahmezeit, Einrasten per Antippen oder Hochziehen, Abbrechen/Senden, Abspielen mit Play/Pause/Fortschritt/Dauer & deutsche Mikrofon-Berechtigung
- [x] 2026-12-16 16:48 Storage-Regeln (`storage.rules`): `chat_images`, `chat_media`, `group_media`, `service_media` (Bild/Video/PDF/Audio bis 50 MB), `profile_pics`, `group_profiles`, `internal_photos` (Bilder bis 5 MB), `contracts` (nur PDF, Lesen geschlossen)
- [x] 2026-12-16 16:48 Interne & Kategorie-Profilbilder WebTool → App (`kundenservice`, `trainer`, `studioleitung`, `redakteur`, `empfang`, `service`): `photoUpdatedAt`-Versionierung für Glide, Live-Sync in Freundesliste, Chatliste, Chat-Kopf & Steckbrief; normale Community-Fotos bleiben unangetastet
- [x] 2026-12-16 18:22 Gruppen-Info & Gruppenchat (WhatsApp-Stil): Gruppenfoto, Gruppenname & optionale Beschreibung (max. 100 Zeichen) direkt in Gruppen-Info bearbeitbar, Teilnehmersuche mit Lupen-Vector-Asset, Sender-Profilbild neben jeder Gruppen-Chatblase & Profilöffnung per Klick auf Sendername/Avatar
- [x] 2026-12-16 18:43 Gruppenfoto-Upload-Fix & Gruppen-Admin System: Hintergrund-Kompression (`Dispatchers.IO`, 720px JPEG) + `profile_pics/group_<id>.jpg` (sofort kompatibel mit deployed Storage-Regeln) inkl. Sofort-Vorschau; Ersteller wird Gruppen-Admin (getrennt vom WebTool-Admin) mit rotem Admin-Banner rechts in der Teilnehmerliste; Admin-Burger-Menü neben Gruppenfoto für Berechtigungen (Info schützen, Nur Admins schreiben, Mitglieder hinzufügen beschränken), Admins verwalten, Teilnehmer entfernen & Gruppe löschen
- [x] 2026-12-16 19:42 Neustart-Banner Ladebalken (`MainActivity.kt` / `activity_main.xml`): Animierter Fortschrittsbalken (0–100 % + Statusanzeige & automatischer Hell/Dunkel-Kontrast) unterhalb des Neustart-Banners während Hintergrund-Vorbereitung (Cloud-Sync, Room-DB, Profil-Status, Timeout-Schutz)
- [x] 2026-12-16 19:42 Kundenservice Ticket-System (`SupportTicket.kt`, `DirectChatActivity.kt`): Jede erste Kundennachricht (Text, Bild/Video/PDF oder Sprachnachricht) eröffnet automatisch ein Ticket in `support_tickets` (Status `offen` → landet live im WebTool-Reiter „Offen“); Status-Banner im Chat; Burger-Menü zum Schließen des aktiven Tickets & Laden der kompletten Ticket-Historie (inkl. Nur-Ansicht für geschlossene Tickets & 1-Tap-Wechsel zu neuem Ticket)
- [x] 2026-12-16 19:42 Crownbot Chat-Eingabe & Einstellungen (`KiCoachFragment.kt`, `CrownbotClient.kt`, `AppDatabase.kt` v74): Identische Chat-Eingabeleiste wie in Direkt-/Gruppenchats (Medien-Plus für Bild/Video/PDF + Live-Sprachnachrichten-Mikrofon mit direkter multimodaler Auswertung durch Gemini), Zahnrad-Icon neben Mülleimer öffnet Crownbot-Einstellungen (Chat-Verlauf laden & einzeln löschen, Neuer Chat, KI-Modell, Antwortstil, Fitness-Kontext & Gedächtnis, Gesamten Verlauf löschen)
- [x] 2026-12-16 21:46 48-Stunden Ticket Auto-Close, gelber Live-Countdown & Chat-UX (`SupportTicket.kt`, `DirectChatActivity.kt`, `ChatAdapter.kt`, `ChatMessage.kt`, `ChatMediaHelper.kt`, `ChatInteractionController.kt`, Layouts & Drawables): Automatisches Schließen nach 48 Stunden Inaktivität per Transaktion (Reset bei jeder neuen Kunden- oder Mitarbeiter-Nachricht), sekundengenauer gelber Countdown-Balken unter dem Ticket-Banner (48h rechts -> 0s links), im Ticket-BottomSheet mit exakter Ablauf-Uhrzeit & Hinweis sowie unten an offenen Karten in der Ticket-Historie (bei geschlossenen/Archiv ausgeblendet); Kundenservice-Header zeigt wieder Online/Offline/schreibt… statt „Ticket-Support“; Systemmeldungen (z. B. Übernahme durch Mitarbeiter) erscheinen als zentriertes Banner statt als Chat-Blase
- [x] 2026-12-16 21:58 Manuelle Ticket-Statussteuerung (`DirectChatActivity.kt`): Folge-Nachrichten des Kunden belassen den vom Mitarbeiter gesetzten Status (`offen` / `bearbeitung` / `beantwortet`) unverändert (kein automatischer Rücksprung von „Beantwortet“ auf „Offen“ mehr)
- [x] 2026-12-16 22:33 Mitarbeiter-Nachname im Ticket-Chat & strikte Namensvalidierung (`ChatMessage.kt`, `ChatMediaHelper.kt`, `ChatAdapter.kt`, `DirectChatActivity.kt`, `UserUIHelper.kt`, `JoinActivity.kt`, `OwnMembershipDetailsActivity.kt`): Nach Ticket-Übernahme (`assignedTo` gesetzt) zeigen Kundenservice-Antwortblasen wie im Gruppenchat fett den Nachnamen des antwortenden Mitarbeiters (`staffLastName`); Vor- und Nachname erlauben bei Anmeldung und Kontobearbeitung ausschließlich lateinische Buchstaben
- [x] 2026-12-16 23:16 Mitarbeiter-Nachname bei allen WebTool-Ticket-Antworten (`ChatAdapter.kt`): Kundenservice-Antwortblasen zeigen den Nachnamen des antwortenden Mitarbeiters (`staffLastName` / `staffName`) nun immer fett oben in der Blase an, auch wenn im WebTool vorab noch nicht „Ich übernehme“ geklickt wurde
- [x] 2026-12-16 23:36 App-weiter Live-Logout bei Kontolöschung (`AccountSessionMonitor.kt`, `FitnessKindApp.kt`, `MainActivity.kt`, `ProfileActivity.kt`, `LoginFormActivity.kt`, `LoginActivity.kt`): Neuer `AccountSessionMonitor` über alle eingeloggten Screens (`ActivityLifecycleCallbacks` + `MetadataChanges.INCLUDE` Snapshot-Listener + `Source.SERVER`-Gegenprüfung) sowie Server-Verifikation beim Start und bei gespeicherten Profilen – gelöschte oder gesperrte Nutzer werden live sofort ausgeloggt, lokal aus Room/Prefs bereinigt und zurück zu `LoginActivity` geleitet (mit Offline-Schutz bei fehlender Verbindung)
- [x] 2026-12-16 23:54 Benutzerbezogene Cloud-Mitteilungen & 100% Cloud-Home-Widgets (`CloudNotificationManager.kt`, `NotificationEntity.kt`, `NotificationDao.kt`, `AppDatabase.kt` v75, `FcmNotificationSender.kt`, `NotificationHelper.kt`, `FitnessKindMessagingService.kt`, `AccountSessionMonitor.kt`, `HomeFragment.kt`, `fragment_home.xml`, `CloudContentSyncManager.kt`, `WeatherRepository.kt`): Alle Mitteilungen laufen empfängerbezogen über `users/{recipientDocId}/notifications` (`recipientUid`/`recipientUsername`-Prüfung ohne Broadcasts oder leere UIDs, Echtzeit-Sync mit Room + Gelesen-/Schutz-Status + Direct/Group/Friend-Dispatch ohne veraltete Legacy-FCM-HTTP-Calls); `HomeFragment` lädt News und Studio-Banner-Widgets vollständig aus Firestore im gewählten Design-Modell (`fitness_dark`, `glass_hero`, `split_kpi`, `minimal_clean`) inkl. Cloud-gesteuertem Wetter-API-Key ohne fest einprogrammierte Tipps oder Zufallszahlen
- [x] 2026-12-17 00:05 Check-In Bottom Sheet 2,5-Sekunden-Ladebalken (`QrCheckInBottomSheet.kt`, `bottom_sheet_qr_checkin.xml`, `bg_checkin_progress.xml`): Sicherheitscode- und Intervall-Text im QR-Check-In entfernt und durch einen animierten 2,5-Sekunden-Ladebalken (linear 0–100 % passend zur QR-Rotation) ersetzt
- [x] 2026-12-17 00:30 Community 2x2-Raster & 4. Button „Experience“ (`fragment_community.xml`, `CommunityFragment.kt`, `ic_experience.xml`, `ExperienceActivity.kt`, `activity_experience.xml`, `item_experience_post.xml`, `AndroidManifest.xml`): Community-Layout von 3er-Pyramide auf echtes 2x2-Raster erweitert (`Freunde`, `Nachrichten`, `Community Map`, `Experience`); neue `ExperienceActivity` mit 24h-Studio-Stories-Leiste, Hybrid-Umschaltung zwischen `Feed` (Foto-Karussells) und `Clips` (`PagerSnapHelper`-Vollbild-Modus), Cloud-Anbindung (`experience_posts`/`experience_stories`), Likes und Beitragserstellung ohne Reiter-Emojis
- [x] 2026-12-17 00:40 Experience eigene Taskleiste, „Mein Bereich“ mit Nutzer-Profilbild & Lupe oben rechts (`activity_experience.xml`, `ExperienceActivity.kt`, `bottom_sheet_experience_search.xml`, `ic_exp_feed.xml`): Eigene 4-Tab-Taskleiste am unteren Rand von Experience (`Feed`, `Clips`, `Beitrag`, sowie unten rechts an der CrownBot-Position das runde Nutzer-Profilbild mit „Mein Bereich“ inkl. Eigenansicht & Statistik); oben rechts in der Ecke die Lupe, die das neue Such-Bottom-Sheet (`bottom_sheet_experience_search.xml`) über `MenuFactory` öffnet
- [x] 2026-12-17 01:26 Einheitliche Experience-Taskleiste (`activity_experience.xml`): Die drei separaten Blasen (`Feed`/`Clips`, `+`, `Mein Bereich`) zu einer durchgehenden abgerundeten schwebenden Leiste (`experienceBottomBar`, symmetrische Aufteilung `[Feed | Clips | (+) | Mein Bereich]` mit feinen Trennlinien) zusammengefügt sowie überarbeitete dünne Icons (`ic_back`, `ic_search_white`, `ic_exp_add`) eingebunden
- [x] 2026-12-17 01:36 Echte Experience-Stories & Feed ohne Willkommenskarte (`ExperienceActivity.kt`, `activity_experience.xml`, `item_experience_story.xml`, `bottom_sheet_experience_story_create.xml`, `dialog_experience_story_viewer.xml`, `bg_story_divider_bar.xml`): Eigene 24h-Story ganz links doppelt so groß (`52dp`) mit eigenem Profilbild, `+`-Badge und dünnem aufrechtstehendem grauem Trennbalken; rechts davon echte Story-Kreise aus `experience_stories` priorisiert nach Freunden (`friendships`) und Empfehlungen oder echtem Hinweis „Keine Stories verfügbar“ ohne Platzhalter; Klick auf eigene Story öffnet Story-Erstellen (Foto-Upload über `chat_media/exp_story_<uid>/` + Text) bzw. Vollbild-Viewer mit Progress-Balken und Löschen; Willkommenstext („Willkommen bei Experience / Ersten Beitrag teilen“) aus Feed/Clips entfernt (`Clips` technisch unverändert belassen)
- [x] 2026-12-17 01:52 Experience „Moments“, „Video-Feed“, „Deine Storie“ & Stories-Mehrfachauswahl (`ExperienceActivity.kt`, `activity_experience.xml`, `item_experience_moment_banner.xml`, `item_experience_moment_tile.xml`, `bottom_sheet_experience_story_create.xml`, `dialog_experience_story_viewer.xml`, `bottom_sheet_experience_search.xml`, `item_experience_post.xml`): Untere Experience-Reiter einheitlich auf `Moments` (Bilder, Karussells & GIFs inkl. der Stories-Leiste oben) und `Video-Feed` (Videos) umgestellt; 2-Elemente-Aufbau in `Moments` (großer 16:9 Highlight-Banner für das neueste Cloud-Ergebnis oben + 3x2-Raster mit 6 Cloud-Platzhalterrahmen `Cloud-Moment` direkt darüber platziert, näher an der unteren Taskleiste); deutsches Wording durchgehend auf „Deine Storie“ / „Storie“ (`ie`) vereinheitlicht; Storie-Upload auf Mehrfachauswahl (`EXTRA_ALLOW_MULTIPLE` für Fotos, GIFs & Videos) umgestellt, wobei jede ausgewählte Datei eine eigene 24h-Storie inkl. `VideoView`-Wiedergabe im Vollbild-Viewer erzeugt
- [x] 2026-12-17 02:08 Moments 15er-Mosaik-Raster & Kreis-Ladeindikator (`ExperienceActivity.kt`, `include_experience_moment_cell.xml`, `item_experience_moment_row_3x3.xml`, `item_experience_moment_row_2x2.xml`, `item_experience_moment_row_1x1.xml`, `item_experience_moment_loading.xml`): Moments auf feste 15er-Mosaik-Seiten ohne Lücken umgestellt (`3x3`, `3× 1x1`, linksbündiges `2x2` + zwei rechts gestapelte `1x1`, `3x3`, linksbündiges `2x2` + zwei rechts gestapelte `1x1`, `3x3`, `3× 1x1`), alle Zellen einheitlich mit `3dp`-Abständen und `1:1`-Proportionen sowie `15`-Dokumente-Firestore-Pagination (`startAfter`); am Ende jeder 15er-Seite dreht ein roter kreisförmiger Ladeindikator (`ProgressBar`, dauerhaft bis Cloud-Ergebnisse geladen sind bzw. als kurzer Pseudo-Ladeimpuls von 120 ms wenn keine weiteren Ergebnisse vorliegen)
- [x] 2026-12-17 02:14 Tab „Feed“ zurückbenannt & endloses Moments-Scrollen (`activity_experience.xml`, `bottom_sheet_experience_search.xml`, `ExperienceActivity.kt`): Reiter „Video-Feed“ in der Taskleiste, Suchleiste und Beitragserstellung wieder in `Feed` umbenannt (Cloud-Typ-Kompatibilität erhalten); Moments-Mosaik auf echtes unendliches Nachladen umgestellt (`displayedMomentsPageCount` erhöht beim Erreichen des Seitenendes fortlaufend um je 15 weitere Mosaik-Plätze – entweder echte nächste Firestore-Seiten, zyklische Wiederholung bei ≥15 Cloud-Posts oder weitere 15er-Platzhalterblöcke im Vorschau-Modus)
- [x] 2026-12-17 02:18 Vergrößerte Long-Press-Vorschau für Moments (`ExperienceActivity.kt`, `dialog_experience_moment_preview.xml`, `bottom_sheet_experience_moment_options.xml`, `bottom_sheet_experience_comments.xml`): Gedrückthalten jeder Mosaik-Kachel (`3x3`, `2x2`, `1x1`) öffnet eine einheitliche vergrößerte Rechteck-Vorschau (`4:5`) mit Echtzeit-Unschärfe (`RenderEffect` ab Android 12 + abgedunkeltem Hintergrund); unterhalb einer grauen Trennlinie liegen Kommentare (Live-Firestore-Subcollection), Liken, Weiterleiten sowie Drei Punkte mit Bottom Sheet inkl. „Text / Link kopieren“ und Melde-Funktion (`experience_reports`)
- [x] 2026-12-17 02:27 Tab-Tausch „Feed“ & „Moments“, Vorschau-Feinschliff & 3-Sekunden-Idle-Overlays (`ExperienceActivity.kt`, `activity_experience.xml`, `dialog_experience_moment_preview.xml`, `include_experience_moment_cell.xml`, `item_experience_feed_single.xml`): `Feed` nach ganz links und `Moments` rechts daneben getauscht; `Feed` zeigt jeweils genau ein Ergebnis pro Bildschirm (`PagerSnapHelper`, mit Profilbild ohne roten Rahmen, Anzeigename, Datum, Aktionsleiste, Stories-Leiste oben und Long-Press-Vorschau); in `dialog_experience_moment_preview.xml` roten Profilrahmen entfernt und Anzeigenamen + reines Datum ergänzt; in `Moments` fahren nach 3 Sekunden ohne Scrollen oben (Profilbild, Anzeigename, Datum) und unten (graue Trennlinie + Kommentare, Liken, Teilen, 3 Punkte) automatisch einschiebbare Overlay-Leisten in alle sichtbaren Kacheln und gleiten beim Weiterscrollen wieder zurück
- [x] 2026-12-17 02:38 Feed-Einzelansicht als Full-Bleed-Overlay mit reinen Vektor-Icons (`bg_feed_scrim_top.xml`, `bg_feed_scrim_bottom.xml`, `item_experience_feed_single.xml`, `ExperienceActivity.kt`): Beide Trennlinien in der Feed-Karte entfernt, Medien-Inhalt vollflächig hinter die Overlays gelegt, das 3-Punkte-Menü (`btnFeedSingleMore`) oben rechts neben Anzeigename/Badge verschoben und unten ausschließlich die Vektor-Icons (`ic_chat`, `ic_heart`, `ic_share`) ohne Textbeschriftung bei automatischer Kontrastanpassung (`bg_feed_scrim_top` / `bg_feed_scrim_bottom`) eingebunden
- [x] 2026-12-17 02:44 Feed-Aktionsleiste rechts (Community-Map-Stil) & „Mein Bereich“-Header überarbeitet (`item_experience_feed_single.xml`, `activity_experience.xml`, `ExperienceActivity.kt`): Kommentare, Liken und Teilen als runde `#000000`-Kreisbuttons (`bg_circle_button`) vertikal am rechten Rand im Feed platziert; in „Mein Bereich“ das Profilbild oben links vergrößert (`76dp`), den Button „Neuer Beitrag“ entfernt (unteres `+` in der Taskleiste bleibt unverändert) und unterhalb einer feinen Trennlinie die 3 Kennzahlen `Beiträge`, `Follower` und `Gefolgt` (`experience_follows`-Listener, ohne aktive Stories) angebunden
- [x] 2026-12-17 02:55 Dynamische Story-Highlights in „Mein Bereich“ (`bg_highlight_glow_ring.xml`, `bg_highlight_circle_core.xml`, `ic_highlight_sparkle.xml`, `ic_triangle_right.xml`, `item_experience_highlight.xml`, `activity_experience.xml`, `ExperienceActivity.kt`): Cloud-Erkennung eigener archivierter Stories (`experience_stories`) und expliziter Highlights (`experience_highlights`); Bereich bleibt ausgeblendet wenn keine Inhalte existieren; bei vorhandenen Highlights erscheint ein runder Button mit rotierendem Leuchtring, pulsierendem Stern-Vektor-Asset und animiert drehendem Aufklapp-Dreieck (rechts → unten), beim Öffnen gleiten die Kennzahlen geschmeidig nach unten und eine horizontal wischbare `50dp`-Leiste (5–6 Highlights im Blick) öffnet per Tippen den Story-Viewer
- [x] 2026-12-17 03:02 Vertikaler Slide-Wechsel in fester Höhe für Story-Highlights (`activity_experience.xml`, `ExperienceActivity.kt`): Kennzahlenzeile (`llExpMyStatsRow`) und `llExpMyHighlightsDrawer` teilen sich nun einen geklippten `74dp`-Wechsel-Container (`flExpMyBottomSwapSlot`), sodass die Profilkarte beim Öffnen/Schließen exakt gleich hoch bleibt – beim Aufklappen fahren die Zähler nach unten heraus und die Highlights gleiten von oben herein; beim Einklappen fahren die Highlights nach oben weg und die Zähler kehren von unten zurück
- [x] 2026-12-17 03:06 Steckbrief-Biografie & rotierende Profilbild-Blasen in „Mein Bereich“ (`bg_profile_orbit_bubble.xml`, `ExperienceProfileOrbitController.kt`, `activity_experience.xml`, `ExperienceActivity.kt`): Profilkopfkarte zeigt neben dem `76dp`-Profilbild ausschließlich die reine Steckbrief-Biografie (`tvExpMyBio` aus `user.bio` / `steckbrief`); `tvExpMyDisplayName` und `tvExpMyHandle` wandern über `ExperienceProfileOrbitController` als horizontal lesbare Blasen um den Avatar. **Regel für künftige Experience Other Profiles (getrennt von bestehenden Other Profiles):** Nach mindestens `3s` Verweilzeit dreht der Anzeigename von Mitte-links nach oben (`180°→270°`) und `@Nutzername` von Mitte-rechts nach unten (`0°→90°`), bleibt `5s` stehen, rotiert in gleicher Richtung bis Mitte-Höhe weg (`270°→360°` bzw. `90°→180°`) und wiederholt den Ablauf nach spätestens `15s` (Wiederverwendung von `ExperienceProfileOrbitController`).
- [x] 2026-12-17 03:16 70-Zeichen-Limit & Live-Zähler für Steckbrief-Biografie (`bottom_sheet_steckbrief.xml`, `MenuHelper.kt`): `etSteckbrief` auf `android:maxLength="70"` (5 × 14 Zeichen inkl. Leerzeichen für „Mein Bereich“) begrenzt und mit dem Live-Zeichenzähler `tvSteckbriefCharCount` (`0 / 70 Zeichen`, ab 70 rot hervorgehoben) sowie Begrenzung beim Laden und Speichern versehen
- [x] 2026-12-17 03:35 Social-Media Beitrags-Flow, KI-Banner, Erste-Beitrags-Glocke & 1×2 Profilraster (`bottom_sheet_experience_create_type.xml`, `MediaPreviewActivity.kt`, `activity_media_preview.xml`, `ExperiencePostComposeActivity.kt`, `activity_experience_post_compose.xml`, `item_experience_my_grid_tile.xml`, `item_experience_feed_single.xml`, `include_experience_moment_cell.xml`, `dialog_experience_moment_preview.xml`, `activity_experience.xml`, `ExperienceActivity.kt`, `AndroidManifest.xml`): Beim Klick auf `+` öffnet die Medienwahl (**Foto**, **GIF**, **Video**) → Galerie → Editor (`MediaPreviewActivity` im `EXPERIENCE_MODE` mit 6 Live-Filtern, Text, Zeichnung, Emoji, GIF-Unterstützung & „Weiter“) → Vollbild-Zusammenfassung (`ExperiencePostComposeActivity`) mit 5000-Zeichen-Kommentarfeld, Umfrage (bis 4 Optionen), Nutzer-Markierung, Ort-Markierung, verpflichtendem KI-Banner oben rechts (`bg_ai_badge`) und Cloud-Upload unter `chat_media/exp_post_{uid}/{ts}`. Regeln für Medien & UI: **Feed** zeigt nur Videos, **Moments** zeigt Foto + GIF + Video, **Mein Bereich** zeigt eigene Beiträge im 3-spaltigen `1×2`-Hochformatraster (Klick/Langdruck öffnen die vergrößerte Vorschau mit Video-Playback, Metadaten, Umfrage-Voting & KI-Banner oben rechts). Bei `0` Beiträgen erscheint grammatikalisch bereinigt (`<Name> hat noch keinen Beitrag gepostet.`) die Abfrage mit klickbarer Benachrichtigungs-Glocke (`experience_post_alerts`), die beim ersten veröffentlichten Beitrag echte Mitteilungen über `CloudNotificationManager` versendet (**Regel auch für künftige Experience Other Profiles**).
- [x] 2026-12-17 03:58 Experience-Fremdprofile & Profilverknüpfung (`ExperienceProfileHelper.kt`, `bottom_other_user_profile.xml`, `OtherUserProfileActivity.kt`, `CommunityFragment.kt`): `OtherUserProfileActivity` vollständig an das Experience-Profil-Layout angepasst (rotierender Orbit-Header mit Anzeigename & `@Nutzername`, reine Steckbrief-Biografie, aufklappbare Story-Highlights mit festem `74dp`-Wechselcontainer, Kennzahlen Beiträge/Follower/Gefolgt, Folgen/Gefolgt-Button über `experience_follows`, 3-spaltiges `1×2`-Beitragsraster mit vergrößerter Vorschau, Leer-Zustand mit Erste-Beitrags-Glocke `experience_post_alerts`, sowie erhaltene Funktionen Freundschaft, Chat, Steckbrief, Studios, Optionen und Dashboard-Umschalter). Klicks auf Profilbilder oder Namen in Feed, Moments, Story-Viewer und Vorschau öffnen direkt `OtherUserProfileActivity` bzw. „Mein Bereich“ beim eigenen Konto.
- [x] 2026-12-17 04:05 Experience als neuer Community-Bereich & Experience Bar (`fragment_community.xml`, `CommunityFragment.kt`, `ExperienceActivity.kt`, `ProfileActivity.kt`, `ic_map_pin.xml`): Experience wurde direkt in `CommunityFragment` integriert, sodass die statische Haupt-Navigationsleiste (`Home`, `Training`, `Community`, `CrownBot`) durchgehend sichtbar bleibt (`ProfileActivity` respektiert `NAVIGATE_TO` auch bei Kaltstart; `ExperienceActivity` leitet nahtlos weiter). Die Überschrift `Community` ist wie auf den anderen Screens zentriert (`24sp` fett) mit „Deine Storie“ (`llExpOwnStory`) links auf gleicher Höhe und nur noch der Suche (`btnExperienceSearch`) oben rechts (altes Freundeslisten-Icon entfernt); die horizontale Stories-Liste (`llExperienceStoriesBar`) verläuft darunter über die volle Breite. Die schwebende **Experience Bar** (`experienceLeftBar`, `64dp`) sitzt vertikal mittig am linken Bildschirmrand in der Reihenfolge **Feed**, **Moments**, **Stecknadel / Map** (`navExpMap` zur `CommunityMapActivity`), **`+`**, Papierflieger **Nachrichten** (`navExpChats` mit `@drawable/ic_send` und Live-Ungelesen-Badge `tvMessageCounter`) sowie **Mein Bereich**. Oben links an der Ecke sitzt der runde Augen-Toggle (`btnExpLeftBarToggleEye` mit `ic_eye_visible`/`ic_eye_hidden`), über den die Bar ein- und ausgeblendet wird, während das Auge fest sichtbar bleibt. In „Mein Bereich“ zeigt die Kennzahlen-Zeile neben `Beiträge`, `Follower` und `Gefolgt` exklusiv für den eigenen Nutzer den 4. Zähler **Freunde** (`llExpMyFriendsStat` / `tvExpMyFriendsCount`, ohne `kundenservice`, Klick öffnet die Freundesliste).
- [x] 2026-12-17 04:30 Steckbrief-Biografie-Limit angehoben & direktes Bio-Textfeld in Vorschau (`MenuHelper.kt`, `bottom_sheet_steckbrief.xml`, `dialog_experience_bio_preview.xml`, `ExperienceProfileHelper.kt`, `CommunityFragment.kt`): Eingabe-, Lade-, Speicher- und Live-Zähler-Limit für die Steckbrief-Biografie von `70` auf `160` Zeichen erhöht; im eigenen Experience-Profil („Mein Bereich“) öffnet ein Klick auf „Noch keine Biografie hinterlegt.“ (sowie der Bearbeiten-Button in der Vorschau bei bestehender Biografie) direkt ein Eingabetextfeld mit Live-Zeichenzähler und Speicher-Sync (Room, SharedPreferences & Firestore) innerhalb von `dialog_experience_bio_preview.xml`.
- [x] 2026-12-17 04:50 Automatische E-Mail-Kopie im Kundenservice-Chat (`bottom_kundenservice_ticket_menu.xml`, `DirectChatActivity.kt`, `SupportTicket.kt`): Im Burger-Menü des Kundenservice-Chats lässt sich per Schalter („Antworten auch per E-Mail erhalten“) festlegen, dass jede einzelne Antwort vom Kundenservice automatisch zusätzlich an die eigene Konto-E-Mail versendet wird (`users.kundenserviceEmailCopy` & `support_tickets.emailCopyEnabled` / `customerEmail`); beim Versand folgt im WebTool automatisch die E-Mail-Auslieferung inkl. App-Benachrichtigung.
- [x] 2026-12-17 04:22 Moments-Vorschau vereinheitlicht (`CommunityFragment.kt`): Kurzes Tippen und Gedrückthalten auf Moments-Kacheln öffnen jetzt beide identisch `showMomentEnlargedPreview`; ungenutzte Einzelpost-Vorschau (`showMomentDetailDialog` / `ExperiencePostAdapter`) bereinigt.
- [x] 2026-12-17 04:20 Eigenständige Biografie-Vorschau mit „Mehr“ & Social-Media-App-Icons (`dialog_experience_bio_preview.xml`, `ExperienceProfileHelper.kt`, `bottom_other_user_profile.xml`, `OtherUserProfileActivity.kt`, `fragment_community.xml`, `CommunityFragment.kt`): Im Experience-Fremdprofil wurde der `Steckbrief`-Button entfernt (`HomeFragment` behält sein Bottom Sheet bei). Die Biografie bildet im Fremdprofil und in „Mein Bereich“ ein eigenes klickbares Element (`llOtherBioWrap` / `llExpMyBioWrap`), blendet bei voller 5-Zeilen-Grenze automatisch **Mehr** ein und öffnet beim Tippen die vergrößerte Biografie-Vorschau (`dialog_experience_bio_preview.xml` inkl. Blur) im Stil der Beitragsvorschau. Gesetzte Social-Media-Accounts (`instagram`, `tiktok`, `xPlatform`) erscheinen als reine App-Icons vertikal links neben dem Profilbild (`llOtherSocialIcons` / `llExpMySocialIcons`) mit direkter Weiterleitung.
- [x] 2026-12-17 07:36 Vier-Repository-Abgleich, Browser-WebApp-Angleichung & 10-Minuten-WhatsApp-Monitoring-Regel (`README.md`, `.gitignore`, `WebToolFK`, `WebToolFKWindowsApp`, `WebAppFKWindowsApp`): Stand der Android-App (`3d9c05a` inkl. Experience, Orbit-Blasen, 160-Zeichen-Bio, Highlights, Social-Icons, Erste-Beitrags-Glocke, Kundenservice-E-Mail-Kopie) vollständig auf die Browser-WebApp und beide nativen Windows-Desktop-Apps übertragen sowie Monitoring-/Push-Zeitstempel vereinheitlicht.
- [ ] Vorschau Datei-Senden: Bildunterschrift, lokale Sofort-Blase, Gruppen-Vorschau
- [ ] Galerie-Raster mit Mehrfachauswahl, Bild/Video zuschneiden, Video stumm schalten
- [ ] Echtes Erhalten-am in Medienansicht
- [ ] HEVC-Videos ohne Handy-Einstellung
- [ ] PDF-Anhang Test
- [x] 2026-12-16 19:42 Ticket-Feinheiten (Status-Reiter, Ich übernehme, Ticket schließen/wieder öffnen & Kunden-Ticket-Historie)
- [ ] Umfragen mit Balkendiagramm
- [ ] Telegram & WhatsApp Business (Meta) als externe Kanäle
- [ ] SEPA-Tab (Vertrag & SEPA)
- [ ] Projekte wieder privat stellen & WebTool-Admins für neue Leute anlegen

- **2026-12-17, ca. 07:30 Uhr CET (Coding Bro):** Coding Bro wertet ab jetzt alle 10 Minuten alle vier FitnessKind-Projekte auf GitHub aus (FitnessKindV6, WebToolFK, WebToolFKWindowsApp, WebAppFKWindowsApp) und gibt Erik eine Zusammenfassung. Ab hier hatte Coding Bro keine neueste Information mehr als die Stände App/WebTool 7-Uhr-Update vom 17.12.2026 und die beiden neu dazugekommenen Windows-Apps. Neue Stände bitte wie bisher mit Zeitstempel hier eintragen, damit die 10-Minuten-Auswertung sie sicher findet.
- [x] 2026-12-17 07:43 Abschluss 4-Repository-Abgleich (nach Merge mit Coding Bro `fd45b3f`): Browser-WebApp (`WebToolFK/app/webapp.html`, `webapp-experience.js`, `cloud-sync.js`) sowie beide nativen Windows-Desktop-Apps (`WebToolFKWindowsApp` & `WebAppFKWindowsApp`) laufen 1:1 auf dem aktuellen `FitnessKindV6`-Stand; alle Syntax-, UX- und Layout-Tests (26 WebTool-Ansichten × 7 Auflösungen) sind grün und sämtliche 4 Repositories sind synchron auf GitHub gepusht.
- [x] 2026-12-17 08:53 Einheitliches neues FitnessKind-App-Icon (Schild mit Hantel & Glühbirne) für Android integriert (`drawable/ic_launcher_background.xml` auf `#08080C`, Adaptive-Icon-Foreground & Legacy/Round-Icons across `mipmap-mdpi` bis `mipmap-xxxhdpi` als PNG aktualisiert, alte `.webp`-Launcher entfernt, Notification-Vector `drawable/ic_launcher_foreground.xml` erhalten) – identisches Desktop-Icon ebenfalls in `WebToolFKWindowsApp` & `WebAppFKWindowsApp` ausgerollt und Android Gradle-Build (`:app:assembleDebug` -> `BUILD SUCCESSFUL`) bestanden.
- [x] 2026-12-17 09:58 Bottom-Sheet-Updater analog zur Desktop-Member-App ergänzt (`ic_update_download` ohne Text links auf Höhe von **App Einstellungen** in `bottom_sheet_settings.xml` und **Menü** in `bottom_sheet_main_menu.xml`, roter Update-Zähler auf Topbar-`btnMenu` in `activity_login.xml`/`activity_profile.xml` sowie `AppUpdateHelper.kt`, `EnergyWaveProgressBar.kt` ohne Zeitlogik, `dialog_app_updater.xml` und Live-Update-Suche über Cloud Firestore `admin_config/global_dashboard` in `CloudContentSyncManager.kt`); Android Gradle-Build (`:app:assembleDebug` -> `BUILD SUCCESSFUL`) nach Behebung des `Paint.Join.ROUND`-Fehlers in `EnergyWaveProgressBar.kt` bestanden.
- [x] 2026-12-17 10:26 Finaler GitHub-Push aller vier Repositories (`FitnessKindV6`, `WebToolFK`, `WebToolFKWindowsApp`, `WebAppFKWindowsApp`) sauber verifiziert und synchron mit aktuellem Zeitstempel hochgeladen.
- [x] 2026-12-17 15:12 **Goal erreicht:** 4-Repository-Status synchron aktualisiert (Studiomanager `WebToolFK` & `WebToolFKWindowsApp` um echte Wiedervorlagen, Briefkopf in Inhalte und System-Mails inkl. MX/SPF/DKIM/DMARC-Anleitung erweitert und verifiziert).
- [x] 2026-12-17 15:48 **Goal erreicht – Community erweitert (Kommentar-Übersicht pro Beitrag in `ExperienceCommentsController.kt`, `bottom_sheet_experience_comments.xml`, `ExperienceActivity.kt`, `ExperienceProfileHelper.kt`, `CommunityFragment.kt`, `ExperiencePostComposeActivity.kt`, `storage.rules`):**
  - [x] **Kommentar-Übersicht pro Beitrag:** Live-Verlauf über Firestore (`experience_posts/{postId}/comments`) mit sofortiger lokaler optimistischer Anzeige, `Europe/Berlin`-Zeitstempeln, Quelle/Stand im Label sowie sichtbarer Listener-Fehleranzeige.
  - [x] **Medien & Eingabe:** Wiederverwendung von `EmojiPickerDialog` & `ChatMediaHelper` (`showReactionPicker`, `toggleReaction`, `resolveMimeAndExt`); Sticker & GIFs (12 FitnessKind-Sticker, 8 GIFs + eigene GIF-URL), Bilder & Sprachkommentare über Firebase Storage (`experience_comments/{postId}/...`, abgesichert via `storage.rules`); leer = Audio-Knopf, Text/Anhang = Senden.
  - [x] **Interaktion & Moderation:** Live-Like-Counter am Beitrag und an jedem Kommentar (inkl. Feed/Moments/Vorschau), Kommentar-Reaktionen mit Live-Zähler, eingerückte Antworten unter dem Hauptkommentar sowie Melde-Dialog (`experience_comment_reports` → erscheint live unter **Warnungen** im Studiomanager).
  - [x] **7 Filter in exakter Reihenfolge:** Neueste → Von Freunden → Von internen Nutzern → Meiste Likes → Meiste Antworten → Meiste Reaktionen → Alphabetisch.
  - [x] **Verifizierung:** `./gradlew :app:compileDebugKotlin --no-daemon` (`BUILD SUCCESSFUL`), 0 UI-Emojis, 1:1 synchron mit `WebToolFK`, `WebToolFKWindowsApp` und `WebAppFKWindowsApp`.
- [x] 2026-12-17 16:17 **Goal erreicht – Home Studios Map auf einheitliche Community-Map vereinheitlicht (`CommunityMapActivity.kt`, `activity_community_map.xml`, `item_studio_map_card.xml`, `HomeFragment.kt`, `StudiosActivity.kt`, `StudioMapActivity.kt`):**
  - [x] **Eine gemeinsame Map-Anwendung:** `HomeFragment` (`btnStudios`) sowie Legacy-Aufrufe (`StudiosActivity`, `StudioMapActivity`) starten direkt `CommunityMapActivity` im Modus `MODE_STUDIOS` – keine zweite parallele Map mehr; bestehende Community-Map (`MODE_COMMUNITY`) bleibt unverändert erhalten.
  - [x] **Ausgewählte Studios markiert & anklickbar:** Live-Synchronisation via Room/Cloud (`studioDao().getAllStudiosFlow()` + `CloudContentSyncManager`), Favoriten- & Studio-Auswahl über festes scrollbares Auswahl-Popup (`Studios wählen`) weiterhin vollständig nutzbar.
  - [x] **Vertikaler Check-in-Button:** Neuer eigener Button (`btnCheckInMap`) direkt in `layoutRightButtons` nutzt die vorhandene Check-in-Logik (`QrCheckInBottomSheet` + `checkInDao` + Firestore `lastCheckIn`/`currentStudio`).
  - [x] **Untere Taskleiste & horizontal verschiebbare Studio-Items:** Untere schwarze Community-Taskleiste (`dividerMap` + `layoutBottomBar` mit `btnMenu`) übernommen; direkt darüber horizontaler verschiebbarer Lister (`rvSelectedStudiosStrip`) mit Studio-Items – Tippen zentriert den Marker, Marker-Klick scrollt zum passenden Item. Zahlen mit Quelle/Zeitpunkt (`Europe/Berlin`), sichtbare Listener-Fehler, 0 UI-Emojis, `./gradlew :app:compileDebugKotlin --no-daemon` (`BUILD SUCCESSFUL`).
- [x] 2026-12-17 16:58 **Goal erreicht – QR-Check-in erweitert, Studiofoto, Backup-Chip-Status & Live-Historie-Anbindung (`UserProfile.kt`, `QrCheckInBottomSheet.kt`, `bottom_sheet_qr_checkin.xml`, `CommunityMapActivity.kt`):**
  - [x] **Nutzer-Datenbank & Backup-Chip-Status:** `UserProfile.kt` um `internalPhotoUrl`, `checkInQrUpdatedAt`, `chipUid`, `chipType`, `chipStatus` und `isBlocked` erweitert; `QrCheckInBottomSheet` beobachtet `users/{uid}` live per Snapshot-Listener und zeigt Studiofoto (internes Erkennungsfoto mit Profilfoto-Fallback), Namen sowie maskierten Backup-Chip-Status (Aktiv / Gesperrt / Nicht hinterlegt).
  - [x] **Sperrschutz & QR-Cloud-Sync:** Gesperrte Konten erhalten keinen aktiven QR-Code (klare Sperrmeldung); aktive Konten synchronisieren `checkInQrCode` + `checkInQrUpdatedAt` alle 2,5 s mit sichtbarem `Europe/Berlin`-Stand & Fehleranzeige.
  - [x] **Live-Historie-Anbindung (`access_checkin_events`):** `CommunityMapActivity.handleCheckInAction` bucht jeden App-Check-in inklusive Studiofoto direkt in `access_checkin_events`, sodass er sofort live im Studiomanager erscheint.
  - [x] **Verifizierung:** `./gradlew :app:compileDebugKotlin --no-daemon` (`BUILD SUCCESSFUL`), 0 UI-Emojis, 1:1 synchron mit `WebToolFK`, `WebToolFKWindowsApp` und `WebAppFKWindowsApp`.

- [x] 2026-12-17 19:45 **Goal erreicht – Ticket Management, Einheitlicher Bot, Live-Umfragen, Bezahlung & FitnessKind Together Coding (5 Repos synchron):**
  - Android (`FitnessKindV6`): `UnifiedSupportBotManager.kt`, `DirectChatActivity.kt` und `bottom_kundenservice_ticket_menu.xml` um den einheitlichen 9-Punkte-Service-Bot (identisch zu WebApp/WhatsApp/Telegram, Antworten strikt aus echten Firestore-Daten ohne erfundene Preise, transparente Bot-Kennzeichnung, nur Kundenservice-Chat), Live-Umfragen (`bot_surveys`) mit WhatsApp-Balkendiagramm (Prozent, Stimmenzahl, `Europe/Berlin`-Zeitstempel, sichtbare Listener-Fehler, 1-Stimme-Regel) sowie sichtbare Stand-Anzeige erweitert (`:app:compileDebugKotlin` -> `BUILD SUCCESSFUL`).
  - Regeln 1:1 gespiegelt: `firestore.rules` (veröffentlichen unter **Firebase Console -> Firestore Database -> Regeln**) & `storage.rules` (veröffentlichen unter **Firebase Console -> Storage -> Regeln**, NICHT Firestore) für `support_tickets`, `webtool_channel_connections`, `bot_surveys`, geschützte `payment_sepa_mandates`, `payment_transactions`, `payment_audit_log` und isolierte `together_coding_users`.
  - Extern-Anbindungen ehrlich markiert (*bereit, Live-Verbindung braucht Einrichtung*): Meta WhatsApp Business API, Telegram Bot Token, Zahlungsanbieter (Stripe empfohlen + PayPal/Mollie/Adyen/Klarna/SumUp/VR/Sparkasse) sowie Google Drive / OneDrive in `FitnessKindTogetherCoding`. **Goal erreicht.**
- [x] 2026-12-18 20:35 **Goal erreicht – Echte Health-Connect-Vitalwerte (ohne Simulationen) + CrownBot 3-Modi-Anbindung & Vitalwerte-Lebensstil-Coach (`HealthConnectManager.kt`, `VitalwerteActivity.kt`, `activity_vitalwerte.xml`, `AndroidManifest.xml`, `CrownBotConnectionConfig.kt`, `CrownBotVitalAdvisor.kt`, `CrownBotConnectionDialogHelper.kt`, `CrownbotClient.kt`, `KiCoachFragment.kt`, `ProfileActivity.kt`, `bottom_ki_settings_menu.xml`):**
  - [x] **Nur echte Health-Connect-Werte, Null Simulationen:** Hardcoded Gewicht (`85 kg` / `90 kg`), Fake-Gerät (`Pixel 8 Pro (Intern)`) und Platzhalter (`0 BPM`/`N/A`) vollständig entfernt. `HealthConnectManager.readRealSnapshotForDay` liefert ausschließlich tatsächlich vorhandene Health-Connect-Messwerte (inkl. Ruhepuls, SpO2, Distanz + realer Quell-App & `Europe/Berlin`-Zeitstempel); fehlende Metriken werden konsequent ausgeblendet, sichtbare Kreise lückenlos neu angeordnet und bei 0 realen Werten ein ehrlicher Leerzustand + Health-Connect-Einstellungsbutton angezeigt.
  - [x] **CrownBot 3-Modi-Architektur:** Einheitliche Auswahl & Live-Verbindungstest in `VitalwerteActivity` und `KiCoachFragment`: **1) InternCloud (FitnessKind)** (Firestore-Wissen, Verlauf & Vital-Sync), **2) Cloud via API-Keys** (eigener API-Key für Google Gemini, OpenAI, Anthropic oder Custom – ausschließlich lokal gespeichert & maskiert, lernt mit dem gewählten Herausgeber), **3) Lokal (nur dieses Gerät)** (100 % offline/gerätebezogen ohne Cloud-Übertragung).
  - [x] **CrownBot Vitalwerte-Tipps & Lebensstil-Bedeutung:** Eingebetteter **CrownBot Vital-Coach** erklärt zu jedem vorhandenen echten Messwert verständlich, was er für einen gesunden Lebensstil bedeutet, liefert konkrete Tipps und übergibt per Klick „CrownBot fragen“ nur die realen Messwerte direkt in den CrownBot-Chat (`KiCoachFragment`).
  - [x] **Verifizierung:** `bash ./gradlew :app:compileDebugKotlin --no-daemon` (`BUILD SUCCESSFUL`), 0 Simulationen, 0 hartkodierte API-Keys, 1:1 synchron mit `WebToolFK`, `WebToolFKWindowsApp` und `WebAppFKWindowsApp`. **Goal erreicht.**
- [x] 2026-12-18 21:18 **Goal erreicht – Android App-Update-Benachrichtigungen & Steuerung im Benachrichtigungen-Menü (`NotificationHelper.kt`, `AppUpdateHelper.kt`, `AppUpdateCheckWorker.kt`, `bottom_sheet_communication.xml`, `MenuHelper.kt`, `ProfileActivity.kt`, `MainActivity.kt`, `LoginActivity.kt`, `strings.xml`):**
  - [x] **Automatische System-Benachrichtigung bei neuen Updates:** `AppUpdateHelper` löst bei neuem Cloud-Stand (`applyCloudConfigSnapshot` / `checkForUpdatesNow`) duplikatfrei pro Version (`APP_UPDATE_NOTIFICATION_ID = 1003`) eine Android-Benachrichtigung inkl. Cloud-Mitteilungseintrag aus (Android 13+ `POST_NOTIFICATIONS`-sicher); Tippen auf die Benachrichtigung öffnet direkt den App-Updater (`AppUpdateHelper.showUpdaterDialog`).
  - [x] **Periodische Hintergrund-Prüfung (`AppUpdateCheckWorker`):** Prüft alle 6 Stunden bei aktiver Internetverbindung automatisch auf neue Updates und wird beim Ausschalten sofort abgebrochen.
  - [x] **Steuerung im Benachrichtigungen-Menü:** Neue Kategorie **System & Updates → App-Updates** (`switch_app_updates`, Key `notify_app_updates`, Standard aktiv) mit Status-Zeitstempel (`Europe/Berlin`) und Direkt-Button **„Jetzt nach App-Updates suchen“** in `bottom_sheet_communication.xml` (einheitlich über `MenuHelper.showCommunicationDialog`). **Goal erreicht.**
- [x] 2026-12-18 22:32 **Goal erreicht – API-Key Einrichtungs-Anleitungen mit Direktlinks & Verlängerung:** `CrownBotConnectionConfig.kt` und `CrownBotConnectionDialogHelper.kt` um anbieterspezifische Schritt-für-Schritt-Anleitungen (Google Gemini, OpenAI, Anthropic, Custom), direkte Browser-Links zur Key-Erstellung & Abrechnung/Verlängerung sowie Gültigkeits-Hinweise ergänzt. **Goal erreicht.**
