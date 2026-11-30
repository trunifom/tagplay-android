# Git-Workflow (TagPlay Android)

## Repository
- Projekt: tagplay-android (Ordner `tagplay-android`)
- GitHub: https://github.com/trunifom/tagplay-android.git (remote `origin`, Branch `main`)
- Schwesterprojekt `tagplay-web` ist ein getrenntes Repo in einem anderen Ordner (https://github.com/trunifom/tagplay-web.git).

## Regeln fuer KI-Agenten
1. **Pushen nur mit Freigabe:** Im lokalen VS-Code-Betrieb niemals pushen (dort pusht der Mensch). In Cloud-Umgebungen wie **Antigravity** (Remote-VM) darf nach kurzer Rueckfrage bzw. expliziter Freigabe des Nutzers normal gepusht werden – niemals ungefragt und niemals per `--force`.
2. **Immer committen:** Nach jedem abgeschlossenen Task (bzw. sinnvollen Teilschritt) lokal committen, erst nachdem die Pruefungen gruen sind und die 4 Dokumentationen synchronisiert wurden. Commit-Nachrichten im Format `feat(P2-01): ...`, `docs: ...`, `chore: ...`.
3. **Projekte strikt trennen:** In diesem Repo nur tagplay-android aendern. Vor jedem Commit `git rev-parse --show-toplevel` und `git remote -v` pruefen - die URL muss `trunifom/tagplay-android.git` enthalten. Niemals Dateien im Ordner `tagplay-web` aendern oder dort committen.
4. Keine Geheimnisse committen (`keystore.properties`, `*.jks`, `local.properties`, Tokens).

## Manuelles Pushen durch den Menschen
```bash
cd tagplay-android
git status
git log --oneline origin/main..HEAD   # nach erstem Push: noch nicht gepushte Commits
git push -u origin main               # erster Push; danach genuegt: git push
```
Beim ersten Push fragt Git ggf. nach GitHub-Login (Browser/Token). Falls das Remote schon Commits enthaelt (z. B. README von GitHub): erst `git pull --rebase origin main`, dann pushen.
