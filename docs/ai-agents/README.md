# Dokumentation fuer KI-Agenten (TagPlay Android - Native Kotlin)

Ergaenzung zu AGENTS.md fuer die Umsetzung von TagPlay Android - Native Kotlin (Phase 2: P2-01 bis P2-10).

## Dateien
- 01-coding-guardrails.md - Unveraenderliche Verbote & Sicherheitsregeln
- 02-definition-of-done.md - Verbindliche Abnahme-Checkliste pro Task
- 03-git-workflow.md - Git-Server-Repository, Commit-Pflicht, striktes Push-Verbot, Trennung der beiden Projekte

## Aktueller Verifikationsstand
- Gesamtpruefung: `./gradlew syncSharedConfig ktlintCheck detekt lintDebug testDebugUnitTest createDebugUnitTestCoverageReport assembleDebug assembleRelease`
- Qualitaet: 113/113 Tests gruen, 0 Lint-Findings, 0 Compiler-Warnungen, JaCoCo-Domaenen-Coverage 97,71 % Line / 91,10 % Branch, R8-Release-APK & GitHub-Actions-CI gruen.
