# Signatur für den dauerhaften Einsatz

Die Test-APK ist mit einem Testschlüssel signiert. GitHub bewahrt ihn nur im Zwischenspeicher auf. Verfällt der Speicher, passt die nächste APK nicht mehr über die alte. Zum Ausprobieren genügt das. Vor dem dauerhaften Einsatz braucht die App einen eigenen Schlüssel.

## Drei Regeln

1. **Ein Schlüssel für immer.** Nur APKs mit demselben Schlüssel lassen sich übereinander installieren. Geht er verloren, hilft nur eine Neuinstallation.
2. **Gleiche App-ID.** `de.wissensatlas.app` bleibt unverändert.
3. **Geheim halten.** Schlüsseldatei und Passwörter gehören nicht in Git, nicht in einen Chat und nicht in ein Artefakt.

## Ablauf

1. Den Schlüssel auf einem eigenen, vertrauenswürdigen Gerät erzeugen. Auf einem Computer mit Java:

   ```bash
   keytool -genkeypair -keystore wissensatlas.jks -alias wissensatlas -keyalg RSA -keysize 4096 -validity 10000
   ```

2. Die Datei an zwei getrennten Orten verschlüsselt sichern, die Passwörter in einem Passwortmanager.
3. Datei (als Base64-Text) und Passwörter im Repository unter **Settings → Secrets and variables → Actions** eintragen, von dir selbst im Browser.
4. Danach eine Claude-Code-Sitzung beauftragen, einen getrennten, nur von Hand startbaren Release-Workflow zu ergänzen. Er liest die Secrets, prüft die Signatur mit `apksigner` und löscht die Schlüsseldatei am Ende des Laufs.

## Wechsel von der Testversion

Die Signatur ist eine andere. Deshalb zuerst in der App **Einstellungen → Persönliche Daten → Sichern**, dann die Testversion selbst deinstallieren, die neue Version installieren und **Sicherung einlesen**.
