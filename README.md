# ws2 – Windshield Protector

## Deutsch

**Windshield Protector** ist eine Android-App, die Nutzerinnen und Nutzer vor nächtlichem Frost und Reif auf der Windschutzscheibe warnen soll. Die App kombiniert den aktuellen Standort mit stündlichen Wetterdaten von Open-Meteo und schätzt daraus die Scheibentemperatur für das anstehende Nachtfenster.

### Nutzen

- Erkennt mögliche Frost- oder Reifbildung auf Basis von Lufttemperatur, Taupunkt, Luftfeuchtigkeit und Boden-/Scheibentemperatur.
- Prüft die Wetterlage live oder automatisch jeden Abend zur einstellbaren Warnzeit.
- Berücksichtigt GPS-Standort oder einen gespeicherten Standort für zuhause.
- Unterstützt getrennte Abfahrtszeiten für Werktage und Wochenenden.
- Stellt Warnungen vor hoher Frostgefahr oder leichter Reifbildung als Android-Benachrichtigung bereit.
- Ermöglicht in der Benachrichtigung, die Nacht als „abgedeckt“ zu markieren oder die Erinnerung um 30 Minuten zu verschieben.

Die App ist besonders praktisch für Autofahrende, die ihre Scheibe abends abdecken oder morgens nicht erst bei vereistem Glas mit zusätzlicher Vorbereitungszeit rechnen möchten.

### Aufbau

Die Anwendung besteht aus einer nativen Android-Hülle mit einer mobilen Web-Oberfläche:

```text
ws2/
├── app/
│   ├── build.gradle.kts
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── assets/
│       │   └── index.html       # Benutzeroberfläche und Wetter-/Risikologik
│       ├── java/de/windshield/protector/
│       │   ├── MainActivity.kt  # WebView, Berechtigungen und Android-Bridge
│       │   ├── FrostCheckWorker.kt
│       │   │                    # Wetterabruf, nächtliche Prüfung und Benachrichtigungen
│       │   └── NotificationActionReceiver.kt
│       │                        # Aktionen „Abgedeckt“ und „In 30 Min. erinnern“
│       └── res/drawable/
│           └── ic_shield.xml    # App-/Benachrichtigungssymbol
├── build.gradle.kts             # Zentrale Gradle-/Plugin-Konfiguration
├── settings.gradle.kts          # Projekt- und Moduldefinition
└── .github/workflows/build-apk.yml
                                # GitHub-Workflow zum Erstellen einer Debug-APK
```

- **Android/WebView:** `MainActivity` lädt die Oberfläche aus `app/src/main/assets/index.html`.
- **Datenabruf:** Open-Meteo liefert stündliche Wettervorhersagen; optional können Städte über den Open-Meteo-Geocoding-Dienst gesucht werden.
- **Hintergrundprüfung:** Android WorkManager plant die nächtliche Prüfung und verarbeitet Erinnerungsaktionen.
- **Lokale Einstellungen:** Einstellungen und Laufzeitstatus werden lokal über Android SharedPreferences gespeichert.

### Voraussetzungen und Build

- Android-Gerät oder Android-Emulator ab API 26
- JDK 17
- Internetzugang für Wetter- und Geocoding-Daten
- Standort- und optional Benachrichtigungsberechtigung

Zum Erstellen einer Debug-APK:

```bash
gradle assembleDebug
```

Die APK wird nach `app/build/outputs/apk/debug/app-debug.apk` geschrieben.

---

## English

**Windshield Protector** is an Android app that warns users about nighttime frost and ice on their windshields. It combines the current location with hourly weather data from Open-Meteo to estimate the windshield temperature during the relevant night window.

### Benefits

- Detects possible frost or ice formation using air temperature, dew point, humidity, and soil/windshield temperature.
- Runs weather checks immediately or automatically every evening at a configurable warning time.
- Supports both the GPS location and a saved home location.
- Accounts for separate weekday and weekend departure times.
- Displays warnings for high frost risk or light ice formation as Android notifications.
- Allows notification actions to mark the windshield as covered or snooze the reminder for 30 minutes.

The app is especially useful for drivers who cover their windshield in the evening or want advance notice before their first drive in the morning.

### Architecture

The app uses a native Android shell with a mobile web interface:

```text
ws2/
├── app/
│   ├── build.gradle.kts
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── assets/
│       │   └── index.html       # UI and weather/risk logic
│       ├── java/de/windshield/protector/
│       │   ├── MainActivity.kt  # WebView, permissions, and Android bridge
│       │   ├── FrostCheckWorker.kt
│       │   │                    # Weather retrieval, night checks, and notifications
│       │   └── NotificationActionReceiver.kt
│       │                        # Covered and 30-minute snooze actions
│       └── res/drawable/
│           └── ic_shield.xml    # App and notification icon
├── build.gradle.kts             # Central Gradle/plugin configuration
├── settings.gradle.kts          # Project and module definition
└── .github/workflows/build-apk.yml
                                # GitHub workflow that builds a debug APK
```

- **Android/WebView:** `MainActivity` loads the interface from `app/src/main/assets/index.html`.
- **Data retrieval:** Open-Meteo provides hourly weather forecasts; cities can optionally be found through the Open-Meteo geocoding service.
- **Background checks:** Android WorkManager schedules nightly checks and handles reminder actions.
- **Local settings:** Preferences and runtime state are stored locally with Android SharedPreferences.

### Requirements and Build

- Android device or emulator running API 26 or newer
- JDK 17
- Internet access for weather and geocoding data
- Location permission and, optionally, notification permission

Build the debug APK with:

```bash
gradle assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.
