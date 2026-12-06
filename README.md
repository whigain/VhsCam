# VHS Cam

Android-App: VHS-Kamera → Composite/S-Video → USB-C Capture-Converter (UVC) → Handy.
Zeigt das Bild live und nimmt es als MP4 (H.264 + AAC) auf.

iOS-Variante (SwiftUI + AVFoundation, iOS 17+ mit USB-C) liegt unter [`ios/`](ios/).

## Plan / Architektur
- **UVC-Zugriff:** [jiangdongguo/AndroidUSBCamera](https://github.com/jiangdongguo/AndroidUSBCamera) `libausbc:3.2.7` via JitPack
  (libuvc/libusb, prebuilt). Camera2 geht nicht, weil die meisten Handys (auch das CMF Phone 1) keine externen Kameras über Camera2 freigeben.
- **USB-Permission:** eigene mit `FLAG_MUTABLE`, weil AUSBC 3.2.7 IMMUTABLE nutzt und dadurch ab Android 12 kein Device zurückbekommt.
  Das Kamera-Fragment startet erst, wenn die Permission da ist.
- **targetSdk 33:** AUSBC registriert Receiver ohne `RECEIVER_EXPORTED`, ab 34 würde das crashen.
- **Aufnahme:** erst in den app-privaten Ordner, danach per MediaStore nach `Movies/VHS/` kopieren (taucht in der Galerie auf).
- **Ton:** AUSBC nimmt `AudioSource.MIC`. Android leitet das auf das USB-Mikro des Converters um, wenn der eins hat (UAC).
- **Auflösung:** Start mit 640x480. Wenn der Converter das nicht kann, Fallback auf 720x576 (PAL), 720x480 oder die erste verfügbare. Über den Button „Auflösung“ wählbar.

## Build
```
JAVA_HOME=C:/Users/benja/Android/jdk/jdk-17.0.21.1+2
gradlew.bat assembleDebug
```
APK: `app/build/outputs/apk/debug/app-debug.apk` (Kopie: `VhsCam.apk`)

## Benutzung
1. APK installieren, App öffnen, Kamera- und Mikro-Zugriff erlauben.
2. Converter einstecken → USB-Zugriff erlauben (oder „Immer mit VHS Cam öffnen“).
3. Roter Knopf = Aufnahme starten/stoppen. „Videos“ öffnet die Galerie.

## Test am Laptop (Emulator)
```
sdk/emulator/emulator.exe -avd vhstest -gpu host        # Android 14 x86_64, ARM-Libs laufen über Übersetzung
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n de.benni.vhscam/.MainActivity --ez forceCam true     # Kamera-Stack ohne Gerät starten
adb shell am start -n de.benni.vhscam/.MainActivity --ez testPublish true  # Speichern nach Movies/VHS testen
```
Die Debug-Extras wirken nur in debuggable Builds.

Ergebnis (Android 14 Emulator):
- Berechtigungsdialoge, UI, Buttons ohne Quelle, Galerie-Button, Home/Back: ok, kein Crash
- AUSBC-Stack (CameraClient, GL-Renderer, USBMonitor) startet, native UVC-Libs laden
- Speichern in die Galerie (MediaStore → Movies/VHS): ok
- `EGL_BAD_MATCH` beim Start ist ein Emulator-Effekt (kein surfaceless EGL), auf echten GPUs nicht relevant

Was nur mit Handy + Converter testbar ist: USB-Permission, Live-Bild, Auflösungen, Aufnahme mit Ton.
