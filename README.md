# 🏋️ FitnessKind V6 - App & Dynamic Content Documentation

Willkommen im Repository von **FitnessKind V6**. Dieses Dokument dient als Hauptübersicht und Beschreibung für den GitHub Upload. Es erläutert die Architektur der 4 Haupt-Fragmente, die Navigationsstruktur sowie alle dynamischen Inhaltsbereiche der App.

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
  - Synchronisation zwischen lokaler SQLite/Room-Datenbank und Firebase Firestore über [`FirestoreSyncHelper.kt`](app/src/main/java/com/example/fitnesskindv6/FirestoreSyncHelper.kt).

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
