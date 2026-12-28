# Status

Stand: 28.12.2026, Version 0.1.0 (Testversion)

## Fertig

- Vier Bereiche: Entdecken, Themen, Suche, Bibliothek. Hell, Dunkel, große Schrift und Tablet.
- 18 Startartikel mit 28 Quellen, Querverweisen, Vergleichen und Zeitleisten, alles ohne Netz.
- Suche mit Rangfolge, Tippfehlerkorrektur und kombinierbaren Filtern, auch nach Zeitraum.
- Merkliste, Verlauf, Sammlungen, Notizen, Sicherung und Rückspielung.
- Wissenspakete aus Datei oder eigenem Artikelkanal, mit Prüfung, Änderungsübersicht und Rückfall auf den alten Stand.
- Datierter Inflationswert der Weltbank, Wikipedia-Suche auf Wunsch.
- Paketwerkzeug, JSON-Schema, APK-Workflow und Anleitungen.
- Zur Prüfung vorgelegt: `content/pakete/erweiterung-1.json` mit 11 Artikeln, 22 Quellen, 3 Vergleichen und 1 Zeitleiste. Es gehört nicht zum Startbestand.

## Nachgewiesene Tests

**Lokal, simuliert (28.12.2026):** 75 Tests bestanden, 1 absichtlich übersprungen (Live-Test, siehe unten). Lint ohne Befund, APK gebaut. Geprüft sind unter anderem Import, beschädigte und veraltete Pakete, Kanal mit Testserver, Ausfall des Netzes, Neustart, Zeitplan und Bedienabläufe. Bildschirmfotos entstehen in vier Darstellungen, jetzt auch von Filter, Vergleich und Zeitleiste, und wurden stichprobenartig angesehen.

**Mit echtem Dienst:** Der Weltbank-Abruf der App lieferte für Deutschland 2025 den Wert 2,17 Prozent. Die Lizenz CC BY 4.0 bestätigen die Metadaten der Weltbank. Die Wikipedia-Schnittstelle wurde nur von Hand abgefragt, nicht mit dem Code der App.

**GitHub Actions:** [Lauf 52377383042](https://github.com/storiovoice-art/Knowledge/actions/runs/52377383042) vom 28.12.2026 war der erste grüne Lauf und lieferte `Wissensatlas-APK` und `Wissensatlas-Inhalte`. Zwei Läufe davor scheiterten, weil Maven Central die GitHub-Rechner drosselte (HTTP 429). Seitdem lädt der Build zuerst über Googles Spiegel, und die Tests brauchen kein Netz mehr.

**Echtes Gerät:** noch nicht getestet. Offen sind Installation, Bedienung, TalkBack, Hintergrundabruf und Dateiauswahl.

## Quellenprüfung

Alle Vergleiche sind KI-gestützt. Kein Text wurde fachlich begutachtet.

| Startartikel | Stand |
|---|---|
| Napoleon, ambivalent, eventually, politics und policy, natürliche Selektion, Inflation, Jahreszeiten | mit allen genannten Quellen verglichen |
| Cannae, Hannibal, Zweiter Punischer Krieg, Misstrauensvotum, Vertrauensfrage, Römische Republik | nur teilweise, mindestens eine Quelle war nicht erreichbar |
| Karthago, Alexander, Hellenismus, Impressionismus, Monet | genannte Quellen nicht erreichbar |

- Nicht erreichbar: worldhistory.org (lehnt automatische Abrufe ab), metmuseum.org (429), gesetze-im-internet.de (Verbindung abgebrochen).
- Die Jahreszahlen zu Alexander, Cannae und Zama passen zu Kapiteln des eManuals Alte Geschichte der Universität Hamburg. Das ersetzt den Vergleich mit den genannten Quellen nicht.
- Widersprüche: Die Kinderseite N3 nennt für Waterloo den 8. Juni 1815, N2 spricht für den 18. Juni. Unser Text nennt nur das Jahr.
- OpenStax untersagt die Nutzung in KI-Angeboten ohne Genehmigung. Das Lehrbuch wurde abgerufen, dient aber nicht als Quelle.
- Die Rom-Artikel der Erweiterung stützen sich nur auf das eManual der Universität Hamburg. Eine zweite, unabhängige Quelle wäre gut.

## Offene Punkte

- Das Repository ist öffentlich. Der Auftraggeber hat dem Hochladen am 28.12.2026 zugestimmt. Umstellen geht unter Settings → General → Danger Zone → Change visibility.
- Die 11 neuen Artikel warten auf die Freigabe des Auftraggebers.
- Direkte Wikipedia-Treffer brauchen eine Kontaktangabe des Projekts (Einstellungen → Online nachschlagen). Ohne sie öffnet die App den Browser.
- Der Testschlüssel liegt nur im Zwischenspeicher von GitHub. Für den Dauereinsatz gilt `docs/release-signatur.md`.
- Das Setup-Skript der Claude-Umgebung „Wissensatlas (Knowledge)“ ist noch nicht in einer frischen Sitzung erprobt.

## Nächster Schritt

APK aus dem neuesten grünen Lauf auf dem Handy installieren, im Flugmodus öffnen und `erweiterung-1.json` einspielen.
