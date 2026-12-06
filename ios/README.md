# VHS Cam – iOS

iOS-Variante der App. Gleiches Prinzip wie Android: externe Kamera über den
USB-C-Capture-Converter (UVC), Live-Bild, Aufnahme mit Ton, Speichern in die
Fotos-App (Album „VHS").

## Technik
- **SwiftUI + AVFoundation.** Externe USB-Kamera über `AVCaptureDevice.DeviceType.external`.
  Das gibt es erst ab **iOS 17** und nur auf Geräten mit USB-C
  (iPad mit USB-C, iPhone 15 und neuer). Über Lightning gibt iOS keine UVC-Kamera frei.
- **Ton:** Standard-Audioeingang. Hat der Converter ein USB-Mikro (UAC), nimmt iOS das.
- **Aufnahme:** `AVCaptureMovieFileOutput` → temporäre `.mov` → per `PHPhotoLibrary`
  ins Album „VHS" der Fotos-App.
- **Querformat**, Record-Button, Auflösungs-Button (schaltet `activeFormat` durch),
  „Videos"-Button öffnet die Fotos-App.

## Bauen (nur am Mac mit Xcode)
Es gibt keine fertige `.ipa` – ein iOS-Build muss auf macOS mit Xcode signiert werden.
Das Projekt kommt als Quellcode + [XcodeGen](https://github.com/yonaskolb/XcodeGen)-Spec,
damit kein großer `.xcodeproj` im Repo liegt.

```sh
brew install xcodegen
cd ios
xcodegen generate          # erzeugt VhsCam.xcodeproj aus project.yml
open VhsCam.xcodeproj
```
In Xcode unter *Signing & Capabilities* das eigene Team wählen, iPhone/iPad
(USB-C, iOS 17+) anstecken und auf das Gerät bauen.

## Dateien
- `project.yml` – XcodeGen-Spec (Bundle-ID `de.benni.vhscam`, Version 1.000)
- `VhsCam/VhsCamApp.swift` – App-Einstieg
- `VhsCam/ContentView.swift` – UI
- `VhsCam/CameraController.swift` – Session, Geräteerkennung, Aufnahme, Speichern
- `VhsCam/CameraPreview.swift` – Live-Preview-Layer

## Noch nicht getestet
Gebaut mit Hilfe von Claude (Hermes Agent) auf einem Windows-Rechner, daher **nicht
kompiliert und nicht auf einem Gerät getestet**. Der USB-C-/UVC-Teil lässt sich nur
mit echtem iPhone/iPad + Converter prüfen.
