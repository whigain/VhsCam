import AVFoundation
import Photos

/// Steuert die AVFoundation-Session für eine externe USB-C-Kamera (UVC) ab iOS 17
/// und die Aufnahme als .mov, die danach in die Fotos-App ("VHS"-Album) geht.
@MainActor
final class CameraController: NSObject, ObservableObject {

    let session = AVCaptureSession()

    @Published var hasCamera = false
    @Published var isRecording = false
    @Published var status = "Converter einstecken…"
    @Published var formats: [AVCaptureDevice.Format] = []
    @Published var formatIndex = 0

    private let movieOutput = AVCaptureMovieFileOutput()
    private let queue = DispatchQueue(label: "de.benni.vhscam.session")
    private var device: AVCaptureDevice?

    override init() {
        super.init()
        let nc = NotificationCenter.default
        nc.addObserver(self, selector: #selector(devicesChanged),
                       name: .AVCaptureDeviceWasConnected, object: nil)
        nc.addObserver(self, selector: #selector(devicesChanged),
                       name: .AVCaptureDeviceWasDisconnected, object: nil)
    }

    // MARK: - Start / Permissions

    func start() {
        requestPermissions { [weak self] ok in
            guard let self else { return }
            guard ok else { self.status = "Kamera/Mikro nicht erlaubt"; return }
            self.queue.async { self.configure() }
        }
    }

    private func requestPermissions(_ done: @escaping (Bool) -> Void) {
        AVCaptureDevice.requestAccess(for: .video) { cam in
            AVCaptureDevice.requestAccess(for: .audio) { _ in
                // Mikro ist optional – ohne Ton trotzdem Bild zeigen.
                DispatchQueue.main.async { done(cam) }
            }
        }
    }

    @objc private func devicesChanged() {
        queue.async { self.configure() }
    }

    // MARK: - Session

    private func externalCamera() -> AVCaptureDevice? {
        if #available(iOS 17.0, *) {
            let ds = AVCaptureDevice.DiscoverySession(
                deviceTypes: [.external],
                mediaType: .video,
                position: .unspecified)
            return ds.devices.first
        }
        return nil
    }

    private func configure() {
        session.beginConfiguration()
        session.inputs.forEach { session.removeInput($0) }

        guard let cam = externalCamera() else {
            session.commitConfiguration()
            if session.isRunning { session.stopRunning() }
            Task { @MainActor in
                self.hasCamera = false
                self.formats = []
                self.status = "Kein USB-Gerät gefunden"
            }
            return
        }
        device = cam

        do {
            let videoIn = try AVCaptureDeviceInput(device: cam)
            if session.canAddInput(videoIn) { session.addInput(videoIn) }
        } catch {
            session.commitConfiguration()
            Task { @MainActor in self.status = "Kamera-Fehler: \(error.localizedDescription)" }
            return
        }

        // Ton: bevorzugt das USB-Mikro des Converters (UAC), sonst Standard.
        if let mic = AVCaptureDevice.default(for: .audio),
           let audioIn = try? AVCaptureDeviceInput(device: mic),
           session.canAddInput(audioIn) {
            session.addInput(audioIn)
        }

        if !session.outputs.contains(movieOutput), session.canAddOutput(movieOutput) {
            session.addOutput(movieOutput)
        }

        session.commitConfiguration()
        if !session.isRunning { session.startRunning() }

        let fmts = cam.formats
        let active = cam.activeFormat
        Task { @MainActor in
            self.hasCamera = true
            self.formats = fmts
            self.formatIndex = fmts.firstIndex(of: active) ?? 0
            self.status = "Live"
        }
    }

    // MARK: - Auflösung durchschalten

    func cycleFormat() {
        guard let cam = device, !formats.isEmpty else { return }
        let next = (formatIndex + 1) % formats.count
        queue.async {
            do {
                try cam.lockForConfiguration()
                cam.activeFormat = self.formats[next]
                cam.unlockForConfiguration()
                Task { @MainActor in self.formatIndex = next }
            } catch {
                Task { @MainActor in self.status = "Auflösung sperrt: \(error.localizedDescription)" }
            }
        }
    }

    var formatLabel: String {
        guard formats.indices.contains(formatIndex) else { return "—" }
        let d = CMVideoFormatDescriptionGetDimensions(formats[formatIndex].formatDescription)
        return "\(d.width)x\(d.height)"
    }

    // MARK: - Aufnahme

    func toggleRecord() {
        guard hasCamera else { return }
        if movieOutput.isRecording {
            movieOutput.stopRecording()
        } else {
            let url = FileManager.default.temporaryDirectory
                .appendingPathComponent("vhs-\(Int(Date().timeIntervalSince1970)).mov")
            movieOutput.startRecording(to: url, recordingDelegate: self)
        }
    }

    private func saveToPhotos(_ url: URL) {
        PHPhotoLibrary.requestAuthorization(for: .addOnly) { st in
            guard st == .authorized || st == .limited else {
                Task { @MainActor in self.status = "Fotos-Zugriff fehlt" }
                return
            }
            PHPhotoLibrary.shared().performChanges({
                let req = PHAssetCreationRequest.forAsset()
                req.addResource(with: .video, fileURL: url, options: nil)
                let album = Self.albumChangeRequest(named: "VHS")
                if let album, let ph = req.placeholderForCreatedAsset {
                    album.addAssets([ph] as NSArray)
                }
            }, completionHandler: { ok, err in
                try? FileManager.default.removeItem(at: url)
                Task { @MainActor in
                    self.status = ok ? "Gespeichert in Fotos/VHS" : "Speichern fehlgeschlagen: \(err?.localizedDescription ?? "")"
                }
            })
        }
    }

    /// Album "VHS" holen oder anlegen (im performChanges-Block aufgerufen).
    private static func albumChangeRequest(named name: String) -> PHAssetCollectionChangeRequest? {
        let opts = PHFetchOptions()
        opts.predicate = NSPredicate(format: "title = %@", name)
        let existing = PHAssetCollection.fetchAssetCollections(with: .album, subtype: .any, options: opts)
        if let album = existing.firstObject {
            return PHAssetCollectionChangeRequest(for: album)
        }
        return PHAssetCollectionChangeRequest.creationRequestForAssetCollection(withTitle: name)
    }
}

extension CameraController: AVCaptureFileOutputRecordingDelegate {
    nonisolated func fileOutput(_ output: AVCaptureFileOutput,
                                didStartRecordingTo fileURL: URL,
                                from connections: [AVCaptureConnection]) {
        Task { @MainActor in self.isRecording = true; self.status = "Aufnahme läuft" }
    }

    nonisolated func fileOutput(_ output: AVCaptureFileOutput,
                                didFinishRecordingTo outputFileURL: URL,
                                from connections: [AVCaptureConnection],
                                error: Error?) {
        Task { @MainActor in
            self.isRecording = false
            self.saveToPhotos(outputFileURL)
        }
    }
}
