# Trainingsplan-Code Backup & Rollback-Memory (`FitnessKindV6` – 18.12.2026)

Dieser Memory-Eintrag sichert den **vollständigen Originalzustand** aller Trainingsplan-Dateien in `FitnessKindV6` vor der Vereinheitlichung (Single Source of Truth `TrainingPlanDomain.kt`, sauberes JSON-Format mit Legacy-Pipe-Kompatibilität, gemeinsamer Geräte-Katalog & Biomechanik-Prüfung).

## Exakter Git-Stand vor der Umstrukturierung
- **Repository:** `erikgoersch0401-design/FitnessKindV6` (Branch `master`)
- **Pre-Refactor Commit-SHA:** `5b89c30`
- **Lokale Vollkopien aller Originaldateien:** [`docs/memory/trainingsplan-backup-2026-12-18/`](trainingsplan-backup-2026-12-18/)
  - `TrainingsplaeneActivity.kt`
  - `CreateTrainingPlanActivity.kt`
  - `TrainingPlanAssistantActivity.kt`
  - `ActiveTrainingActivity.kt`
  - `PlanDetailInfo.kt`
  - `TrainingPlanPdfGenerator.kt`
  - `TrainingPlanEntity.kt`
  - `TrainingFragment.kt`
  - `SearchTrainingPlansActivity.kt`
  - `CrownbotClient.kt`

## 1-Befehl-Rollback (falls alter Zustand wiederhergestellt werden soll)
```bash
git checkout 5b89c30 -- \
  app/src/main/java/com/example/fitnesskindv6/TrainingsplaeneActivity.kt \
  app/src/main/java/com/example/fitnesskindv6/CreateTrainingPlanActivity.kt \
  app/src/main/java/com/example/fitnesskindv6/TrainingPlanAssistantActivity.kt \
  app/src/main/java/com/example/fitnesskindv6/ActiveTrainingActivity.kt \
  app/src/main/java/com/example/fitnesskindv6/PlanDetailInfo.kt \
  app/src/main/java/com/example/fitnesskindv6/TrainingPlanPdfGenerator.kt \
  app/src/main/java/com/example/fitnesskindv6/ai/CrownbotClient.kt
rm -f app/src/main/java/com/example/fitnesskindv6/TrainingPlanDomain.kt
```
Alternativ liegen alle Originaldateien direkt 1:1 in `docs/memory/trainingsplan-backup-2026-12-18/`.
