# Wissensatlas

Eine deutsche Android-App für Allgemeinwissen: kurze Artikel mit Belegen, Suche und Filter, Vergleiche, Zeitleisten, Merkliste und Sammlungen. Sie funktioniert ohne Netz, ohne Konto und ohne laufende Kosten.

Was fertig, getestet und offen ist, steht in [STATUS.md](STATUS.md).

## Nur mit dem Handy

**App installieren**

1. Öffne im Handybrowser die [Actions-Übersicht](https://github.com/storiovoice-art/Knowledge/actions/workflows/android.yml) und melde dich bei GitHub an. Ohne Anmeldung lässt sich nichts herunterladen.
2. Tippe auf den obersten Lauf mit grünem Haken.
3. Scrolle zu **Artifacts** und tippe auf **Wissensatlas-APK**. Falls der Bereich fehlt, schalte im Browsermenü „Desktopwebsite“ ein.
4. Öffne die ZIP-Datei in deiner Dateien-App und entpacke sie.
5. Tippe auf `Wissensatlas-debug.apk`. Android fragt beim ersten Mal, ob diese App Pakete installieren darf. Erlaube es für die Dateien-App und bestätige die Installation.

Die Dateien bleiben sieben Tage abrufbar. Danach startest du auf derselben Seite über **Run workflow** einen neuen Lauf. Dieser Knopf erscheint erst, wenn der Workflow auch auf dem Hauptbranch liegt. Bis dahin öffnest du den letzten Lauf und tippst auf **Re-run all jobs**.

**Neue Artikel einspielen, ohne die App neu zu installieren**

1. Lade beim selben Lauf das Artefakt **Wissensatlas-Inhalte** herunter und entpacke es.
2. Öffne in der App **Einstellungen**, dann **Wissenspaket aus Datei öffnen**.
3. Wähle `erweiterung-1.json`. Die App prüft das Paket und zeigt, was dazugekommen ist.

`beispiel-update.json` ist ein zweites Paket zum Ausprobieren. Es ergänzt den vorhandenen Artikel „Inflation“.

## Verbindungen nach außen

| Ziel | Wann | Was übertragen wird |
|---|---|---|
| Eigener Artikelkanal | nur mit eingetragener Adresse, täglich oder über „Jetzt aktualisieren“ | Abruf von Manifest und Paket |
| `api.worldbank.org` | beim Antippen von „Wert abrufen“, wöchentlich nur wenn eingeschaltet | Land und Kennzahl |
| `de.wikipedia.org`, `en.wikipedia.org` | erst beim Antippen von „In der Wikipedia suchen“ | Suchbegriff und deine Kontaktangabe |
| Browser | beim Öffnen eines Quellenlinks oder der Browsersuche | die jeweilige Adresse |

Merkliste, Verlauf, Sammlungen, Notizen und Einstellungen bleiben auf dem Gerät. Die App enthält keine Werbung und keine Analyse. Auch die Cloud-Sicherung von Android ist abgeschaltet. Nutze deshalb **Einstellungen → Persönliche Daten → Sichern**.

## Wenn etwas nicht klappt

| Problem | Lösung |
|---|---|
| „App nicht installiert“ über einer älteren Testversion | Die Signatur hat gewechselt. Erst in der App unter „Persönliche Daten“ **Sichern**, dann die alte Version deinstallieren, die neue installieren und **Sicherung einlesen**. |
| Kein Artefakt sichtbar | Bei GitHub anmelden, „Desktopwebsite“ einschalten und prüfen, ob der Lauf grün und jünger als sieben Tage ist. |
| „Wissenspaket“ wird abgelehnt | Die ZIP-Datei zuerst entpacken und die `.json` wählen. Die App nennt den Grund. Der bisherige Bestand bleibt unverändert. |
| Wikipedia-Suche öffnet nur den Browser | Wikimedia verlangt eine Kontaktangabe des Projekts. Du kannst sie unter **Einstellungen → Online nachschlagen** eintragen. |
| Kein Jahreswert bei „Inflation“ | Der Abruf braucht Netz. Ein früher geladener Wert bleibt mit Datum stehen. |

## Weiterarbeiten

- [CLAUDE.md](CLAUDE.md): Regeln für jede weitere Sitzung
- [docs/redaktionsauftrag.md](docs/redaktionsauftrag.md): fertiger Auftrag für neue Artikel
- [docs/themenliste.md](docs/themenliste.md): nächste Themen
- [docs/artikelkanal.md](docs/artikelkanal.md): automatischer Abruf neuer Artikel
- [docs/wochenaufgabe.md](docs/wochenaufgabe.md): Vorlage für eine wöchentliche Prüfung
- [docs/release-signatur.md](docs/release-signatur.md): vor dem dauerhaften Einsatz

Schriften und Symbole stehen unter freien Lizenzen, siehe [docs/lizenzen](docs/lizenzen).
