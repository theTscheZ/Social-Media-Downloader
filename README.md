# Media Downloader für Android

Native Android-App für öffentlich abrufbare Medien und direkte HTTPS-Dateien,
die du herunterladen darfst. Keine Cloud, kein Konto für die App.

1. Beitragslink einfügen oder über „Teilen“ an Media Downloader senden.
2. **Medien suchen**, die Vorschauen antippen und die gewünschten Elemente auswählen.
   Falls die Quelle kein Vorschaubild liefert, erscheint ein Platzhalter.
3. **Original / Video** oder **Nur Audio** wählen. Bilder und GIFs werden
   im Audiomodus als fehlgeschlagen angezeigt, nicht als leere Dateien gespeichert.
4. Das Verlaufsraster zeigt eine Kachel pro Beitrag. Tippe auf die Kachel, um
   einzelne Dateien zu öffnen, zu pausieren, fortzusetzen oder zu entfernen.
   Fertige Dateien liegen unter **Downloads / Media Downloader**.
   Entfernen aus dem Verlauf löscht die fertige Datei nicht.
   „Verlauf pausieren“ lässt neue Downloads weiterlaufen, ohne sie im Verlauf
   zu speichern. Bestehende Einträge bleiben unverändert. Downloads ohne
   Verlauf können nach einem erzwungenen App-Stopp nicht fortgesetzt werden.

Das automatische Einfügen ist standardmäßig aus und liest die Zwischenablage
nur bei aktivem App-Fenster. Beim Zurückkehren in die App oder zum Tab
„Neuer Download“ wird ein neu kopierter gültiger Link eingefügt. Dieselbe
Zwischenablage überschreibt keine manuell geänderte Eingabe. Suche und
Downloads laufen als Vordergrunddienste weiter, auch wenn der Nutzer
zwischen Apps wechselt; Android kann Prozesse bei erzwungenem Stopp beenden.
Audio wird in seinem verfügbaren Format gespeichert,
Videos bevorzugen die beste auf der Quelle abrufbare Kombination aus Bild und Ton.
Direkte Bilder und GIFs werden nicht neu komprimiert. Bei pausierten Transfers
werden Teildateien behalten; eine Quelle ohne Bereichsunterstützung kann von vorn starten.

## Was die Plattformen liefern

- Auf Geräten mit 16-KiB-Speicherseiten wird FFmpeg nicht verwendet: dort bleiben
  direkt gelieferte Komplettvideos und native Audiospuren verfügbar, aber kein
  Muxing separater Spuren oder Tonextraktion aus einem kombinierten Video.
- Der mitgelieferte yt-dlp-Stand löst öffentliche Video-/Audioquellen auf.
  Änderungen und Einschränkungen bei TikTok, X, YouTube und Instagram können
  einzelne Links, Auflösungen und Formate unzugänglich machen.
- Mehrere abrufbare Medieneinträge werden einzeln angeboten. Zusätzlich werden
  öffentlich zugängliche TikTok-Fotoeinträge sowie strukturierte Bilddaten
  ausgewertet. Instagram-Karussells werden aus den zum Beitrag gehörenden
  strukturierten Daten in Reihenfolge gelesen; die größte verfügbare,
  unbeschnittene Bildquelle wird bevorzugt. Vorschaubilder und erkennbare
  Teilkarussells gelten nicht als vollständiger Download.
- Scheitert die Suche nach einem Instagram-Beitrag, kann man optional die echte
  Instagram-Anmeldeseite in einem separaten App-Webfenster öffnen. Die App
  speichert keine Passwörter und liest keine Sitzungen aus Chrome. Nur für einen
  bewusst gestarteten Versuch mit Anmeldung wird die Instagram-Sitzung lokal an
  den Extraktor übergeben. Unter „Konten“ kann man sich auch vorher anmelden.
  Bei einer Login-Anforderung, fehlenden oder unvollständigen Instagram-
  Karusselldaten wird mit der vorhandenen Sitzung erneut gesucht.
  „Abmelden“ entfernt die Web-Sitzung aus der App.
  Andere Plattformen verwenden weiterhin die öffentliche Suche. Private oder
  DRM-geschützte Inhalte werden nicht als unterstützt ausgewiesen.
- Bei Auswahl auf einer Seite mit mehr als 50 Extraktor-Einträgen werden maximal
  die ersten 50 geladen. Es werden nur ausgewählte Elemente heruntergeladen.

## Build und Updates

JDK 17, Android SDK 35, Gradle 8.11.1; Android 10+, arm64-v8a.
`./gradlew testReleaseUnitTest assembleRelease` (Windows: `gradlew.bat`).
Release anschließend mit Android SDK `zipalign` und `apksigner` signieren.
Updates verwenden dieselbe App-ID `at.aaron.socialdownloader`, denselben
Release-Schlüssel und einen höheren versionCode. Keine Schlüssel oder
Zugangsdaten ins Repo legen.

Abhängigkeiten: [youtubedl-android 0.18.1](https://github.com/yausername/youtubedl-android/tree/0.18.1)
inklusive [yt-dlp 2026.12.12](https://github.com/yt-dlp/yt-dlp/releases/tag/2026.12.12),
[FFmpeg](https://ffmpeg.org/) und dem in der Bibliothek gebündelten Python,
Der Build lädt den fest gepinnten Extraktor einmalig und prüft seinen SHA-256.
sowie [jsoup](https://jsoup.org/). Die Lizenzen und Quellen der jeweiligen
Drittkomponenten gelten separat.
