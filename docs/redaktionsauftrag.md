# Auftrag für neue Artikel

Zum Kopieren in eine Claude-Code-Sitzung mit diesem Repository. Die Themen in der ersten Zeile anpassen.

```text
Schreibe Artikel für den Wissensatlas zu: [THEMA 1], [THEMA 2], [THEMA 3].

Lies CLAUDE.md und content/schema/wissenspaket.schema.json. Nimm
content/pakete/erweiterung-1.json als Vorbild für Aufbau und Ton.

1. Suche je Artikel ein bis drei Quellen: Gesetze, Statistikämter, Parlamente,
   Universitäten, Museen, Fachpublikationen, etablierte Wörterbücher. Öffne jede
   Seite wirklich. Bei strittigen Aussagen brauche ich zwei unabhängige Quellen.
2. Schreibe frei auf Deutsch. Beginne mit der Antwort auf eine interessante
   Leitfrage in ein bis drei Sätzen. Danach 150 bis 300 Wörter Zusammenhänge,
   nur bei Bedarf eine Vertiefung. Jeder Absatz nennt seine Quellen-IDs.
3. Kennzeichne Deutungen, Schätzungen, offene Fragen und eigene Beispiele.
   Nenne Widersprüche zwischen Quellen im Text.
4. Vergleiche am Ende jeden Absatz noch einmal mit der geöffneten Quelle. Erst
   dann setzt du review und retrieved mit dem heutigen Datum.
5. Ist eine Quelle nicht erreichbar, lass den Artikel weg und nenne mir die
   Quelle. Erfinde nichts.
6. Lege ein eigenes Paket unter content/pakete/ an oder erhöhe die
   contentVersion des vorhandenen. Prüfe mit ./gradlew :tools:validateContent.
7. Zeig mir je Artikel Leitfrage, Kernaussage, Quellenlinks und deine
   Unsicherheiten. Veröffentliche nichts. Ich gebe die Texte frei.
```

Nach deiner Freigabe geht es mit dem [Artikelkanal](artikelkanal.md) oder dem Import als Datei weiter.
