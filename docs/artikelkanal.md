# Artikelkanal einrichten (freiwillig)

Mit einem Kanal holt die App freigegebene Artikel selbst ab. Ohne Kanal ist sie vollständig nutzbar.

**Wichtig:** Der Ablageort ist öffentlich. Dort gehören nur freigegebene Artikelpakete hin, niemals App-Code, Notizen oder Sicherungsdateien.

## Einmalig einrichten

1. Lege auf GitHub ein eigenes, leeres und öffentliches Repository an, zum Beispiel `wissensatlas-inhalte`.
2. Lade zwei Dateien hinein: `manifest.json` und das Paket, auf das es verweist. So entstehen sie:

   ```bash
   ./gradlew -q :tools:run --args="paket content/pakete/erweiterung-1.json ausgabe --auf content/start/wissensatlas-start.json"
   ```

   Ohne Computer lässt du das eine Claude-Code-Sitzung erledigen und lädst die Dateien im Handybrowser über **Add file → Upload files** hoch.
3. Öffne dort `manifest.json`, tippe auf **Raw** und kopiere die Adresse. Sie beginnt mit `https://raw.githubusercontent.com/`.
4. Trage sie in der App unter **Einstellungen → Artikelkanal** ein und tippe auf **Jetzt aktualisieren**.

## Vom Entwurf zum Abruf

1. **Entwurf:** Artikel nach dem [Redaktionsauftrag](redaktionsauftrag.md) schreiben lassen.
2. **Prüfung:** `./gradlew :tools:validateContent` findet Datenfehler. Ob ein Text stimmt, prüfst du an den Quellen.
3. **Freigabe:** Du entscheidest. Ohne deine Freigabe wird nichts hochgeladen.
4. **Veröffentlichen:** Zuerst das neue Paket hochladen, danach `manifest.json` ersetzen.
5. **Abruf:** Die App prüft etwa täglich oder auf Knopfdruck.

## Was die App prüft

HTTPS, gleiche Herkunft von Manifest und Paket, Größe, SHA-256, Schema, IDs, Quellen, Verweise und Versionsfolge. Stimmt etwas nicht, bleibt der alte Bestand. Die Prüfsumme erkennt beschädigte Dateien. Sie beweist nicht, wer die Datei geschrieben hat. Wer in dein Inhalte-Repository schreiben darf, bestimmt also, was in deiner App erscheint.

Ein Manifest gehört zu genau einem Paket. Neue Artikel kommen in dasselbe Paket, mit höherer `contentVersion`.
