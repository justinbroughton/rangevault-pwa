import Foundation
import UIKit
import Network
import MapKit
import CoreLocation
import PhotosUI
import PDFKit
import Vision
import UniformTypeIdentifiers
import AuthenticationServices
import CryptoKit
import AVFoundation
import FirebaseCore
import FirebaseAuth
import FirebaseFirestore
import GoogleSignIn
import RevenueCat
import ComposeApp

/// Concrete Swift implementation of Kotlin's [IosNativeHost] protocol.
/// Connects RangeVault's shared Compose Multiplatform UI to native iOS Firebase Auth/Firestore,
/// Google Sign-In, Sign in with Apple, PHPickerViewController, UIDocumentPickerViewController,
/// NWPathMonitor, CoreLocation, and AVAudioEngine dry-fire click detection.
final class IosNativeHostImpl: NSObject, IosNativeHost, PurchasesDelegate, PHPickerViewControllerDelegate, UIDocumentPickerDelegate, UIAdaptivePresentationControllerDelegate, ASAuthorizationControllerDelegate, ASAuthorizationControllerPresentationContextProviding {
    static let shared = IosNativeHostImpl()

    private let firestoreCacheBytes: Int64 = 100 * 1024 * 1024
    private let networkMonitor = NWPathMonitor()
    private let networkQueue = DispatchQueue(label: "com.rangevault.network")
    private let ioQueue = DispatchQueue(label: "com.rangevault.io", qos: .userInitiated)
    private let audioQueue = DispatchQueue(label: "com.rangevault.dryfire.audio", qos: .userInteractive)

    private var online: Bool = true
    private var onlineCallbacks: [(String) -> Void] = []

    private var firestoreConfigured = false
    private var authHandle: AuthStateDidChangeListenerHandle?
    private var syncMetaCallback: ((String) -> Void)?
    private var lastFromCache = false
    private var lastHasPendingWrites = false

    private var pendingPhotoCallback: ((onCaptured: (String) -> Void, onError: (String) -> Void))?
    private var pendingAmmoOcrCallback: ((onText: (String) -> Void, onError: (String) -> Void))?
    private var pendingAmmoPdfCallback: ((onText: (String) -> Void, onError: (String) -> Void))?
    private var pendingCsvCallback: ((onLoaded: (String, String) -> Void, onError: (String) -> Void))?
    private var pendingAppleNonce: String?
    private var pendingAppleCallback: ((onSuccess: () -> Void, onError: (String) -> Void))?

    private var rcConfigured = false
    private var rcLastUserId: String?
    private var rcEntitlementCallback: ((String) -> Void)?
    private var rcCachedPackages: [String: RevenueCat.Package] = [:]

    private var toneEngine: AVAudioEngine?
    private var tonePlayer: AVAudioPlayerNode?
    private var toneFormat: AVAudioFormat?
    private var toneBuffers: [String: AVAudioPCMBuffer] = [:]
    private var dryFireSessionActive = false
    private var dryFireSessionCategory: AVAudioSession.Category?
    private var micEngine: AVAudioEngine?
    private var micRunning = false
    private var micDesired = false
    private var micSensitivity: Float = 0.65
    private var micOnLevel: ((String) -> Void)?
    private var micOnSpikeJson: ((String) -> Void)?
    private var micOnError: ((String) -> Void)?
    private var micStartedAt: TimeInterval = 0
    private var micLastTriggerAt: TimeInterval = 0
    private var micLastLevelAt: TimeInterval = 0
    private var micDisplayPeak: Float = 0.0
    private var toneBlankingUntil: TimeInterval = 0
    private var micProcessor: DryFireSwiftChunkProcessor?
    private let micProcessorLock = NSLock()
    #if DEBUG
    private var debugReplayTimer: DispatchSourceTimer?
    private let debugReplayQueue = DispatchQueue(label: "com.rangevault.dryfire.debugreplay", qos: .userInitiated)
    private var debugArmedParSamples: [Float]?
    private var debugArmedParSampleRate: Double = 44100.0
    private var debugArmedParOffsetMs: Int = 150
    private var debugReplayEnabled: Bool {
        ProcessInfo.processInfo.arguments.contains("-rvDebugAudioReplay")
    }
    #endif

    /// Stateful 4th-order 6.5 kHz Butterworth HPF + deferred-tail spike detector shared by live
    /// AVAudioEngine microphone input and `#if DEBUG` Appium PCM replay.
    private final class DryFireSwiftChunkProcessor {
        let sampleRate: Double
        private let ringSize = 16384
        private var ring: [Float]
        private var ringPos: Int = 0
        private var pendingSpike = false
        private var pendingPeakPos: Int = 0
        private var pendingStartPos: Int = 0
        private var pendingPeakVal: Float = 0.0
        private var lastEmitPos: Int
        private var displayPeak: Float = 0.0
        private var lastLevelAt: TimeInterval = 0
        private let subChunkSize = 512
        private let postPeakSamplesNeeded: Int
        private let maxPendingWindowSamples: Int
        private let cooldownSamples: Int
        private let warmupSamples: Int

        private let hpfB0: Double
        private let hpfB1: Double
        private let hpfB2: Double
        private let hpfA1: Double
        private let hpfA2: Double
        private var hpf1X1 = 0.0
        private var hpf1X2 = 0.0
        private var hpf1Y1 = 0.0
        private var hpf1Y2 = 0.0
        private var hpf2X1 = 0.0
        private var hpf2X2 = 0.0
        private var hpf2Y1 = 0.0
        private var hpf2Y2 = 0.0

        private let onLevel: (String) -> Void
        private let onSpikeJson: (String) -> Void

        init(sampleRate: Double, skipWarmup: Bool = false, onLevel: @escaping (String) -> Void, onSpikeJson: @escaping (String) -> Void) {
            self.sampleRate = sampleRate
            self.ring = [Float](repeating: 0.0, count: ringSize)
            self.lastEmitPos = -Int(sampleRate)
            self.postPeakSamplesNeeded = Int(sampleRate * 0.032)
            self.maxPendingWindowSamples = Int(sampleRate * 0.070)
            self.cooldownSamples = Int(sampleRate * 0.140)
            self.warmupSamples = skipWarmup ? 0 : Int(sampleRate * 0.200)
            self.onLevel = onLevel
            self.onSpikeJson = onSpikeJson

            let hpfFc = 6500.0
            let hpfQ = 0.70710678
            let hpfW0 = 2.0 * Double.pi * hpfFc / sampleRate
            let hpfCosW = cos(hpfW0)
            let hpfAlpha = sin(hpfW0) / (2.0 * hpfQ)
            let hpfA0 = 1.0 + hpfAlpha
            self.hpfB0 = ((1.0 + hpfCosW) / 2.0) / hpfA0
            self.hpfB1 = -(1.0 + hpfCosW) / hpfA0
            self.hpfB2 = ((1.0 + hpfCosW) / 2.0) / hpfA0
            self.hpfA1 = (-2.0 * hpfCosW) / hpfA0
            self.hpfA2 = (1.0 - hpfAlpha) / hpfA0
        }

        func processSamples(_ ch: UnsafePointer<Float>, count n: Int, now: TimeInterval, blankingUntil: TimeInterval) {
            if n <= 0 { return }
            if now < blankingUntil {
                // Keep HPF state continuous across tone blanking so there is no filter pop when resuming
                let blankStart = ringPos
                for i in 0..<n {
                    let s = Double(ch[i])
                    let stage1 = hpfB0 * s + hpfB1 * hpf1X1 + hpfB2 * hpf1X2 - hpfA1 * hpf1Y1 - hpfA2 * hpf1Y2
                    hpf1X2 = hpf1X1
                    hpf1X1 = s
                    hpf1Y2 = hpf1Y1
                    hpf1Y1 = stage1
                    let hpDouble = hpfB0 * stage1 + hpfB1 * hpf2X1 + hpfB2 * hpf2X2 - hpfA1 * hpf2Y1 - hpfA2 * hpf2Y2
                    hpf2X2 = hpf2X1
                    hpf2X1 = stage1
                    hpf2Y2 = hpf2Y1
                    hpf2Y1 = hpDouble
                    ring[(blankStart + i) % ringSize] = Float(hpDouble)
                }
                ringPos += n
                pendingSpike = false
                return
            }

            var maxBufferPeak: Float = 0
            var offset = 0
            while offset < n {
                let subLen = min(subChunkSize, n - offset)
                let subStartPos = ringPos
                var subPeak: Float = 0
                var subPeakRel = 0
                var subSumSq = 0.0
                for i in 0..<subLen {
                    let s = Double(ch[offset + i])
                    let stage1 = hpfB0 * s + hpfB1 * hpf1X1 + hpfB2 * hpf1X2 - hpfA1 * hpf1Y1 - hpfA2 * hpf1Y2
                    hpf1X2 = hpf1X1
                    hpf1X1 = s
                    hpf1Y2 = hpf1Y1
                    hpf1Y1 = stage1
                    let hpDouble = hpfB0 * stage1 + hpfB1 * hpf2X1 + hpfB2 * hpf2X2 - hpfA1 * hpf2Y1 - hpfA2 * hpf2Y2
                    hpf2X2 = hpf2X1
                    hpf2X1 = stage1
                    hpf2Y2 = hpf2Y1
                    hpf2Y1 = hpDouble
                    let hp = Float(hpDouble)
                    ring[(subStartPos + i) % ringSize] = hp
                    let a = abs(hp)
                    if a > subPeak {
                        subPeak = a
                        subPeakRel = i
                    }
                    subSumSq += hpDouble * hpDouble
                }
                ringPos += subLen
                offset += subLen

                if subPeak > maxBufferPeak {
                    maxBufferPeak = subPeak
                }
                let subRms = max(1e-5, Float(sqrt(subSumSq / Double(subLen))))
                let subCrest = subPeak / subRms

                if pendingSpike {
                    if subPeak > pendingPeakVal && (subStartPos - pendingStartPos) < maxPendingWindowSamples {
                        pendingPeakVal = subPeak
                        pendingPeakPos = subStartPos + subPeakRel
                    }
                    if (ringPos - pendingPeakPos) >= postPeakSamplesNeeded {
                        pendingSpike = false
                        lastEmitPos = ringPos
                        let available = min(ringSize, ringPos)
                        let linearStart = ringPos - available
                        var linear = [Float](repeating: 0.0, count: available)
                        for i in 0..<available {
                            linear[i] = ring[(linearStart + i) % ringSize]
                        }
                        let localPeakIdx = max(0, min(available - 1, pendingPeakPos - linearStart))
                        if let payload = IosNativeHostImpl.extractAcousticSpikeJson(
                            samples: linear,
                            sampleRate: sampleRate,
                            peakIndex: localPeakIdx
                        ) {
                            onSpikeJson(payload)
                        }
                    }
                } else if subLen >= 128 &&
                    ringPos > warmupSamples &&
                    (ringPos - lastEmitPos) >= cooldownSamples &&
                    subPeak >= 0.006 &&
                    subCrest >= 2.5 {
                    pendingSpike = true
                    pendingPeakVal = subPeak
                    pendingPeakPos = subStartPos + subPeakRel
                    pendingStartPos = subStartPos
                }
            }

            let rawLvl = max(0.0, min(1.0, maxBufferPeak / 0.28))
            displayPeak = rawLvl >= displayPeak ? rawLvl : max(rawLvl, displayPeak * 0.88)

            if (now - lastLevelAt) >= 0.04 {
                lastLevelAt = now
                onLevel(String(format: "%.3f", displayPeak))
            }
        }
    }

    private var pendingOpenSessionId: String?
    private var pendingOpenSessionListener: ((String) -> Void)?

    private override init() {
        super.init()
        networkMonitor.pathUpdateHandler = { [weak self] path in
            guard let self else { return }
            let isConnected = (path.status == .satisfied)
            self.online = isConnected
            let flag = isConnected ? "true" : "false"
            DispatchQueue.main.async {
                self.onlineCallbacks.forEach { $0(flag) }
            }
        }
        networkMonitor.start(queue: networkQueue)
        #if DEBUG
        if debugReplayEnabled {
            startDebugAudioReplayWatcher()
        }
        #endif
    }

    // MARK: - Firebase Configuration & Connectivity

    func isFirebaseConfigured() -> Bool {
        return FirebaseApp.app() != nil
    }

    func isOnline() -> Bool {
        return online
    }

    func observeOnlineStatus(callback: @escaping (String) -> Void) {
        DispatchQueue.main.async {
            self.onlineCallbacks.append(callback)
            callback(self.online ? "true" : "false")
        }
    }

    // MARK: - File Export & CSV Picker

    func exportTextFile(filename: String, mimeType: String, content: String) {
        DispatchQueue.main.async {
            let safeName = filename.isEmpty ? "rangevault-export.csv" : filename
            let tempUrl = FileManager.default.temporaryDirectory.appendingPathComponent(safeName)
            do {
                try content.write(to: tempUrl, atomically: true, encoding: .utf8)
                guard let presenter = Self.topViewController() else { return }
                let sheet = UIActivityViewController(activityItems: [tempUrl], applicationActivities: nil)
                if let popover = sheet.popoverPresentationController {
                    popover.sourceView = presenter.view
                    popover.sourceRect = CGRect(x: presenter.view.bounds.midX, y: presenter.view.bounds.midY, width: 1, height: 1)
                }
                presenter.present(sheet, animated: true)
            } catch {
                // Ignore transient write errors
            }
        }
    }

    func pickCsvDocument(onLoaded: @escaping (String, String) -> Void, onError: @escaping (String) -> Void) {
        DispatchQueue.main.async {
            guard let presenter = Self.topViewController() else {
                onError("File picker is unavailable.")
                return
            }
            self.pendingCsvCallback = (onLoaded, onError)
            let types: [UTType] = [.commaSeparatedText, .plainText, .data]
            let picker = UIDocumentPickerViewController(forOpeningContentTypes: types, asCopy: true)
            picker.delegate = self
            picker.presentationController?.delegate = self
            picker.allowsMultipleSelection = false
            presenter.present(picker, animated: true)
        }
    }

    func importAmmoPdf(onText: @escaping (String) -> Void, onError: @escaping (String) -> Void) {
        DispatchQueue.main.async {
            guard let presenter = Self.topViewController() else {
                onError("iOS Document Picker is unavailable.")
                return
            }
            self.pendingCsvCallback = nil
            self.pendingAmmoPdfCallback = (onText, onError)
            let picker = UIDocumentPickerViewController(forOpeningContentTypes: [.pdf], asCopy: true)
            picker.delegate = self
            picker.presentationController?.delegate = self
            picker.allowsMultipleSelection = false
            presenter.present(picker, animated: true)
        }
    }

    func documentPicker(_ controller: UIDocumentPickerViewController, didPickDocumentsAt urls: [URL]) {
        if let pdfCb = pendingAmmoPdfCallback {
            pendingAmmoPdfCallback = nil
            guard let url = urls.first else {
                DispatchQueue.main.async { pdfCb.onError("") }
                return
            }
            ioQueue.async {
                let accessed = url.startAccessingSecurityScopedResource()
                defer { if accessed { url.stopAccessingSecurityScopedResource() } }
                guard let doc = PDFDocument(url: url), doc.pageCount > 0 else {
                    DispatchQueue.main.async { pdfCb.onError("Could not read PDF file.") }
                    return
                }
                let maxPages = min(doc.pageCount, 5)
                var pageTexts: [String] = []
                for idx in 0..<maxPages {
                    guard let page = doc.page(at: idx) else { continue }
                    let nativeText = page.string?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
                    if !nativeText.isEmpty {
                        pageTexts.append(nativeText)
                        continue
                    }
                    // Fallback for scanned image-only PDFs: render page and run Apple Vision OCR
                    let bounds = page.bounds(for: .mediaBox)
                    let scale: CGFloat = min(2200.0 / max(bounds.width, bounds.height, 1.0), 3.0)
                    let targetSize = CGSize(width: max(bounds.width * scale, 1), height: max(bounds.height * scale, 1))
                    let img = page.thumbnail(of: targetSize, for: .mediaBox)
                    if let cgImage = img.cgImage, let ocrText = Self.runVisionOcrSync(cgImage: cgImage), !ocrText.isEmpty {
                        pageTexts.append(ocrText)
                    }
                }
                let combined = pageTexts.joined(separator: "\n").trimmingCharacters(in: .whitespacesAndNewlines)
                DispatchQueue.main.async {
                    if !combined.isEmpty {
                        pdfCb.onText(combined)
                    } else {
                        pdfCb.onError("No readable text found in PDF.")
                    }
                }
            }
            return
        }

        let cb = pendingCsvCallback
        pendingCsvCallback = nil
        guard let url = urls.first, let cb else { return }

        ioQueue.async {
            let accessed = url.startAccessingSecurityScopedResource()
            defer { if accessed { url.stopAccessingSecurityScopedResource() } }
            do {
                let text = try String(contentsOf: url, encoding: .utf8)
                let filename = url.lastPathComponent.isEmpty ? "import.csv" : url.lastPathComponent
                DispatchQueue.main.async { cb.onLoaded(filename, text) }
            } catch {
                DispatchQueue.main.async { cb.onError("Could not read selected CSV file: \(error.localizedDescription)") }
            }
        }
    }

    func documentPickerWasCancelled(_ controller: UIDocumentPickerViewController) {
        if let pdfCb = pendingAmmoPdfCallback {
            pendingAmmoPdfCallback = nil
            DispatchQueue.main.async { pdfCb.onError("") }
        }
        pendingCsvCallback = nil
    }

    /// Fires when the user swipe-dismisses a PHPickerViewController or UIDocumentPickerViewController
    /// sheet on iOS 13+, where delegate cancel callbacks are not always invoked.
    func presentationControllerDidDismiss(_ presentationController: UIPresentationController) {
        if let ocrCb = pendingAmmoOcrCallback {
            pendingAmmoOcrCallback = nil
            DispatchQueue.main.async { ocrCb.onError("") }
        }
        if let pdfCb = pendingAmmoPdfCallback {
            pendingAmmoPdfCallback = nil
            DispatchQueue.main.async { pdfCb.onError("") }
        }
        pendingPhotoCallback = nil
        pendingCsvCallback = nil
    }

    private static func runVisionOcrSync(cgImage: CGImage) -> String? {
        let sem = DispatchSemaphore(value: 0)
        var resultText: String? = nil
        let req = VNRecognizeTextRequest { request, _ in
            defer { sem.signal() }
            let observations = (request.results as? [VNRecognizedTextObservation]) ?? []
            struct OcrBox { let text: String; let left: CGFloat; let midY: CGFloat; let height: CGFloat }
            let boxes: [OcrBox] = observations.compactMap { obs in
                guard let txt = obs.topCandidates(1).first?.string.trimmingCharacters(in: .whitespacesAndNewlines), !txt.isEmpty else { return nil }
                let b = obs.boundingBox
                return OcrBox(text: txt, left: b.origin.x, midY: 1.0 - (b.origin.y + b.size.height * 0.5), height: max(b.size.height, 0.005))
            }.sorted { $0.midY < $1.midY }
            let medianH = boxes.isEmpty ? 0.02 : boxes.map { $0.height }.sorted()[boxes.count / 2]
            let rowTol = max(medianH * 0.55, 0.012)
            var rows: [[OcrBox]] = []
            for box in boxes {
                if let last = rows.last {
                    let anchorY = last.map { $0.midY }.reduce(0, +) / CGFloat(last.count)
                    if abs(box.midY - anchorY) <= rowTol {
                        rows[rows.count - 1].append(box)
                        continue
                    }
                }
                rows.append([box])
            }
            let lines = rows.map { row in row.sorted { $0.left < $1.left }.map { $0.text }.joined(separator: "  ") }
            resultText = lines.joined(separator: "\n").trimmingCharacters(in: .whitespacesAndNewlines)
        }
        req.recognitionLevel = .accurate
        req.usesLanguageCorrection = true
        let handler = VNImageRequestHandler(cgImage: cgImage, options: [:])
        if (try? handler.perform([req])) != nil {
            sem.wait()
        }
        return resultText
    }

    // MARK: - Native iOS Photo Picker & Clipboard

    func pickTargetPhoto(onCapturedJson: @escaping (String) -> Void, onError: @escaping (String) -> Void) {
        DispatchQueue.main.async {
            guard let presenter = Self.topViewController() else {
                onError("iOS Photo Picker is unavailable.")
                return
            }
            self.pendingAmmoOcrCallback = nil
            self.pendingPhotoCallback = (onCapturedJson, onError)
            var config = PHPickerConfiguration(photoLibrary: .shared())
            config.filter = .images
            config.selectionLimit = 1
            let picker = PHPickerViewController(configuration: config)
            picker.delegate = self
            picker.presentationController?.delegate = self
            presenter.present(picker, animated: true)
        }
    }

    func scanAmmoBoxImage(onText: @escaping (String) -> Void, onError: @escaping (String) -> Void) {
        DispatchQueue.main.async {
            guard let presenter = Self.topViewController() else {
                onError("iOS Photo Picker is unavailable.")
                return
            }
            self.pendingPhotoCallback = nil
            self.pendingAmmoOcrCallback = (onText, onError)
            var config = PHPickerConfiguration(photoLibrary: .shared())
            config.filter = .images
            config.selectionLimit = 1
            let picker = PHPickerViewController(configuration: config)
            picker.delegate = self
            picker.presentationController?.delegate = self
            presenter.present(picker, animated: true)
        }
    }

    func picker(_ picker: PHPickerViewController, didFinishPicking results: [PHPickerResult]) {
        picker.dismiss(animated: true)
        let photoCb = pendingPhotoCallback
        pendingPhotoCallback = nil
        let ocrCb = pendingAmmoOcrCallback
        pendingAmmoOcrCallback = nil

        guard let provider = results.first?.itemProvider else {
            DispatchQueue.main.async { ocrCb?.onError("") }
            return
        }
        guard provider.canLoadObject(ofClass: UIImage.self) else {
            photoCb?.onError("Selected item is not a supported image.")
            ocrCb?.onError("Selected item is not a supported image.")
            return
        }
        provider.loadObject(ofClass: UIImage.self) { object, error in
            if let error {
                DispatchQueue.main.async {
                    photoCb?.onError(error.localizedDescription)
                    ocrCb?.onError(error.localizedDescription)
                }
                return
            }
            guard let image = object as? UIImage else {
                DispatchQueue.main.async {
                    photoCb?.onError("Could not decode selected photo.")
                    ocrCb?.onError("Could not decode selected photo.")
                }
                return
            }
            self.ioQueue.async {
                if let ocrCb {
                    guard let cgImage = image.cgImage else {
                        DispatchQueue.main.async { ocrCb.onError("Could not read image pixels.") }
                        return
                    }
                    let req = VNRecognizeTextRequest { request, err in
                        if let err {
                            DispatchQueue.main.async { ocrCb.onError(err.localizedDescription) }
                            return
                        }
                        let observations = (request.results as? [VNRecognizedTextObservation]) ?? []
                        // Vision boundingBox uses bottom-left origin (y=0 bottom, y=1 top): flip to top-down rows
                        struct OcrBox {
                            let text: String
                            let left: CGFloat
                            let midY: CGFloat
                            let height: CGFloat
                        }
                        let boxes: [OcrBox] = observations.compactMap { obs in
                            guard let txt = obs.topCandidates(1).first?.string.trimmingCharacters(in: .whitespacesAndNewlines), !txt.isEmpty else {
                                return nil
                            }
                            let b = obs.boundingBox
                            let topMidY = 1.0 - (b.origin.y + b.size.height * 0.5)
                            return OcrBox(text: txt, left: b.origin.x, midY: topMidY, height: max(b.size.height, 0.005))
                        }.sorted { $0.midY < $1.midY }
                        let medianH = boxes.isEmpty ? 0.02 : boxes.map { $0.height }.sorted()[boxes.count / 2]
                        let rowTol = max(medianH * 0.55, 0.012)
                        var rows: [[OcrBox]] = []
                        for box in boxes {
                            if let last = rows.last {
                                let anchorY = last.map { $0.midY }.reduce(0, +) / CGFloat(last.count)
                                if abs(box.midY - anchorY) <= rowTol {
                                    rows[rows.count - 1].append(box)
                                    continue
                                }
                            }
                            rows.append([box])
                        }
                        let lines = rows.map { row in
                            row.sorted { $0.left < $1.left }.map { $0.text }.joined(separator: "  ")
                        }
                        let joined = lines.joined(separator: "\n").trimmingCharacters(in: .whitespacesAndNewlines)
                        DispatchQueue.main.async {
                            if !joined.isEmpty {
                                ocrCb.onText(joined)
                            } else {
                                ocrCb.onError("No readable text found on the ammo box image.")
                            }
                        }
                    }
                    req.recognitionLevel = .accurate
                    req.usesLanguageCorrection = true
                    let handler = VNImageRequestHandler(cgImage: cgImage, options: [:])
                    do {
                        try handler.perform([req])
                    } catch {
                        DispatchQueue.main.async { ocrCb.onError(error.localizedDescription) }
                    }
                    return
                }
                if let photoCb {
                    if let json = IosTargetPhotoHelper.process(image: image) {
                        DispatchQueue.main.async { photoCb.onCaptured(json) }
                    } else {
                        DispatchQueue.main.async { photoCb.onError("Failed to analyze target photo.") }
                    }
                }
            }
        }
    }

    func pasteClipboardPhoto(onCapturedJson: @escaping (String) -> Void, onError: @escaping (String) -> Void) {
        // Read UIPasteboard off the main thread so iOS 16+ "Allow Paste" permission alerts
        // never block the UI run loop while awaiting user confirmation.
        self.ioQueue.async {
            var resolvedImage: UIImage? = nil
            if UIPasteboard.general.hasImages {
                resolvedImage = UIPasteboard.general.image
            }
            if resolvedImage == nil && UIPasteboard.general.hasStrings,
               let text = UIPasteboard.general.string?.trimmingCharacters(in: .whitespacesAndNewlines),
               text.hasPrefix("data:image/"),
               let commaIdx = text.firstIndex(of: ",") {
                let b64 = String(text[text.index(after: commaIdx)...])
                if let data = Data(base64Encoded: b64, options: .ignoreUnknownCharacters) {
                    resolvedImage = UIImage(data: data)
                }
            }
            guard let image = resolvedImage else {
                DispatchQueue.main.async {
                    onError("No image in clipboard. Copy a target photo first or tap Attach & Analyze Target Photo.")
                }
                return
            }
            if let json = IosTargetPhotoHelper.process(image: image) {
                DispatchQueue.main.async { onCapturedJson(json) }
            } else {
                DispatchQueue.main.async { onError("Failed to analyze pasted target photo.") }
            }
        }
    }

    // MARK: - Firebase Auth & Google Sign-In

    private func getDb() -> Firestore? {
        guard isFirebaseConfigured() else { return nil }
        let db = Firestore.firestore()
        if !firestoreConfigured {
            firestoreConfigured = true
            let settings = FirestoreSettings()
            settings.cacheSettings = PersistentCacheSettings(sizeBytes: NSNumber(value: firestoreCacheBytes))
            db.settings = settings
        }
        return db
    }

    private func emitSyncMeta(fromCache: Bool, hasPendingWrites: Bool) {
        if fromCache == lastFromCache && hasPendingWrites == lastHasPendingWrites { return }
        lastFromCache = fromCache
        lastHasPendingWrites = hasPendingWrites
        let json = Self.encodeJson(["fromCache": fromCache, "hasPendingWrites": hasPendingWrites])
        DispatchQueue.main.async {
            self.syncMetaCallback?(json)
        }
    }

    func doInitFirebase(onAuthJson: @escaping (String) -> Void, onSyncMetaJson: @escaping (String) -> Void) {
        syncMetaCallback = onSyncMetaJson
        guard isFirebaseConfigured() else {
            DispatchQueue.main.async { onAuthJson("null") }
            return
        }

        _ = getDb()?.addSnapshotsInSyncListener { [weak self] in
            guard let self else { return }
            self.emitSyncMeta(fromCache: self.lastFromCache, hasPendingWrites: false)
        }

        let auth = Auth.auth()
        if let existing = authHandle {
            auth.removeStateDidChangeListener(existing)
        }
        authHandle = auth.addStateDidChangeListener { _, user in
            if let user {
                var payload: [String: Any] = ["uid": user.uid]
                if let name = user.displayName { payload["displayName"] = name }
                if let email = user.email { payload["email"] = email }
                let json = Self.encodeJson(payload)
                DispatchQueue.main.async { onAuthJson(json) }
            } else {
                DispatchQueue.main.async { onAuthJson("null") }
            }
        }
    }

    func signInWithGoogle(onSuccess: @escaping () -> Void, onError: @escaping (String) -> Void) {
        performGoogleSignIn(hintEmail: nil, onCredential: { [weak self] credential in
            Auth.auth().signIn(with: credential) { _, authError in
                DispatchQueue.main.async {
                    if let nsErr = authError as NSError?,
                       nsErr.code == AuthErrorCode.accountExistsWithDifferentCredential.rawValue,
                       let self {
                        let pending = (nsErr.userInfo[AuthErrorUserInfoUpdatedCredentialKey] as? AuthCredential) ?? credential
                        self.linkPendingCredentialViaApple(pending, onSuccess: onSuccess, onError: onError)
                    } else if let authError {
                        onError(authError.localizedDescription)
                    } else {
                        onSuccess()
                    }
                }
            }
        }, onError: onError)
    }

    private func performGoogleSignIn(
        hintEmail: String?,
        onCredential: @escaping (AuthCredential) -> Void,
        onError: @escaping (String) -> Void
    ) {
        DispatchQueue.main.async {
            guard self.isFirebaseConfigured(), let clientID = FirebaseApp.app()?.options.clientID else {
                onError("Firebase is not configured. Drop GoogleService-Info.plist into iosApp/RangeVault/ and rebuild.")
                return
            }
            guard let presenter = Self.topViewController() else {
                onError("Unable to present Google Sign-In screen.")
                return
            }

            GIDSignIn.sharedInstance.configuration = GIDConfiguration(clientID: clientID)
            GIDSignIn.sharedInstance.signIn(withPresenting: presenter, hint: hintEmail) { result, error in
                if let error = error as NSError? {
                    if error.code == GIDSignInError.canceled.rawValue {
                        DispatchQueue.main.async { onError("Google Sign-In was cancelled.") }
                    } else {
                        DispatchQueue.main.async { onError(error.localizedDescription) }
                    }
                    return
                }
                guard let idToken = result?.user.idToken?.tokenString else {
                    DispatchQueue.main.async { onError("Google Sign-In did not return an ID token.") }
                    return
                }
                let accessToken = result?.user.accessToken.tokenString ?? ""
                let credential = GoogleAuthProvider.credential(withIDToken: idToken, accessToken: accessToken)
                onCredential(credential)
            }
        }
    }

    private func linkPendingAppleCredentialViaGoogle(
        _ appleCredential: AuthCredential,
        hintEmail: String?,
        onSuccess: @escaping () -> Void,
        onError: @escaping (String) -> Void
    ) {
        performGoogleSignIn(hintEmail: hintEmail, onCredential: { googleCred in
            Auth.auth().signIn(with: googleCred) { authResult, signInErr in
                if let signInErr {
                    DispatchQueue.main.async { onError(signInErr.localizedDescription) }
                    return
                }
                guard let user = authResult?.user else {
                    DispatchQueue.main.async { onError("Could not verify existing Google account for linking.") }
                    return
                }
                user.link(with: appleCredential) { _, linkErr in
                    DispatchQueue.main.async {
                        if let nsLinkErr = linkErr as NSError?,
                           nsLinkErr.code != AuthErrorCode.providerAlreadyLinked.rawValue {
                            onError("Signed into Google, but could not link Apple Sign-In: \(nsLinkErr.localizedDescription)")
                        } else {
                            onSuccess()
                        }
                    }
                }
            }
        }, onError: onError)
    }

    private func linkPendingCredentialViaApple(
        _ googleCredential: AuthCredential,
        onSuccess: @escaping () -> Void,
        onError: @escaping (String) -> Void
    ) {
        signInWithApple(onSuccess: {
            guard let user = Auth.auth().currentUser else {
                onError("Could not verify existing Apple account for linking.")
                return
            }
            user.link(with: googleCredential) { _, linkErr in
                DispatchQueue.main.async {
                    if let nsLinkErr = linkErr as NSError?,
                       nsLinkErr.code != AuthErrorCode.providerAlreadyLinked.rawValue {
                        onError("Signed into Apple, but could not link Google Sign-In: \(nsLinkErr.localizedDescription)")
                    } else {
                        onSuccess()
                    }
                }
            }
        }, onError: onError)
    }

    func signInWithApple(onSuccess: @escaping () -> Void, onError: @escaping (String) -> Void) {
        DispatchQueue.main.async {
            guard self.isFirebaseConfigured() else {
                onError("Firebase is not configured.")
                return
            }
            let nonce = Self.randomNonceString()
            self.pendingAppleNonce = nonce
            self.pendingAppleCallback = (onSuccess, onError)

            let provider = ASAuthorizationAppleIDProvider()
            let request = provider.createRequest()
            request.requestedScopes = [.fullName, .email]
            request.nonce = Self.sha256Hex(nonce)

            let controller = ASAuthorizationController(authorizationRequests: [request])
            controller.delegate = self
            controller.presentationContextProvider = self
            controller.performRequests()
        }
    }

    func presentationAnchor(for controller: ASAuthorizationController) -> ASPresentationAnchor {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        if let window = scenes.flatMap({ $0.windows }).first(where: { $0.isKeyWindow }) {
            return window
        }
        return scenes.flatMap({ $0.windows }).first ?? UIWindow()
    }

    func authorizationController(controller: ASAuthorizationController, didCompleteWithAuthorization authorization: ASAuthorization) {
        let cb = pendingAppleCallback
        let nonce = pendingAppleNonce
        pendingAppleCallback = nil
        pendingAppleNonce = nil
        guard let cb else { return }

        guard let appleCred = authorization.credential as? ASAuthorizationAppleIDCredential,
              let nonce,
              let tokenData = appleCred.identityToken,
              let idToken = String(data: tokenData, encoding: .utf8) else {
            DispatchQueue.main.async { cb.onError("Unable to fetch Apple identity token.") }
            return
        }

        let firebaseCred = OAuthProvider.appleCredential(
            withIDToken: idToken,
            rawNonce: nonce,
            fullName: appleCred.fullName
        )
        Auth.auth().signIn(with: firebaseCred) { [weak self] _, err in
            DispatchQueue.main.async {
                if let nsErr = err as NSError?,
                   nsErr.code == AuthErrorCode.accountExistsWithDifferentCredential.rawValue,
                   let self {
                    // Existing Google account uses this email — verify Google once and link Apple to the same UID
                    let pendingCred = (nsErr.userInfo[AuthErrorUserInfoUpdatedCredentialKey] as? AuthCredential) ?? firebaseCred
                    let hintEmail = (nsErr.userInfo[AuthErrorUserInfoEmailKey] as? String) ?? appleCred.email
                    self.linkPendingAppleCredentialViaGoogle(
                        pendingCred,
                        hintEmail: hintEmail,
                        onSuccess: cb.onSuccess,
                        onError: cb.onError
                    )
                } else if let err {
                    cb.onError(err.localizedDescription)
                } else {
                    cb.onSuccess()
                }
            }
        }
    }

    func authorizationController(controller: ASAuthorizationController, didCompleteWithError error: Error) {
        let cb = pendingAppleCallback
        pendingAppleCallback = nil
        pendingAppleNonce = nil
        guard let cb else { return }
        let nsErr = error as NSError
        DispatchQueue.main.async {
            if nsErr.domain == ASAuthorizationError.errorDomain && nsErr.code == ASAuthorizationError.canceled.rawValue {
                cb.onError("Sign in with Apple was cancelled.")
            } else {
                cb.onError(error.localizedDescription)
            }
        }
    }

    private static func randomNonceString(length: Int = 32) -> String {
        let charset: [Character] = Array("0123456789ABCDEFGHIJKLMNOPQRSTUVXYZabcdefghijklmnopqrstuvwxyz-._")
        var result = ""
        var remaining = length
        while remaining > 0 {
            var bytes = [UInt8](repeating: 0, count: 16)
            _ = SecRandomCopyBytes(kSecRandomDefault, bytes.count, &bytes)
            for b in bytes {
                if remaining == 0 { break }
                if Int(b) < charset.count {
                    result.append(charset[Int(b)])
                    remaining -= 1
                }
            }
        }
        return result
    }

    private static func sha256Hex(_ input: String) -> String {
        let digest = SHA256.hash(data: Data(input.utf8))
        return digest.compactMap { String(format: "%02x", $0) }.joined()
    }

    func signInEmailPassword(email: String, password: String, onSuccess: @escaping () -> Void, onError: @escaping (String) -> Void) {
        guard isFirebaseConfigured() else { onError("Firebase is not configured."); return }
        Auth.auth().signIn(withEmail: email, password: password) { _, err in
            DispatchQueue.main.async {
                if err != nil { onError("Invalid email or password.") } else { onSuccess() }
            }
        }
    }

    func signUpEmailPassword(email: String, password: String, onSuccess: @escaping () -> Void, onError: @escaping (String) -> Void) {
        guard isFirebaseConfigured() else { onError("Firebase is not configured."); return }
        Auth.auth().createUser(withEmail: email, password: password) { _, err in
            DispatchQueue.main.async {
                if err != nil { onError("Could not create account.") } else { onSuccess() }
            }
        }
    }

    func signOutSession(onComplete: @escaping () -> Void) {
        IosGeofenceManager.shared.clearAllGeofences()
        if isFirebaseConfigured() {
            try? Auth.auth().signOut()
            GIDSignIn.sharedInstance.signOut()
        }
        DispatchQueue.main.async { onComplete() }
    }

    func deleteUserAccount(userId: String, onSuccess: @escaping () -> Void, onError: @escaping (String) -> Void) {
        guard let db = getDb(), let user = Auth.auth().currentUser else {
            DispatchQueue.main.async { onError("No active signed-in account found.") }
            return
        }
        let collections = ["firearms", "ranges", "sessions", "session_photos", "maintenance_logs", "ammo_buckets", "preferences"]
        var allRefs: [DocumentReference] = []
        let group = DispatchGroup()
        let lock = NSLock()
        var fetchErr: Error?

        for colName in collections {
            group.enter()
            db.collection("users").document(userId).collection(colName).getDocuments { snap, err in
                defer { group.leave() }
                if let err {
                    lock.lock(); if fetchErr == nil { fetchErr = err }; lock.unlock()
                    return
                }
                if let docs = snap?.documents {
                    lock.lock(); allRefs.append(contentsOf: docs.map { $0.reference }); lock.unlock()
                }
            }
        }

        group.notify(queue: .main) {
            if let fetchErr {
                onError(fetchErr.localizedDescription)
                return
            }

            func deleteChunk(from startIdx: Int) {
                if startIdx >= allRefs.count {
                    IosGeofenceManager.shared.clearAllGeofences()
                    user.delete { err in
                        DispatchQueue.main.async {
                            if let err = err as NSError? {
                                if err.code == AuthErrorCode.requiresRecentLogin.rawValue ||
                                    err.localizedDescription.lowercased().contains("recent") {
                                    onError("For security, please sign out and sign back in, then tap Delete Account again.")
                                } else {
                                    onError(err.localizedDescription)
                                }
                            } else {
                                GIDSignIn.sharedInstance.signOut()
                                onSuccess()
                            }
                        }
                    }
                    return
                }
                let endIdx = min(startIdx + 400, allRefs.count)
                let batch = db.batch()
                for i in startIdx..<endIdx {
                    batch.deleteDocument(allRefs[i])
                }
                batch.commit { err in
                    DispatchQueue.main.async {
                        if let err {
                            onError(err.localizedDescription)
                        } else {
                            deleteChunk(from: endIdx)
                        }
                    }
                }
            }

            deleteChunk(from: 0)
        }
    }

    // MARK: - Dry-Fire Par Timer Tone & Local-Only Mic Click Detection

    private func ensureDryFireAudioSession(needsMic: Bool) {
        let session = AVAudioSession.sharedInstance()
        let micAllowed = session.recordPermission != .denied
        let wantPlayAndRecord = (needsMic && micAllowed) || micRunning
        let desiredCategory: AVAudioSession.Category = wantPlayAndRecord ? .playAndRecord : .playback
        let desiredMode: AVAudioSession.Mode = wantPlayAndRecord ? .measurement : .default
        let desiredOptions: AVAudioSession.CategoryOptions = wantPlayAndRecord
            ? [.defaultToSpeaker, .mixWithOthers]
            : [.mixWithOthers]

        // Avoid redundant setCategory/setActive calls while audio is already active —
        // reconfiguring an active AVAudioSession stalls CoreAudio for 200-500ms on iOS.
        if dryFireSessionActive && dryFireSessionCategory == desiredCategory && session.category == desiredCategory {
            return
        }
        // Never downgrade from .playAndRecord to .playback while session is active
        if dryFireSessionActive && dryFireSessionCategory == .playAndRecord && !wantPlayAndRecord && session.category == .playAndRecord {
            return
        }

        try? session.setCategory(desiredCategory, mode: desiredMode, options: desiredOptions)
        try? session.setPreferredSampleRate(48000.0)
        try? session.setPreferredIOBufferDuration(0.005)
        try? session.setActive(true)
        dryFireSessionCategory = desiredCategory
        dryFireSessionActive = true
    }

    private func ensureToneEngineReady(needsMic: Bool) -> (AVAudioEngine, AVAudioPlayerNode, AVAudioFormat)? {
        ensureDryFireAudioSession(needsMic: needsMic)
        let engine = self.toneEngine ?? AVAudioEngine()
        let player = self.tonePlayer ?? AVAudioPlayerNode()

        if self.toneEngine == nil {
            let outputRate = engine.outputNode.outputFormat(forBus: 0).sampleRate
            let sessionRate = AVAudioSession.sharedInstance().sampleRate
            let sampleRate = outputRate > 0 ? outputRate : (sessionRate > 0 ? sessionRate : 48000.0)
            guard let format = AVAudioFormat(standardFormatWithSampleRate: sampleRate, channels: 1) else {
                return nil
            }
            engine.attach(player)
            engine.connect(player, to: engine.mainMixerNode, format: format)
            self.toneEngine = engine
            self.tonePlayer = player
            self.toneFormat = format
            self.toneBuffers.removeAll()
        }

        if !engine.isRunning {
            engine.prepare()
            do {
                try engine.start()
            } catch {
                // Hardware route/rate may have changed — rebuild output connection once
                engine.stop()
                engine.reset()
                let outputRate = engine.outputNode.outputFormat(forBus: 0).sampleRate
                let sessionRate = AVAudioSession.sharedInstance().sampleRate
                let sampleRate = outputRate > 0 ? outputRate : (sessionRate > 0 ? sessionRate : 48000.0)
                guard let newFormat = AVAudioFormat(standardFormatWithSampleRate: sampleRate, channels: 1) else {
                    return nil
                }
                engine.connect(player, to: engine.mainMixerNode, format: newFormat)
                self.toneFormat = newFormat
                self.toneBuffers.removeAll()
                engine.prepare()
                try? engine.start()
            }
        }

        if engine.isRunning && !player.isPlaying {
            player.play()
        }

        guard let activeFormat = self.toneFormat else { return nil }
        return (engine, player, activeFormat)
    }

    private func cachedToneBuffer(frequencyHz: Int, durationMs: Int, format: AVAudioFormat) -> AVAudioPCMBuffer? {
        let key = "\(frequencyHz)_\(durationMs)_\(Int(format.sampleRate))"
        if let existing = toneBuffers[key] {
            return existing
        }
        let sampleRate = format.sampleRate
        let safeDurSec = Double(durationMs) / 1000.0
        let frameCount = AVAudioFrameCount(max(1, Int(sampleRate * safeDurSec)))
        guard let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: frameCount),
              let samples = buffer.floatChannelData?[0] else { return nil }

        buffer.frameLength = frameCount
        let isParTone = frequencyHz < 2000
        // Softer amplitude and longer Hann envelope on Par tones prevent phone-speaker harmonic distortion
        let fadeSec = isParTone ? 0.018 : 0.006
        let amplitude = isParTone ? 0.40 : 0.72
        let fadeFrames = max(1, Int(sampleRate * fadeSec))
        let total = Int(frameCount)
        let omega = 2.0 * Double.pi * Double(frequencyHz) / sampleRate
        for i in 0..<total {
            let env: Double
            if i < fadeFrames {
                env = isParTone
                    ? 0.5 * (1.0 - cos(Double.pi * Double(i) / Double(fadeFrames)))
                    : Double(i) / Double(fadeFrames)
            } else if i > total - fadeFrames {
                env = isParTone
                    ? 0.5 * (1.0 - cos(Double.pi * Double(total - i) / Double(fadeFrames)))
                    : Double(total - i) / Double(fadeFrames)
            } else {
                env = 1.0
            }
            samples[i] = Float(sin(omega * Double(i)) * env * amplitude)
        }
        toneBuffers[key] = buffer
        return buffer
    }

    private func primeToneOutput(player: AVAudioPlayerNode, format: AVAudioFormat) {
        let frameCount = AVAudioFrameCount(max(1, Int(format.sampleRate * 0.015)))
        guard let silence = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: frameCount) else { return }
        silence.frameLength = frameCount
        if let samples = silence.floatChannelData?[0] {
            memset(samples, 0, Int(frameCount) * MemoryLayout<Float>.size)
        }
        player.scheduleBuffer(silence, at: nil, options: [], completionHandler: nil)
        if !player.isPlaying {
            player.play()
        }
    }

    func prepareTimerAudio(micEnabled: Bool) {
        audioQueue.async {
            let wasRunning = self.toneEngine?.isRunning ?? false
            guard let (_, player, format) = self.ensureToneEngineReady(needsMic: micEnabled) else { return }
            _ = self.cachedToneBuffer(frequencyHz: 2400, durationMs: 120, format: format)
            _ = self.cachedToneBuffer(frequencyHz: 750, durationMs: 220, format: format)
            if !wasRunning {
                self.primeToneOutput(player: player, format: format)
            }
        }
    }

    func stopTimerAudio() {
        audioQueue.async {
            if let player = self.tonePlayer {
                player.stop()
            }
            if let engine = self.toneEngine {
                engine.stop()
            }
            self.tonePlayer = nil
            self.toneEngine = nil
            self.toneFormat = nil
            self.toneBuffers.removeAll()
            if !self.micRunning && self.dryFireSessionActive {
                try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
                self.dryFireSessionActive = false
                self.dryFireSessionCategory = nil
            }
        }
    }

    func playTimerTone(frequencyHz: Int32, durationMs: Int32, onStarted: @escaping () -> Void) {
        let safeFreq = max(300, min(6000, Int(frequencyHz)))
        let safeDurMs = max(40, min(1200, Int(durationMs)))
        let safeDurSec = Double(safeDurMs) / 1000.0
        if safeFreq >= 2000 {
            toneBlankingUntil = max(toneBlankingUntil, ProcessInfo.processInfo.systemUptime + safeDurSec + 0.10)
        }
        #if DEBUG
        if safeFreq < 2000, let armed = debugArmedParSamples {
            let sr = debugArmedParSampleRate
            let offsetMs = debugArmedParOffsetMs
            debugArmedParSamples = nil
            debugReplayQueue.asyncAfter(deadline: .now() + 0.015) { [weak self] in
                self?.replayDebugSamples(armed, sampleRate: sr, startOffsetMs: offsetMs)
            }
        }
        #endif
        audioQueue.async {
            guard let (_, player, format) = self.ensureToneEngineReady(needsMic: self.micRunning),
                  let buffer = self.cachedToneBuffer(frequencyHz: safeFreq, durationMs: safeDurMs, format: format) else {
                DispatchQueue.main.async { onStarted() }
                return
            }

            let session = AVAudioSession.sharedInstance()
            let outLatency = max(0.0, min(0.35, session.outputLatency + session.ioBufferDuration))
            if safeFreq >= 2000 {
                self.toneBlankingUntil = max(
                    self.toneBlankingUntil,
                    ProcessInfo.processInfo.systemUptime + outLatency + safeDurSec + 0.10
                )
            }
            player.scheduleBuffer(buffer, at: nil, options: .interrupts, completionHandler: nil)
            if !player.isPlaying {
                player.play()
            }

            if outLatency > 0.004 {
                DispatchQueue.main.asyncAfter(deadline: .now() + outLatency) {
                    onStarted()
                }
            } else {
                DispatchQueue.main.async {
                    onStarted()
                }
            }
        }
    }

    private func stopMicEngineLocked() {
        micRunning = false
        if let engine = micEngine {
            engine.inputNode.removeTap(onBus: 0)
            engine.stop()
            micEngine = nil
        }
    }

    private static func fftInPlace(_ re: inout [Double], _ im: inout [Double]) {
        let n = re.count
        var j = 0
        for i in 1..<n {
            var bit = n >> 1
            while (j & bit) != 0 {
                j ^= bit
                bit >>= 1
            }
            j ^= bit
            if i < j {
                re.swapAt(i, j)
                im.swapAt(i, j)
            }
        }
        var len = 2
        while len <= n {
            let ang = -2.0 * Double.pi / Double(len)
            let wLenRe = cos(ang)
            let wLenIm = sin(ang)
            let halfLen = len / 2
            var i = 0
            while i < n {
                var wRe = 1.0
                var wIm = 0.0
                for k in 0..<halfLen {
                    let uRe = re[i + k]
                    let uIm = im[i + k]
                    let vRe = re[i + k + halfLen] * wRe - im[i + k + halfLen] * wIm
                    let vIm = re[i + k + halfLen] * wIm + im[i + k + halfLen] * wRe
                    re[i + k] = uRe + vRe
                    im[i + k] = uIm + vIm
                    re[i + k + halfLen] = uRe - vRe
                    im[i + k + halfLen] = uIm - vIm
                    let nextRe = wRe * wLenRe - wIm * wLenIm
                    wIm = wRe * wLenIm + wIm * wLenRe
                    wRe = nextRe
                }
                i += len
            }
            len <<= 1
        }
    }

    private static func extractAcousticSpikeJson(samples: [Float], sampleRate: Double, peakIndex: Int) -> String? {
        let fftSize = 512
        let bandCount = 16
        guard !samples.isEmpty, sampleRate > 0 else { return nil }
        let safePeakIdx = max(0, min(samples.count - 1, peakIndex))
        let wStart = max(0, min(max(0, samples.count - fftSize), safePeakIdx - 64))
        var re = [Double](repeating: 0.0, count: fftSize)
        var im = [Double](repeating: 0.0, count: fftSize)

        var peak = 0.0
        var sumSq = 0.0
        for i in 0..<fftSize {
            let idx = wStart + i
            let s = (idx >= 0 && idx < samples.count) ? Double(samples[idx]) : 0.0
            let a = abs(s)
            if a > peak { peak = a }
            sumSq += s * s
            let w = 0.5 * (1.0 - cos(2.0 * Double.pi * Double(i) / Double(fftSize - 1)))
            re[i] = s * w
        }
        let rms = max(1e-5, sqrt(sumSq / Double(fftSize)))
        let crestFactor = peak / rms

        fftInPlace(&re, &im)

        let binHz = sampleRate / Double(fftSize)
        let half = fftSize / 2
        var bands = [Double](repeating: 0.0, count: bandCount)
        var totalE = 1e-12
        var lowE = 0.0
        var hi5E = 0.0
        var hi10E = 0.0
        var hi12E = 0.0
        var centNum = 0.0

        for k in 1..<half {
            let f = Double(k) * binHz
            let e = re[k] * re[k] + im[k] * im[k]
            totalE += e
            centNum += f * e
            let b = max(0, min(bandCount - 1, Int(f / 1000.0)))
            bands[b] += e
            if f < 2500.0 { lowE += e }
            if f >= 5000.0 { hi5E += e }
            if f >= 10000.0 { hi10E += e }
            if f >= 12000.0 { hi12E += e }
        }

        let relBands = bands.map { $0 / totalE }
        let norm = sqrt(relBands.reduce(0.0) { $0 + $1 * $1 })
        let bandSpectrum = norm > 1e-12 ? relBands.map { $0 / norm } : [Double](repeating: 0.0, count: bandCount)
        let centroidHz = centNum / totalE
        let hiLoRatio = hi5E / max(1e-9, lowE)

        let binSamples = max(1, Int(sampleRate / 1000.0))
        let thresh = peak * 0.20
        var dur20Ms = 0
        for ms in -60...30 {
            let s0 = safePeakIdx + ms * binSamples
            var localPeak = 0.0
            for k in 0..<binSamples {
                let idx = s0 + k
                if idx >= 0 && idx < samples.count {
                    let a = abs(Double(samples[idx]))
                    if a > localPeak { localPeak = a }
                }
            }
            if peak > 0.0 && localPeak >= thresh {
                dur20Ms += 1
            }
        }

        // Mechanical impulse energy: early [-2ms, +4ms], full [-2ms, +18ms], and steel ring-down tail [+5ms, +25ms]
        let earlyStart = safePeakIdx - Int(sampleRate * 0.002)
        let earlyEnd = safePeakIdx + Int(sampleRate * 0.004)
        var earlySq = 0.0
        if earlyEnd > earlyStart {
            for idx in earlyStart..<earlyEnd {
                if idx >= 0 && idx < samples.count {
                    let v = Double(samples[idx])
                    earlySq += v * v
                }
            }
        }
        let e20Start = safePeakIdx - Int(sampleRate * 0.002)
        let e20End = safePeakIdx + Int(sampleRate * 0.018)
        var e20Sq = 0.0
        if e20End > e20Start {
            for idx in e20Start..<e20End {
                if idx >= 0 && idx < samples.count {
                    let v = Double(samples[idx])
                    e20Sq += v * v
                }
            }
        }
        let tailStart = safePeakIdx + Int(sampleRate * 0.005)
        let tailEnd = safePeakIdx + Int(sampleRate * 0.025)
        var tailSq = 0.0
        if tailEnd > tailStart {
            for idx in tailStart..<tailEnd {
                if idx >= 0 && idx < samples.count {
                    let v = Double(samples[idx])
                    tailSq += v * v
                }
            }
        }

        let dict: [String: Any] = [
            "peak": peak,
            "crestFactor": crestFactor,
            "centroidHz": centroidHz,
            "hiLoRatio": hiLoRatio,
            "pct10k": hi10E / totalE,
            "pct12k": hi12E / totalE,
            "abs10k": sqrt(hi10E),
            "abs12k": sqrt(hi12E),
            "dur20Ms": dur20Ms,
            "bandSpectrum": bandSpectrum,
            "impulseEnergy20Ms": sqrt(e20Sq),
            "tailEnergyMs": sqrt(tailSq),
            "earlyEnergy6Ms": sqrt(earlySq)
        ]
        guard let data = try? JSONSerialization.data(withJSONObject: dict),
              let str = String(data: data, encoding: .utf8) else {
            return nil
        }
        return str
    }

    func startDryFireMicListener(
        sensitivity: Double,
        onLevelText: @escaping (String) -> Void,
        onSpikeJson: @escaping (String) -> Void,
        onError: @escaping (String) -> Void
    ) {
        micSensitivity = Float(max(0.0, min(1.0, sensitivity)))
        micOnLevel = onLevelText
        micOnSpikeJson = onSpikeJson
        micOnError = onError
        micDesired = true
        if micRunning {
            return
        }
        #if DEBUG
        if debugReplayEnabled {
            micRunning = true
            let processor = DryFireSwiftChunkProcessor(
                sampleRate: 44100.0,
                skipWarmup: true,
                onLevel: { [weak self] lvlStr in
                    guard let self, self.micRunning else { return }
                    DispatchQueue.main.async { self.micOnLevel?(lvlStr) }
                },
                onSpikeJson: { [weak self] payload in
                    guard let self, self.micRunning else { return }
                    DispatchQueue.main.async { self.micOnSpikeJson?(payload) }
                }
            )
            micProcessorLock.lock()
            micProcessor = processor
            micProcessorLock.unlock()
            return
        }
        #endif
        let session = AVAudioSession.sharedInstance()
        session.requestRecordPermission { [weak self] granted in
            guard let self else { return }
            if !granted {
                self.micDesired = false
                DispatchQueue.main.async {
                    self.micOnError?("Microphone permission was denied. You can still use Par-Time-Only mode.")
                }
                return
            }
            self.audioQueue.async {
                if !self.micDesired { return }
                self.stopMicEngineLocked()
                self.ensureDryFireAudioSession(needsMic: true)
                let engine = AVAudioEngine()
                let input = engine.inputNode
                let format = input.outputFormat(forBus: 0)
                if format.sampleRate <= 0 || format.channelCount == 0 {
                    DispatchQueue.main.async { self.micOnError?("Microphone input format unavailable.") }
                    return
                }

                let hwSampleRate = format.sampleRate
                self.micRunning = true
                let processor = DryFireSwiftChunkProcessor(
                    sampleRate: hwSampleRate,
                    skipWarmup: false,
                    onLevel: { [weak self] lvlStr in
                        guard let self, self.micRunning else { return }
                        DispatchQueue.main.async { self.micOnLevel?(lvlStr) }
                    },
                    onSpikeJson: { [weak self] payload in
                        guard let self, self.micRunning else { return }
                        DispatchQueue.main.async { self.micOnSpikeJson?(payload) }
                    }
                )
                self.micProcessorLock.lock()
                self.micProcessor = processor
                self.micProcessorLock.unlock()

                input.installTap(onBus: 0, bufferSize: 512, format: format) { [weak self] buffer, _ in
                    guard let self, self.micRunning, let ch = buffer.floatChannelData?[0] else { return }
                    let n = Int(buffer.frameLength)
                    if n <= 0 { return }
                    let now = ProcessInfo.processInfo.systemUptime
                    let blankUntil = self.toneBlankingUntil
                    self.micProcessorLock.lock()
                    self.micProcessor?.processSamples(ch, count: n, now: now, blankingUntil: blankUntil)
                    self.micProcessorLock.unlock()
                }

                do {
                    try engine.start()
                    self.micEngine = engine
                    // If activating input caused a route/config change that stopped toneEngine, bring it right back up
                    if let te = self.toneEngine, !te.isRunning {
                        _ = self.ensureToneEngineReady(needsMic: true)
                    }
                } catch {
                    self.micRunning = false
                    input.removeTap(onBus: 0)
                    DispatchQueue.main.async {
                        self.micOnError?("Could not start microphone listener: \(error.localizedDescription)")
                    }
                }
            }
        }
    }

    func stopDryFireMicListener() {
        micDesired = false
        micRunning = false
        micProcessorLock.lock()
        micProcessor = nil
        micProcessorLock.unlock()
        #if DEBUG
        debugArmedParSamples = nil
        #endif
        audioQueue.async {
            self.stopMicEngineLocked()
            if self.toneEngine == nil && self.dryFireSessionActive {
                try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
                self.dryFireSessionActive = false
                self.dryFireSessionCategory = nil
            }
        }
    }

    #if DEBUG
    private func startDebugAudioReplayWatcher() {
        guard let docsUrl = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask).first else { return }
        let immediateUrl = docsUrl.appendingPathComponent("rv_debug_inject.pcm")
        let parUrl = docsUrl.appendingPathComponent("rv_debug_inject_par.pcm")
        let timer = DispatchSource.makeTimerSource(queue: debugReplayQueue)
        timer.schedule(deadline: .now() + 0.05, repeating: 0.025)
        timer.setEventHandler { [weak self] in
            guard let self else { return }
            let fm = FileManager.default
            if fm.fileExists(atPath: parUrl.path), let samples = Self.readDebugPcm16(url: parUrl) {
                try? fm.removeItem(at: parUrl)
                self.debugArmedParSamples = samples
                self.debugArmedParSampleRate = 44100.0
                self.debugArmedParOffsetMs = 150
            }
            if fm.fileExists(atPath: immediateUrl.path), let samples = Self.readDebugPcm16(url: immediateUrl) {
                try? fm.removeItem(at: immediateUrl)
                self.replayDebugSamples(samples, sampleRate: 44100.0, startOffsetMs: 0)
            }
        }
        debugReplayTimer = timer
        timer.resume()
    }

    private static func readDebugPcm16(url: URL) -> [Float]? {
        guard let data = try? Data(contentsOf: url), data.count >= 1024 else { return nil }
        let count = data.count / 2
        var samples = [Float](repeating: 0.0, count: count)
        data.withUnsafeBytes { raw in
            let ptr = raw.bindMemory(to: Int16.self)
            for i in 0..<count {
                samples[i] = Float(Int16(littleEndian: ptr[i])) / 32768.0
            }
        }
        return samples
    }

    private func replayDebugSamples(_ samples: [Float], sampleRate: Double, startOffsetMs: Int) {
        let startIdx = max(0, min(samples.count, Int(sampleRate * Double(startOffsetMs) / 1000.0)))
        let chunkSize = 512
        let chunkDelaySec = Double(chunkSize) / max(8000.0, sampleRate)
        var offset = startIdx
        while offset < samples.count {
            let count = min(chunkSize, samples.count - offset)
            let now = ProcessInfo.processInfo.systemUptime
            let blankUntil = toneBlankingUntil
            micProcessorLock.lock()
            let proc = micProcessor
            samples.withUnsafeBufferPointer { buf in
                if let base = buf.baseAddress {
                    proc?.processSamples(base.advanced(by: offset), count: count, now: now, blankingUntil: blankUntil)
                }
            }
            micProcessorLock.unlock()
            offset += count
            Thread.sleep(forTimeInterval: chunkDelaySec)
        }
    }
    #endif

    func updateKeepScreenOn(enabled: Bool) {
        DispatchQueue.main.async {
            UIApplication.shared.isIdleTimerDisabled = enabled
        }
    }

    // MARK: - Firestore Real-Time Subscriptions

    func subscribeFirearms(userId: String, onUpdateJson: @escaping (String) -> Void, onError: @escaping (String) -> Void) -> () -> Void {
        guard let db = getDb() else { return {} }
        let reg = db.collection("users").document(userId).collection("firearms")
            .addSnapshotListener(includeMetadataChanges: true) { [weak self] snap, err in
                guard let self else { return }
                if err != nil || snap == nil {
                    DispatchQueue.main.async { onError("Failed to sync firearms.") }
                    return
                }
                self.emitSyncMeta(fromCache: snap!.metadata.isFromCache, hasPendingWrites: snap!.metadata.hasPendingWrites)
                let arr = snap!.documents.map { Self.docToJsonDict($0) }
                let json = Self.encodeJson(arr)
                DispatchQueue.main.async { onUpdateJson(json) }
            }
        return { reg.remove() }
    }

    func subscribeRanges(userId: String, onUpdateJson: @escaping (String) -> Void, onError: @escaping (String) -> Void) -> () -> Void {
        guard let db = getDb() else { return {} }
        let reg = db.collection("users").document(userId).collection("ranges")
            .addSnapshotListener(includeMetadataChanges: true) { [weak self] snap, err in
                guard let self else { return }
                if err != nil || snap == nil {
                    DispatchQueue.main.async { onError("Failed to sync ranges.") }
                    return
                }
                self.emitSyncMeta(fromCache: snap!.metadata.isFromCache, hasPendingWrites: snap!.metadata.hasPendingWrites)
                let arr = snap!.documents.map { Self.docToJsonDict($0) }
                let json = Self.encodeJson(arr)
                DispatchQueue.main.async { onUpdateJson(json) }
            }
        return { reg.remove() }
    }

    func subscribeSessions(userId: String, limitCount: Int32, onUpdateJson: @escaping (String) -> Void, onError: @escaping (String) -> Void) -> () -> Void {
        guard let db = getDb() else { return {} }
        var q: Query = db.collection("users").document(userId).collection("sessions")
            .order(by: "sessionDate", descending: true)
        if limitCount > 0 {
            q = q.limit(to: Int(limitCount))
        }
        let reg = q.addSnapshotListener(includeMetadataChanges: true) { [weak self] snap, err in
                guard let self else { return }
                if err != nil || snap == nil {
                    DispatchQueue.main.async { onError("Failed to sync sessions.") }
                    return
                }
                self.emitSyncMeta(fromCache: snap!.metadata.isFromCache, hasPendingWrites: snap!.metadata.hasPendingWrites)
                let arr = snap!.documents.map { Self.docToJsonDict($0) }
                let json = Self.encodeJson(arr)
                DispatchQueue.main.async { onUpdateJson(json) }
            }
        return { reg.remove() }
    }

    func savePhotoBlob(userId: String, photoId: String, sessionId: String, dataUrl: String, onSuccess: @escaping () -> Void, onError: @escaping (String) -> Void) {
        guard let db = getDb() else { onError("Firestore unavailable"); return }
        if photoId.isEmpty || dataUrl.isEmpty {
            DispatchQueue.main.async { onSuccess() }
            return
        }
        let payload: [String: Any] = [
            "sessionId": sessionId,
            "dataUrl": dataUrl,
            "updatedAt": FieldValue.serverTimestamp()
        ]
        let ref = db.collection("users").document(userId)
            .collection("session_photos").document(photoId)
        if !isOnline() {
            ref.setData(payload)
            DispatchQueue.main.async { onSuccess() }
            return
        }
        ref.setData(payload) { err in
            DispatchQueue.main.async {
                if let err = err {
                    onError(err.localizedDescription)
                } else {
                    onSuccess()
                }
            }
        }
    }

    func readDeviceInfoSummary() -> String {
        var sysinfo = utsname()
        uname(&sysinfo)
        let machine = withUnsafePointer(to: &sysinfo.machine) {
            $0.withMemoryRebound(to: CChar.self, capacity: 1) { String(cString: $0) }
        }
        let osVer = UIDevice.current.systemVersion
        return "\(machine) • iOS \(osVer)"
    }

    func readAppVersionName() -> String {
        return (Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String) ?? ""
    }

    func submitDryFireReport(reportId: String, reportJson: String, onSuccess: @escaping () -> Void, onError: @escaping (String) -> Void) {
        guard let db = getDb() else { onError("Firestore unavailable"); return }
        guard let data = reportJson.data(using: .utf8),
              let parsed = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            DispatchQueue.main.async { onError("Invalid report payload") }
            return
        }
        var payload = parsed
        payload["serverCreatedAt"] = FieldValue.serverTimestamp()
        let docId = reportId.isEmpty ? UUID().uuidString.lowercased() : reportId
        db.collection("dry_fire_reports").document(docId).setData(payload) { err in
            DispatchQueue.main.async {
                if let err = err {
                    onError(err.localizedDescription)
                } else {
                    onSuccess()
                }
            }
        }
    }

    func fetchDryFireModelBetaFlag(userId: String, onResult: @escaping (String) -> Void) {
        guard let db = getDb(), !userId.isEmpty else {
            DispatchQueue.main.async { onResult("false") }
            return
        }
        db.collection("users").document(userId).getDocument { snap, _ in
            let enabled = (snap?.data()?["dryFireModelBeta"] as? Bool) == true
            DispatchQueue.main.async { onResult(enabled ? "true" : "false") }
        }
    }

    func subscribeUserPreferences(userId: String, onUpdate: @escaping (String) -> Void) -> () -> Void {
        guard let db = getDb(), !userId.isEmpty else { return {} }
        let reg = db.collection("users").document(userId)
            .collection("preferences").document("profile")
            .addSnapshotListener { snap, err in
                if err != nil { return }
                let data = snap?.data()
                let hand = (data?["shooterHandedness"] as? String)?
                    .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
                let units = (data?["measurementSystem"] as? String)?
                    .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
                DispatchQueue.main.async { onUpdate("\(hand)|\(units)") }
            }
        return { reg.remove() }
    }

    func saveShooterHandednessPref(userId: String, handednessKey: String, updatedAt: String) {
        guard let db = getDb(), !userId.isEmpty else { return }
        db.collection("users").document(userId)
            .collection("preferences").document("profile")
            .setData([
                "shooterHandedness": handednessKey,
                "updatedAt": updatedAt
            ], merge: true)
    }

    func saveMeasurementSystemPref(userId: String, systemKey: String, updatedAt: String) {
        guard let db = getDb(), !userId.isEmpty else { return }
        db.collection("users").document(userId)
            .collection("preferences").document("profile")
            .setData([
                "measurementSystem": systemKey,
                "updatedAt": updatedAt
            ], merge: true)
    }

    func subscribePartnerPreference(userId: String, onUpdate: @escaping (String) -> Void) -> () -> Void {
        guard let db = getDb(), !userId.isEmpty else { return {} }
        let reg = db.collection("users").document(userId)
            .collection("preferences").document("partner")
            .addSnapshotListener { snap, err in
                if err != nil { return }
                let raw = (snap?.data()?["partnerJson"] as? String)?
                    .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
                DispatchQueue.main.async { onUpdate(raw) }
            }
        return { reg.remove() }
    }

    func savePartnerPreference(
        userId: String,
        partnerJson: String,
        trialCode: String,
        trialEndsAt: String,
        updatedAt: String,
        onSuccess: @escaping () -> Void,
        onError: @escaping (String) -> Void
    ) {
        guard let db = getDb(), !userId.isEmpty else {
            DispatchQueue.main.async { onSuccess() }
            return
        }
        var payload: [String: Any] = [
            "partnerJson": partnerJson,
            "updatedAt": updatedAt
        ]
        if !trialCode.isEmpty { payload["partnerTrialCode"] = trialCode }
        if !trialEndsAt.isEmpty { payload["partnerTrialEndsAt"] = trialEndsAt }
        db.collection("users").document(userId)
            .collection("preferences").document("partner")
            .setData(payload, merge: true) { err in
                DispatchQueue.main.async {
                    if let err = err {
                        onError(err.localizedDescription)
                    } else {
                        onSuccess()
                    }
                }
            }
    }

    func fetchPartnerShop(code: String, onResult: @escaping (String) -> Void) {
        guard let db = getDb(), !code.isEmpty else {
            DispatchQueue.main.async { onResult("") }
            return
        }
        db.collection("partner_shops").document(code).getDocument { snap, _ in
            guard let snap = snap, snap.exists, let data = snap.data(), (data["active"] as? Bool) != false else {
                DispatchQueue.main.async { onResult("") }
                return
            }
            var obj: [String: Any] = [
                "code": ((data["code"] as? String)?.isEmpty == false ? (data["code"] as! String) : code),
                "name": (data["name"] as? String) ?? "",
                "city": (data["city"] as? String) ?? "",
                "tagline": (data["tagline"] as? String) ?? "",
                "trialDays": (data["trialDays"] as? NSNumber)?.intValue ?? 90,
                "active": (data["active"] as? Bool) ?? true
            ]
            if let phone = data["phone"] as? String { obj["phone"] = phone }
            if let address = data["address"] as? String { obj["address"] = address }
            if let website = data["website"] as? String { obj["website"] = website }
            if let mapsUrl = data["mapsUrl"] as? String { obj["mapsUrl"] = mapsUrl }
            let encoded = (try? JSONSerialization.data(withJSONObject: obj))
                .flatMap { String(data: $0, encoding: .utf8) } ?? ""
            DispatchQueue.main.async { onResult(encoded) }
        }
    }

    func recordPartnerRedemption(shopCode: String, redeemedDate: String, platform: String) {
        guard let db = getDb(), !shopCode.isEmpty, !redeemedDate.isEmpty else { return }
        let safePlatform = ["android", "ios", "web"].contains(platform.lowercased()) ? platform.lowercased() : "ios"
        db.collection("partner_redemptions").addDocument(data: [
            "shopCode": shopCode,
            "redeemedDate": redeemedDate,
            "platform": safePlatform
        ])
    }

    func fetchPhotoBlob(userId: String, photoId: String, onLoaded: @escaping (String) -> Void, onError: @escaping (String) -> Void) {
        guard let db = getDb() else {
            DispatchQueue.main.async { onLoaded("") }
            return
        }
        if photoId.isEmpty {
            DispatchQueue.main.async { onLoaded("") }
            return
        }
        db.collection("users").document(userId)
            .collection("session_photos").document(photoId)
            .getDocument { snap, err in
                DispatchQueue.main.async {
                    if let err = err {
                        onError(err.localizedDescription)
                    } else {
                        let dataUrl = (snap?.data()?["dataUrl"] as? String) ?? ""
                        onLoaded(dataUrl)
                    }
                }
            }
    }

    func removePhotoBlob(userId: String, photoId: String) {
        guard let db = getDb(), !photoId.isEmpty else { return }
        db.collection("users").document(userId)
            .collection("session_photos").document(photoId)
            .delete()
    }

    func subscribeMaintenanceLogs(userId: String, onUpdateJson: @escaping (String) -> Void, onError: @escaping (String) -> Void) -> () -> Void {
        guard let db = getDb() else { return {} }
        let reg = db.collection("users").document(userId).collection("maintenance_logs")
            .order(by: "serviceDate", descending: true)
            .addSnapshotListener(includeMetadataChanges: true) { [weak self] snap, err in
                guard let self else { return }
                if err != nil || snap == nil {
                    DispatchQueue.main.async { onError("Failed to sync maintenance logs.") }
                    return
                }
                self.emitSyncMeta(fromCache: snap!.metadata.isFromCache, hasPendingWrites: snap!.metadata.hasPendingWrites)
                let arr = snap!.documents.map { Self.docToJsonDict($0) }
                let json = Self.encodeJson(arr)
                DispatchQueue.main.async { onUpdateJson(json) }
            }
        return { reg.remove() }
    }

    func subscribeAmmoBuckets(userId: String, onUpdateJson: @escaping (String) -> Void, onError: @escaping (String) -> Void) -> () -> Void {
        guard let db = getDb() else { return {} }
        let reg = db.collection("users").document(userId).collection("ammo_buckets")
            .addSnapshotListener(includeMetadataChanges: true) { [weak self] snap, err in
                guard let self else { return }
                if err != nil || snap == nil {
                    DispatchQueue.main.async { onError("Failed to sync ammo inventory.") }
                    return
                }
                self.emitSyncMeta(fromCache: snap!.metadata.isFromCache, hasPendingWrites: snap!.metadata.hasPendingWrites)
                let arr = snap!.documents.map { Self.docToJsonDict($0) }
                let json = Self.encodeJson(arr)
                DispatchQueue.main.async { onUpdateJson(json) }
            }
        return { reg.remove() }
    }

    func saveAmmoBucket(
        userId: String,
        bucketJson: String,
        isNew: Bool,
        onSuccess: @escaping () -> Void,
        onError: @escaping (String) -> Void
    ) {
        guard let db = getDb() else { onError("Firestore unavailable"); return }
        guard var map = Self.parseJsonDict(bucketJson), let id = map["id"] as? String else {
            onError("Invalid ammo bucket payload.")
            return
        }
        if isNew || map["createdAt"] == nil { map["createdAt"] = FieldValue.serverTimestamp() }
        map["updatedAt"] = FieldValue.serverTimestamp()
        db.collection("users").document(userId).collection("ammo_buckets").document(id).setData(map) { err in
            DispatchQueue.main.async {
                if err != nil { onError("Failed to save ammo bucket.") } else { onSuccess() }
            }
        }
    }

    func deleteAmmoBucket(
        userId: String,
        bucketId: String,
        onSuccess: @escaping () -> Void,
        onError: @escaping (String) -> Void
    ) {
        guard let db = getDb() else { onError("Firestore unavailable"); return }
        db.collection("users").document(userId).collection("ammo_buckets").document(bucketId).delete { err in
            DispatchQueue.main.async {
                if err != nil { onError("Failed to delete ammo bucket.") } else { onSuccess() }
            }
        }
    }

    // MARK: - Ranges CRUD & Rename Cascade

    func saveRange(userId: String, rangeJson: String, isNew: Bool, onSuccess: @escaping () -> Void, onError: @escaping (String) -> Void) {
        guard let db = getDb() else { onError("Firestore unavailable"); return }
        guard let map = Self.parseJsonDict(rangeJson), let id = map["id"] as? String else {
            onError("Invalid range payload.")
            return
        }
        let isHome = (map["isHome"] as? Bool) == true || id == "home"
        let rawRadius = (map["radiusFeet"] as? NSNumber)?.int64Value ?? 500
        let radiusFeet = min(max(rawRadius, 100), 5000)

        var payload: [String: Any] = [
            "id": id,
            "name": map["name"] ?? NSNull(),
            "address": map["address"] ?? NSNull(),
            "latitude": map["latitude"] ?? NSNull(),
            "longitude": map["longitude"] ?? NSNull(),
            "radiusFeet": radiusFeet,
            "mapsUrl": map["mapsUrl"] ?? NSNull(),
            "isHome": isHome,
            "autoTrackEnabled": isHome ? false : ((map["autoTrackEnabled"] as? Bool) ?? true),
            "visitFee": isHome ? NSNull() : ((map["visitFee"] as? NSNumber).flatMap { $0.doubleValue >= 0 && $0.doubleValue <= 10000 ? $0.doubleValue : nil } ?? NSNull()),
            "notes": map["notes"] ?? NSNull(),
            "updatedAt": FieldValue.serverTimestamp()
        ]
        if isNew {
            payload["createdAt"] = FieldValue.serverTimestamp()
        }

        let ref = db.collection("users").document(userId).collection("ranges").document(id)
        let batch = db.batch()
        if isNew {
            batch.setData(payload, forDocument: ref)
        } else {
            batch.setData(payload, forDocument: ref, merge: true)
        }
        batch.commit { err in
            DispatchQueue.main.async {
                if err != nil { onError("Failed to save range.") } else { onSuccess() }
            }
        }
    }

    func deleteRange(userId: String, rangeId: String, onSuccess: @escaping () -> Void, onError: @escaping (String) -> Void) {
        guard let db = getDb() else { onError("Firestore unavailable"); return }
        if rangeId.isEmpty || rangeId == "home" {
            onError("The Home location cannot be deleted.")
            return
        }
        let ref = db.collection("users").document(userId).collection("ranges").document(rangeId)
        let batch = db.batch()
        batch.deleteDocument(ref)
        batch.commit { err in
            DispatchQueue.main.async {
                if err != nil { onError("Failed to delete range.") } else { onSuccess() }
            }
        }
    }

    func renameRangeSessionsBatch(
        userId: String,
        rangeId: String,
        newRangeName: String,
        sessionIdsJson: String,
        onSuccess: @escaping () -> Void,
        onError: @escaping (String) -> Void
    ) {
        guard let db = getDb() else { onError("Firestore unavailable"); return }
        let ids = Self.parseStringArray(sessionIdsJson).filter { !$0.isEmpty }
        if ids.isEmpty {
            DispatchQueue.main.async { onSuccess() }
            return
        }

        let sessionsCol = db.collection("users").document(userId).collection("sessions")
        let chunks = stride(from: 0, to: ids.count, by: 400).map { Array(ids[$0..<min($0 + 400, ids.count)]) }

        func commitNext(_ idx: Int) {
            if idx >= chunks.count {
                DispatchQueue.main.async { onSuccess() }
                return
            }
            let batch = db.batch()
            for sid in chunks[idx] {
                batch.updateData([
                    "rangeId": rangeId,
                    "location": newRangeName,
                    "updatedAt": FieldValue.serverTimestamp()
                ], forDocument: sessionsCol.document(sid))
            }
            batch.commit { err in
                if err != nil {
                    DispatchQueue.main.async { onError("Failed to update linked sessions.") }
                } else {
                    commitNext(idx + 1)
                }
            }
        }
        commitNext(0)
    }

    // MARK: - Address Search, Maps & Geofencing

    func searchAddress(query: String, onResultsJson: @escaping (String) -> Void, onError: @escaping (String) -> Void) {
        let trimmed = query.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty {
            DispatchQueue.main.async { onResultsJson("[]") }
            return
        }

        ioQueue.async {
            var combined: [[String: Any]] = []
            var seen = Set<String>()
            var hadSuccess = false

            func pushUnique(displayName: String, address: String, lat: Double, lon: Double) {
                let key = "\(Int(lat * 10000)),\(Int(lon * 10000))"
                if seen.insert(key).inserted {
                    combined.append([
                        "displayName": displayName,
                        "address": address,
                        "latitude": lat,
                        "longitude": lon
                    ])
                }
            }

            var allowed = CharacterSet.urlQueryAllowed
            allowed.remove(charactersIn: "&=+#")
            let encoded = trimmed.addingPercentEncoding(withAllowedCharacters: allowed) ?? trimmed

            // 1. Photon fuzzy POI + street search
            if let data = Self.httpGetSync("https://photon.komoot.io/api/?limit=6&lang=en&q=\(encoded)"),
               let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
               let features = root["features"] as? [[String: Any]] {
                hadSuccess = true
                for f in features {
                    guard let geom = f["geometry"] as? [String: Any],
                          let coords = geom["coordinates"] as? [Any],
                          coords.count >= 2,
                          let lon = (coords[0] as? NSNumber)?.doubleValue,
                          let lat = (coords[1] as? NSNumber)?.doubleValue else { continue }
                    let props = f["properties"] as? [String: Any] ?? [:]
                    let house = (props["housenumber"] as? String)?.trimmingCharacters(in: .whitespaces) ?? ""
                    let street = (props["street"] as? String)?.trimmingCharacters(in: .whitespaces) ?? ""
                    let city = ((props["city"] as? String) ?? (props["town"] as? String) ?? (props["village"] as? String) ?? "")
                        .trimmingCharacters(in: .whitespaces)
                    let state = (props["state"] as? String)?.trimmingCharacters(in: .whitespaces) ?? ""
                    let postcode = (props["postcode"] as? String)?.trimmingCharacters(in: .whitespaces) ?? ""
                    let streetLine = [house, street].filter { !$0.isEmpty }.joined(separator: " ")
                    let addr = [streetLine, city, state, postcode].filter { !$0.isEmpty }.joined(separator: ", ")
                    let rawName = (props["name"] as? String)?.trimmingCharacters(in: .whitespaces) ?? ""
                    let name = rawName.isEmpty ? (addr.isEmpty ? trimmed : addr) : rawName
                    pushUnique(displayName: name, address: addr.isEmpty ? name : addr, lat: lat, lon: lon)
                }
            }

            // 2. Nominatim fallback
            if combined.count < 3,
               let data = Self.httpGetSync("https://nominatim.openstreetmap.org/search?format=jsonv2&addressdetails=1&limit=5&q=\(encoded)"),
               let arr = try? JSONSerialization.jsonObject(with: data) as? [[String: Any]] {
                hadSuccess = true
                for obj in arr {
                    guard let latStr = obj["lat"] as? String, let lonStr = obj["lon"] as? String,
                          let lat = Double(latStr), let lon = Double(lonStr) else { continue }
                    let display = (obj["display_name"] as? String)?.trimmingCharacters(in: .whitespaces) ?? ""
                    let rawName = (obj["name"] as? String)?.trimmingCharacters(in: .whitespaces) ?? ""
                    let firstPart = display.components(separatedBy: ",").first?.trimmingCharacters(in: .whitespaces) ?? ""
                    let name = rawName.isEmpty ? (firstPart.isEmpty ? trimmed : firstPart) : rawName
                    pushUnique(displayName: name, address: display.isEmpty ? name : display, lat: lat, lon: lon)
                }
            }

            if !hadSuccess && combined.isEmpty {
                DispatchQueue.main.async {
                    onError("Address search unavailable offline. Paste a Google Maps link or use Current GPS.")
                }
            } else {
                let json = Self.encodeJson(Array(combined.prefix(6)))
                DispatchQueue.main.async { onResultsJson(json) }
            }
        }
    }

    func readLocalFlag(prefKey: String, defaultFlag: Bool) -> Bool {
        let defaults = UserDefaults.standard
        if defaults.object(forKey: "rv_flag_\(prefKey)") == nil {
            return defaultFlag
        }
        return defaults.bool(forKey: "rv_flag_\(prefKey)")
    }

    func writeLocalFlag(prefKey: String, flagValue: Bool) {
        UserDefaults.standard.set(flagValue, forKey: "rv_flag_\(prefKey)")
    }

    func readLocalText(prefKey: String, defaultText: String) -> String {
        return UserDefaults.standard.string(forKey: "rv_str_\(prefKey)") ?? defaultText
    }

    func writeLocalText(prefKey: String, textValue: String) {
        UserDefaults.standard.set(textValue, forKey: "rv_str_\(prefKey)")
    }

    func readDeviceLanguageCode() -> String {
        let preferred = Locale.preferredLanguages.first ?? Locale.current.identifier
        let code = preferred.split(whereSeparator: { $0 == "-" || $0 == "_" }).first.map(String.init) ?? "en"
        return code.lowercased()
    }

    func readDeviceRegionCode() -> String {
        if #available(iOS 16, *) {
            return Locale.current.region?.identifier.uppercased() ?? ""
        }
        return Locale.current.regionCode?.uppercased() ?? ""
    }

    func readDeviceMeasurementSystem() -> String {
        if #available(iOS 16, *) {
            let sys = Locale.current.measurementSystem
            if sys == .metric { return "metric" }
            if sys == .us || sys == .uk { return "imperial" }
            return ""
        }
        return Locale.current.usesMetricSystem ? "metric" : "imperial"
    }

    func findNearbyRanges(
        latitude: Double,
        longitude: Double,
        radiusMiles: Int32,
        onResultsJson: @escaping (String) -> Void,
        onError: @escaping (String) -> Void
    ) {
        let safeMiles = max(5, min(100, Int(radiusMiles)))
        let radiusMeters = Double(safeMiles) * 1609.344
        let origin = CLLocation(latitude: latitude, longitude: longitude)
        let region = MKCoordinateRegion(
            center: CLLocationCoordinate2D(latitude: latitude, longitude: longitude),
            latitudinalMeters: radiusMeters * 2.0,
            longitudinalMeters: radiusMeters * 2.0
        )

        let queries = ["shooting range", "rifle pistol range", "gun range", "rod and gun club", "gun club"]
        let group = DispatchGroup()
        let lock = NSLock()
        var candidates: [(dict: [String: Any], dist: Double)] = []
        var seenCoords = Set<String>()
        var seenNames = Set<String>()
        var hadSuccess = false

        func isExcluded(_ text: String) -> Bool {
            let l = text.lowercased()
            return l.contains("golf") || l.contains("driving range") || l.contains("archery") ||
                l.contains("paintball") || l.contains("airsoft") || l.contains("laser tag") ||
                l.contains("bb gun") || l.contains("pier") || l.contains("ruins") || l.contains("bocce")
        }

        for q in queries {
            group.enter()
            let req = MKLocalSearch.Request()
            req.naturalLanguageQuery = q
            req.region = region
            req.resultTypes = .pointOfInterest
            let search = MKLocalSearch(request: req)
            search.start { response, _ in
                defer { group.leave() }
                guard let items = response?.mapItems else { return }
                lock.lock()
                hadSuccess = true
                for item in items {
                    let name = (item.name ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                    if name.isEmpty || isExcluded(name) { continue }
                    let coord = item.placemark.coordinate
                    let distMi = origin.distance(from: CLLocation(latitude: coord.latitude, longitude: coord.longitude)) / 1609.344
                    if distMi > Double(safeMiles) { continue }

                    let coordKey = "\(Int(coord.latitude * 800)),\(Int(coord.longitude * 800))"
                    let nameKey = name.lowercased().filter { $0.isLetter || $0.isNumber }
                    if seenCoords.contains(coordKey) || (nameKey.count >= 5 && seenNames.contains(nameKey)) { continue }
                    seenCoords.insert(coordKey)
                    if nameKey.count >= 5 { seenNames.insert(nameKey) }

                    let pm = item.placemark
                    let street = [pm.subThoroughfare, pm.thoroughfare].compactMap { $0 }.joined(separator: " ")
                    let addrParts = [street, pm.locality ?? "", pm.administrativeArea ?? "", pm.postalCode ?? ""]
                        .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
                        .filter { !$0.isEmpty }
                    let address = addrParts.isEmpty
                        ? String(format: "%.4f, %.4f", coord.latitude, coord.longitude)
                        : addrParts.joined(separator: ", ")

                    let roundedDist = (distMi * 10.0).rounded() / 10.0
                    candidates.append((
                        dict: [
                            "displayName": name,
                            "address": address,
                            "latitude": coord.latitude,
                            "longitude": coord.longitude,
                            "distanceMiles": roundedDist
                        ],
                        dist: distMi
                    ))
                }
                lock.unlock()
            }
        }

        group.notify(queue: .main) {
            let sorted = candidates.sorted { $0.dist < $1.dist }.prefix(25).map { $0.dict }
            if !hadSuccess && sorted.isEmpty {
                onError("Could not search nearby ranges offline. Check your connection or add a range manually.")
            } else {
                onResultsJson(Self.encodeJson(Array(sorted)))
            }
        }
    }

    func openBrowserLink(targetUrl: String) {
        let lower = targetUrl.lowercased()
        guard lower.hasPrefix("https://") || lower.hasPrefix("http://") || lower.hasPrefix("tel:"),
              let url = URL(string: targetUrl) else { return }
        DispatchQueue.main.async {
            UIApplication.shared.open(url)
        }
    }

    // MARK: - RevenueCat Subscriptions & RangeVault Pro Entitlements

    private func readRevenueCatApiKey() -> String {
        let raw = (Bundle.main.object(forInfoDictionaryKey: "RevenueCatApiKey") as? String) ?? ""
        return raw.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    private func ensureRevenueCatConfigured() -> Bool {
        if rcConfigured { return true }
        let apiKey = readRevenueCatApiKey()
        guard !apiKey.isEmpty, !apiKey.hasPrefix("$(") else { return false }
        if !Purchases.isConfigured {
            Purchases.configure(withAPIKey: apiKey)
        }
        Purchases.shared.delegate = self
        rcConfigured = true
        return true
    }

    private func encodeEntitlementSnapshot(_ info: CustomerInfo?) -> String {
        guard let info = info else {
            return Self.encodeJson(["isActive": false])
        }
        let ent = info.entitlements["pro"]
        let isActive = ent?.isActive == true
        let prodId = (ent?.productIdentifier ?? "").lowercased()
        var dict: [String: Any] = ["isActive": isActive]
        if isActive {
            if prodId.contains("lifetime") {
                dict["activePlanLabel"] = "Lifetime Pro"
            } else if prodId.contains("annual") || prodId.contains("year") {
                dict["activePlanLabel"] = "Annual Pro"
            } else if prodId.contains("month") {
                dict["activePlanLabel"] = "Monthly Pro"
            } else {
                dict["activePlanLabel"] = "RangeVault Pro"
            }
        }
        if let exp = ent?.expirationDate {
            dict["expirationIso"] = ISO8601DateFormatter().string(from: exp)
        }
        if let mgmt = info.managementURL?.absoluteString {
            dict["managementUrl"] = mgmt
        }
        return Self.encodeJson(dict)
    }

    func purchases(_ purchases: Purchases, receivedUpdated customerInfo: CustomerInfo) {
        let payload = encodeEntitlementSnapshot(customerInfo)
        DispatchQueue.main.async { [weak self] in
            self?.rcEntitlementCallback?(payload)
        }
    }

    func billingConfigured() -> Bool {
        let key = readRevenueCatApiKey()
        return !key.isEmpty && !key.hasPrefix("$(")
    }

    func syncBillingAccount(userId: String, onEntitlementJson: @escaping (String) -> Void) {
        rcEntitlementCallback = onEntitlementJson
        guard ensureRevenueCatConfigured() else {
            DispatchQueue.main.async { onEntitlementJson("{\"isActive\":false}") }
            return
        }
        let cleanUid = userId.trimmingCharacters(in: .whitespacesAndNewlines)
        if cleanUid.isEmpty {
            rcLastUserId = nil
            if !Purchases.shared.isAnonymous {
                Purchases.shared.logOut { [weak self] info, _ in
                    let payload = self?.encodeEntitlementSnapshot(info) ?? "{\"isActive\":false}"
                    DispatchQueue.main.async { onEntitlementJson(payload) }
                }
            } else {
                DispatchQueue.main.async { onEntitlementJson("{\"isActive\":false}") }
            }
            return
        }
        if rcLastUserId == cleanUid { return }
        rcLastUserId = cleanUid
        Purchases.shared.logIn(cleanUid) { [weak self] info, _, _ in
            let payload = self?.encodeEntitlementSnapshot(info) ?? "{\"isActive\":false}"
            DispatchQueue.main.async { onEntitlementJson(payload) }
        }
    }

    func fetchPaywallPackages(onLoadedJson: @escaping (String) -> Void, onError: @escaping (String) -> Void) {
        guard ensureRevenueCatConfigured() else {
            DispatchQueue.main.async { onLoadedJson("[]") }
            return
        }
        Purchases.shared.getOfferings { [weak self] offerings, error in
            if let error = error {
                DispatchQueue.main.async { onError(error.localizedDescription) }
                return
            }
            let available = offerings?.current?.availablePackages ?? []
            var byId: [String: RevenueCat.Package] = [:]
            var items: [(Int, [String: Any])] = []
            for pkg in available {
                let planType: String
                let canonicalId: String
                let periodLabel: String
                let sortOrder: Int
                switch pkg.packageType {
                case .annual:
                    planType = "ANNUAL"
                    canonicalId = "rangevault_pro_annual"
                    periodLabel = "/ year"
                    sortOrder = 0
                case .monthly:
                    planType = "MONTHLY"
                    canonicalId = "rangevault_pro_monthly"
                    periodLabel = "/ month"
                    sortOrder = 1
                case .lifetime:
                    planType = "LIFETIME"
                    canonicalId = "rangevault_pro_lifetime"
                    periodLabel = "one-time"
                    sortOrder = 2
                default:
                    let lower = pkg.identifier.lowercased()
                    if lower.contains("annual") {
                        planType = "ANNUAL"; canonicalId = "rangevault_pro_annual"; periodLabel = "/ year"; sortOrder = 0
                    } else if lower.contains("monthly") {
                        planType = "MONTHLY"; canonicalId = "rangevault_pro_monthly"; periodLabel = "/ month"; sortOrder = 1
                    } else if lower.contains("lifetime") {
                        planType = "LIFETIME"; canonicalId = "rangevault_pro_lifetime"; periodLabel = "one-time"; sortOrder = 2
                    } else {
                        continue
                    }
                }
                byId[canonicalId] = pkg
                byId[pkg.identifier] = pkg
                let hasTrial = (planType == "ANNUAL") && (pkg.storeProduct.introductoryDiscount?.paymentMode == .freeTrial)
                var obj: [String: Any] = [
                    "id": canonicalId,
                    "planType": planType,
                    "priceString": pkg.storeProduct.localizedPriceString,
                    "billingPeriodLabel": periodLabel,
                    "hasFreeTrial": hasTrial
                ]
                if hasTrial {
                    obj["trialLabel"] = "Free trial"
                }
                if planType == "ANNUAL" {
                    obj["badgeText"] = "BEST VALUE"
                } else if planType == "LIFETIME" {
                    obj["badgeText"] = "NO SUBSCRIPTION"
                }
                items.append((sortOrder, obj))
            }
            self?.rcCachedPackages = byId
            let sorted = items.sorted { $0.0 < $1.0 }.map { $0.1 }
            let encoded = Self.encodeJson(sorted)
            DispatchQueue.main.async { onLoadedJson(encoded) }
        }
    }

    func purchasePaywallPackage(packageId: String, onSuccessJson: @escaping (String) -> Void, onError: @escaping (String) -> Void) {
        guard ensureRevenueCatConfigured() else {
            DispatchQueue.main.async { onError("App Store billing is not configured in this build yet.") }
            return
        }
        guard let pkg = rcCachedPackages[packageId] else {
            DispatchQueue.main.async { onError("Selected plan is still loading. Please try again.") }
            return
        }
        Purchases.shared.purchase(package: pkg) { [weak self] _, customerInfo, error, userCancelled in
            DispatchQueue.main.async {
                if userCancelled {
                    onError("Purchase cancelled.")
                } else if let error = error {
                    onError(error.localizedDescription)
                } else {
                    onSuccessJson(self?.encodeEntitlementSnapshot(customerInfo) ?? "{\"isActive\":false}")
                }
            }
        }
    }

    func restoreBillingPurchases(onSuccessJson: @escaping (String) -> Void, onError: @escaping (String) -> Void) {
        guard ensureRevenueCatConfigured() else {
            DispatchQueue.main.async { onSuccessJson("{\"isActive\":false}") }
            return
        }
        Purchases.shared.restorePurchases { [weak self] customerInfo, error in
            DispatchQueue.main.async {
                if let error = error {
                    onError(error.localizedDescription)
                } else {
                    onSuccessJson(self?.encodeEntitlementSnapshot(customerInfo) ?? "{\"isActive\":false}")
                }
            }
        }
    }

    func openSubscriptionSettings() {
        openBrowserLink(targetUrl: "https://apps.apple.com/account/subscriptions")
    }

    func fetchCurrentLocation(onLocationJson: @escaping (String) -> Void, onError: @escaping (String) -> Void) {
        IosGeofenceManager.shared.fetchCurrentLocation(
            onLocation: { lat, lng in
                onLocationJson(Self.encodeJson(["lat": lat, "lng": lng]))
            },
            onError: onError
        )
    }

    func readGeofenceStatusJson() -> String {
        return IosGeofenceManager.shared.readStatusJson()
    }

    func requestGeofencePermissions(onUpdatedJson: @escaping (String) -> Void) {
        IosGeofenceManager.shared.requestPermissions(onUpdatedJson: onUpdatedJson)
    }

    func syncGeofences(
        userId: String,
        rangesJson: String,
        defaultFirearmId: String?,
        defaultFirearmName: String?,
        onSyncedJson: @escaping (String) -> Void
    ) {
        IosGeofenceManager.shared.syncGeofences(
            userId: userId,
            rangesJson: rangesJson,
            defaultFirearmId: defaultFirearmId,
            defaultFirearmName: defaultFirearmName,
            onSyncedJson: onSyncedJson
        )
    }

    func setPendingOpenSessionId(_ sessionId: String) {
        DispatchQueue.main.async {
            self.pendingOpenSessionId = sessionId
            if let listener = self.pendingOpenSessionListener {
                listener(sessionId)
            }
        }
    }

    func consumePendingOpenSessionId() -> String? {
        let current = pendingOpenSessionId
        pendingOpenSessionId = nil
        return current
    }

    func observePendingOpenSession(onSessionId: @escaping (String) -> Void) {
        DispatchQueue.main.async {
            self.pendingOpenSessionListener = onSessionId
            if let existing = self.pendingOpenSessionId, !existing.isEmpty {
                onSessionId(existing)
            }
        }
    }

    func syncUnfilledVisitNotifications(unfilledJson: String) {
        IosGeofenceManager.shared.syncUnfilledVisitNotifications(unfilledJson: unfilledJson)
    }

    // MARK: - Firearms, Sessions, Maintenance & Import Batches

    func saveFirearm(
        userId: String,
        firearmJson: String,
        baselineDelta: Int32,
        isNew: Bool,
        onSuccess: @escaping () -> Void,
        onError: @escaping (String) -> Void
    ) {
        guard let db = getDb() else { onError("Firestore unavailable"); return }
        guard var map = Self.parseJsonDict(firearmJson), let id = map["id"] as? String else {
            onError("Invalid firearm payload.")
            return
        }
        let isActive = (map["isActive"] as? Bool) ?? true
        let isDefault = ((map["isDefault"] as? Bool) ?? false) && isActive
        let isBorrowedOrRented = (map["isBorrowedOrRented"] as? Bool) ?? false
        let firearmType = (map["firearmType"] as? String).flatMap { $0.isEmpty ? nil : $0 } ?? "PISTOL"
        let ref = db.collection("users").document(userId).collection("firearms").document(id)
        let batch = db.batch()

        if isNew {
            map["isDefault"] = isDefault
            map["isBorrowedOrRented"] = isBorrowedOrRented
            map["firearmType"] = firearmType
            map["createdAt"] = FieldValue.serverTimestamp()
            map["updatedAt"] = FieldValue.serverTimestamp()
            batch.setData(map, forDocument: ref)
        } else {
            var updatePayload: [String: Any] = [
                "name": map["name"] ?? NSNull(),
                "manufacturer": map["manufacturer"] ?? NSNull(),
                "model": map["model"] ?? NSNull(),
                "caliber": map["caliber"] ?? NSNull(),
                "firearmType": firearmType,
                "baselineRounds": map["baselineRounds"] ?? Int64(0),
                "cleaningIntervalRounds": map["cleaningIntervalRounds"] ?? Int64(500),
                "attachmentsConfig": map["attachmentsConfig"] ?? [String: Any](),
                "dryFireClickProfile": map["dryFireClickProfile"] ?? NSNull(),
                "isActive": isActive,
                "isDefault": isDefault,
                "isBorrowedOrRented": isBorrowedOrRented,
                "updatedAt": FieldValue.serverTimestamp()
            ]
            if baselineDelta != 0 {
                updatePayload["lifetimeRounds"] = FieldValue.increment(Int64(baselineDelta))
            }
            batch.updateData(updatePayload, forDocument: ref)
        }

        batch.commit { err in
            DispatchQueue.main.async {
                if err != nil { onError("Failed to save firearm.") } else { onSuccess() }
            }
        }
    }

    func setDefaultFirearmBatch(
        userId: String,
        firearmId: String,
        previousDefaultIdsJson: String,
        onSuccess: @escaping () -> Void,
        onError: @escaping (String) -> Void
    ) {
        guard let db = getDb() else { onError("Firestore unavailable"); return }
        let prevIds = Self.parseStringArray(previousDefaultIdsJson)
        let firearmsCol = db.collection("users").document(userId).collection("firearms")
        let batch = db.batch()

        for prevId in prevIds where !prevId.isEmpty && prevId != firearmId {
            batch.updateData([
                "isDefault": false,
                "updatedAt": FieldValue.serverTimestamp()
            ], forDocument: firearmsCol.document(prevId))
        }
        if !firearmId.isEmpty {
            batch.updateData([
                "isDefault": true,
                "updatedAt": FieldValue.serverTimestamp()
            ], forDocument: firearmsCol.document(firearmId))
        }

        batch.commit { err in
            DispatchQueue.main.async {
                if err != nil { onError("Failed to update default firearm.") } else { onSuccess() }
            }
        }
    }

    func saveSessionBatch(
        userId: String,
        sessionJson: String,
        roundDeltasJson: String,
        isNew: Bool,
        onSuccess: @escaping () -> Void,
        onError: @escaping (String) -> Void
    ) {
        guard let db = getDb() else { onError("Firestore unavailable"); return }
        guard var sessionMap = Self.parseJsonDict(sessionJson), let id = sessionMap["id"] as? String else {
            onError("Invalid session payload.")
            return
        }
        let deltas = Self.parseRoundDeltas(roundDeltasJson)

        // Strip transient localPreviewUrl before persisting to Firestore
        if let rawPhotos = sessionMap["photos"] as? [[String: Any]] {
            sessionMap["photos"] = rawPhotos.map { photo -> [String: Any] in
                var copy = photo
                copy.removeValue(forKey: "localPreviewUrl")
                return copy
            }
        }

        sessionMap["updatedAt"] = FieldValue.serverTimestamp()
        if isNew {
            sessionMap["createdAt"] = FieldValue.serverTimestamp()
        }

        let userDoc = db.collection("users").document(userId)
        let batch = db.batch()
        let sessionRef = userDoc.collection("sessions").document(id)
        if isNew {
            batch.setData(sessionMap, forDocument: sessionRef)
        } else {
            batch.setData(sessionMap, forDocument: sessionRef, merge: true)
        }

        for (firearmId, deltaPair) in deltas where deltaPair.0 != 0 || deltaPair.1 != 0 {
            let fRef = userDoc.collection("firearms").document(firearmId)
            var updates: [String: Any] = ["updatedAt": FieldValue.serverTimestamp()]
            if deltaPair.0 != 0 { updates["lifetimeRounds"] = FieldValue.increment(deltaPair.0) }
            if deltaPair.1 != 0 { updates["roundsSinceCleaning"] = FieldValue.increment(deltaPair.1) }
            batch.updateData(updates, forDocument: fRef)
        }

        let needsReviewFalse = (sessionMap["needsReview"] as? Bool) == false
        let isActiveFalse = (sessionMap["isActiveVisit"] as? Bool) == false

        batch.commit { err in
            DispatchQueue.main.async {
                if err != nil {
                    onError("Failed to save session.")
                } else {
                    if needsReviewFalse {
                        IosGeofenceManager.shared.markVisitReviewedLocally(sessionId: id)
                    }
                    if isActiveFalse {
                        IosGeofenceManager.shared.markVisitFinishedLocally(sessionId: id, manuallyStopped: true)
                    }
                    onSuccess()
                }
            }
        }
    }

    func deleteSessionBatch(
        userId: String,
        sessionId: String,
        roundDeltasJson: String,
        photoStoragePathsJson: String,
        onSuccess: @escaping () -> Void,
        onError: @escaping (String) -> Void
    ) {
        guard let db = getDb() else { onError("Firestore unavailable"); return }
        let deltas = Self.parseRoundDeltas(roundDeltasJson)
        let userDoc = db.collection("users").document(userId)
        let batch = db.batch()
        batch.deleteDocument(userDoc.collection("sessions").document(sessionId))

        for (firearmId, deltaPair) in deltas where deltaPair.0 != 0 || deltaPair.1 != 0 {
            let fRef = userDoc.collection("firearms").document(firearmId)
            var updates: [String: Any] = ["updatedAt": FieldValue.serverTimestamp()]
            if deltaPair.0 != 0 { updates["lifetimeRounds"] = FieldValue.increment(deltaPair.0) }
            if deltaPair.1 != 0 { updates["roundsSinceCleaning"] = FieldValue.increment(deltaPair.1) }
            batch.updateData(updates, forDocument: fRef)
        }

        batch.commit { err in
            DispatchQueue.main.async {
                if err != nil {
                    onError("Failed to delete session.")
                } else {
                    IosGeofenceManager.shared.markVisitFinishedLocally(sessionId: sessionId, manuallyStopped: true)
                    onSuccess()
                }
            }
        }
    }

    func saveMaintenanceBatch(
        userId: String,
        logJson: String,
        isNew: Bool,
        updatedRoundsSinceCleaning: Int32,
        onSuccess: @escaping () -> Void,
        onError: @escaping (String) -> Void
    ) {
        guard let db = getDb() else { onError("Firestore unavailable"); return }
        guard var logMap = Self.parseJsonDict(logJson), let id = logMap["id"] as? String else {
            onError("Invalid maintenance payload.")
            return
        }
        let firearmId = logMap["firearmId"] as? String
        if isNew || logMap["createdAt"] == nil {
            logMap["createdAt"] = FieldValue.serverTimestamp()
        }
        logMap["updatedAt"] = FieldValue.serverTimestamp()

        let userDoc = db.collection("users").document(userId)
        let batch = db.batch()
        batch.setData(logMap, forDocument: userDoc.collection("maintenance_logs").document(id))
        if updatedRoundsSinceCleaning >= 0, let fId = firearmId, !fId.isEmpty {
            batch.updateData([
                "roundsSinceCleaning": Int64(updatedRoundsSinceCleaning),
                "updatedAt": FieldValue.serverTimestamp()
            ], forDocument: userDoc.collection("firearms").document(fId))
        }

        batch.commit { err in
            DispatchQueue.main.async {
                if err != nil { onError("Failed to save maintenance.") } else { onSuccess() }
            }
        }
    }

    func deleteMaintenanceBatch(
        userId: String,
        logId: String,
        firearmId: String,
        updatedRoundsSinceCleaning: Int32,
        onSuccess: @escaping () -> Void,
        onError: @escaping (String) -> Void
    ) {
        guard let db = getDb() else { onError("Firestore unavailable"); return }
        let userDoc = db.collection("users").document(userId)
        let batch = db.batch()
        batch.deleteDocument(userDoc.collection("maintenance_logs").document(logId))
        if updatedRoundsSinceCleaning >= 0, !firearmId.isEmpty {
            batch.updateData([
                "roundsSinceCleaning": Int64(updatedRoundsSinceCleaning),
                "updatedAt": FieldValue.serverTimestamp()
            ], forDocument: userDoc.collection("firearms").document(firearmId))
        }

        batch.commit { err in
            DispatchQueue.main.async {
                if err != nil { onError("Failed to delete maintenance.") } else { onSuccess() }
            }
        }
    }

    func commitImportChunk(
        userId: String,
        firearmsJson: String,
        sessionsJson: String,
        roundIncrementsJson: String,
        onSuccess: @escaping () -> Void,
        onError: @escaping (String) -> Void
    ) {
        guard let db = getDb() else { onError("Firestore unavailable"); return }
        let firearms = Self.parseDictArray(firearmsJson)
        let sessions = Self.parseDictArray(sessionsJson)
        var increments = Self.parseIntDeltas(roundIncrementsJson)

        let userDoc = db.collection("users").document(userId)
        let batch = db.batch()

        for var f in firearms {
            guard let id = f["id"] as? String else { continue }
            let initialDelta = increments.removeValue(forKey: id) ?? 0
            let baseline = (f["baselineRounds"] as? NSNumber)?.int64Value ?? 0
            f["lifetimeRounds"] = baseline + initialDelta
            f["roundsSinceCleaning"] = initialDelta
            f["createdAt"] = FieldValue.serverTimestamp()
            f["updatedAt"] = FieldValue.serverTimestamp()
            batch.setData(f, forDocument: userDoc.collection("firearms").document(id))
        }

        for var s in sessions {
            guard let id = s["id"] as? String else { continue }
            s["createdAt"] = FieldValue.serverTimestamp()
            s["updatedAt"] = FieldValue.serverTimestamp()
            batch.setData(s, forDocument: userDoc.collection("sessions").document(id))
        }

        for (firearmId, delta) in increments where delta != 0 {
            batch.updateData([
                "lifetimeRounds": FieldValue.increment(delta),
                "roundsSinceCleaning": FieldValue.increment(delta),
                "updatedAt": FieldValue.serverTimestamp()
            ], forDocument: userDoc.collection("firearms").document(firearmId))
        }

        batch.commit { err in
            DispatchQueue.main.async {
                if err != nil { onError("Failed to commit CSV import batch.") } else { onSuccess() }
            }
        }
    }

    // MARK: - Utilities

    private static func topViewController() -> UIViewController? {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        let activeScene = scenes.first { $0.activationState == .foregroundActive } ?? scenes.first
        let keyWindow = activeScene?.windows.first { $0.isKeyWindow } ?? activeScene?.windows.first
        var top = keyWindow?.rootViewController
        while let presented = top?.presentedViewController {
            top = presented
        }
        return top
    }

    private static func httpGetSync(_ urlString: String) -> Data? {
        guard let url = URL(string: urlString) else { return nil }
        var req = URLRequest(url: url, timeoutInterval: 10)
        req.httpMethod = "GET"
        req.setValue("application/json", forHTTPHeaderField: "Accept")
        req.setValue("RangeVault-iOS/2.1 (https://range-vault.web.app)", forHTTPHeaderField: "User-Agent")

        let sem = DispatchSemaphore(value: 0)
        var resultData: Data?
        URLSession.shared.dataTask(with: req) { data, response, _ in
            if let http = response as? HTTPURLResponse, (200...299).contains(http.statusCode) {
                resultData = data
            }
            sem.signal()
        }.resume()
        _ = sem.wait(timeout: .now() + 11)
        return resultData
    }

    private static func parseJsonDict(_ raw: String) -> [String: Any]? {
        guard let data = raw.data(using: .utf8) else { return nil }
        return (try? JSONSerialization.jsonObject(with: data)) as? [String: Any]
    }

    private static func parseDictArray(_ raw: String) -> [[String: Any]] {
        guard let data = raw.data(using: .utf8) else { return [] }
        return ((try? JSONSerialization.jsonObject(with: data)) as? [[String: Any]]) ?? []
    }

    private static func parseStringArray(_ raw: String) -> [String] {
        guard let data = raw.data(using: .utf8) else { return [] }
        return ((try? JSONSerialization.jsonObject(with: data)) as? [String]) ?? []
    }

    private static func parseIntDeltas(_ raw: String) -> [String: Int64] {
        guard let dict = parseJsonDict(raw.isEmpty ? "{}" : raw) else { return [:] }
        var result: [String: Int64] = [:]
        for (k, v) in dict {
            if let num = v as? NSNumber {
                result[k] = num.int64Value
            }
        }
        return result
    }

    private static func parseRoundDeltas(_ raw: String) -> [String: (Int64, Int64)] {
        guard let dict = parseJsonDict(raw.isEmpty ? "{}" : raw) else { return [:] }
        var result: [String: (Int64, Int64)] = [:]
        for (k, v) in dict {
            if let num = v as? NSNumber {
                let d = num.int64Value
                result[k] = (d, d)
            } else if let obj = v as? [String: Any] {
                let lifetime = (obj["lifetime"] as? NSNumber)?.int64Value ?? 0
                let cleaning = (obj["cleaning"] as? NSNumber)?.int64Value ?? 0
                result[k] = (lifetime, cleaning)
            }
        }
        return result
    }

    private static func docToJsonDict(_ doc: QueryDocumentSnapshot) -> [String: Any] {
        var dict = convertFirestoreMap(doc.data())
        dict["id"] = doc.documentID
        return dict
    }

    private static func convertFirestoreMap(_ map: [String: Any]) -> [String: Any] {
        var out: [String: Any] = [:]
        for (k, v) in map {
            out[k] = convertFirestoreValue(v)
        }
        return out
    }

    private static func convertFirestoreValue(_ value: Any) -> Any {
        if let ts = value as? Timestamp {
            return IosGeofenceManager.formatIsoTimestamp(ts.dateValue())
        }
        if let date = value as? Date {
            return IosGeofenceManager.formatIsoTimestamp(date)
        }
        if let arr = value as? [Any] {
            return arr.map { convertFirestoreValue($0) }
        }
        if let map = value as? [String: Any] {
            return convertFirestoreMap(map)
        }
        if value is String || value is NSNumber || value is NSNull {
            return value
        }
        return String(describing: value)
    }

    private static func encodeJson(_ object: Any) -> String {
        guard JSONSerialization.isValidJSONObject(object),
              let data = try? JSONSerialization.data(withJSONObject: object),
              let str = String(data: data, encoding: .utf8) else {
            return "{}"
        }
        return str
    }

    func callParseAmmoAi(
        requestJson: String,
        onSuccess: @escaping (String) -> Void,
        onError: @escaping (KotlinInt, String) -> Void
    ) {
        guard let user = Auth.auth().currentUser else {
            DispatchQueue.main.async { onError(KotlinInt(int: 401), "Sign in required for Smart AI parsing.") }
            return
        }
        user.getIDToken { token, err in
            guard let idToken = token, err == nil else {
                DispatchQueue.main.async {
                    onError(KotlinInt(int: 401), err?.localizedDescription ?? "Sign in required for Smart AI parsing.")
                }
                return
            }
            guard let url = URL(string: "https://us-central1-range-vault.cloudfunctions.net/parseAmmoText") else {
                DispatchQueue.main.async { onError(KotlinInt(int: 500), "Invalid endpoint URL.") }
                return
            }
            var req = URLRequest(url: url, timeoutInterval: 25)
            req.httpMethod = "POST"
            req.setValue("application/json; charset=UTF-8", forHTTPHeaderField: "Content-Type")
            req.setValue("Bearer \(idToken)", forHTTPHeaderField: "Authorization")
            req.httpBody = requestJson.data(using: .utf8)
            URLSession.shared.dataTask(with: req) { data, response, netErr in
                if let netErr {
                    DispatchQueue.main.async { onError(KotlinInt(int: 0), netErr.localizedDescription) }
                    return
                }
                let code = (response as? HTTPURLResponse)?.statusCode ?? 0
                let body = data.flatMap { String(data: $0, encoding: .utf8) } ?? ""
                DispatchQueue.main.async {
                    if (200...299).contains(code) {
                        onSuccess(body)
                    } else {
                        onError(KotlinInt(int: Int32(code)), body.isEmpty ? "HTTP \(code)" : body)
                    }
                }
            }.resume()
        }
    }

    func callReportAmmoParse(
        requestJson: String,
        onSuccess: @escaping () -> Void,
        onError: @escaping (String) -> Void
    ) {
        guard let user = Auth.auth().currentUser else {
            DispatchQueue.main.async { onError("Sign in required.") }
            return
        }
        user.getIDToken { token, err in
            guard let idToken = token, err == nil else {
                DispatchQueue.main.async { onError(err?.localizedDescription ?? "Sign in required.") }
                return
            }
            guard let url = URL(string: "https://us-central1-range-vault.cloudfunctions.net/reportAmmoParse") else {
                DispatchQueue.main.async { onError("Invalid endpoint URL.") }
                return
            }
            var req = URLRequest(url: url, timeoutInterval: 15)
            req.httpMethod = "POST"
            req.setValue("application/json; charset=UTF-8", forHTTPHeaderField: "Content-Type")
            req.setValue("Bearer \(idToken)", forHTTPHeaderField: "Authorization")
            req.httpBody = requestJson.data(using: .utf8)
            URLSession.shared.dataTask(with: req) { _, response, netErr in
                if let netErr {
                    DispatchQueue.main.async { onError(netErr.localizedDescription) }
                    return
                }
                let code = (response as? HTTPURLResponse)?.statusCode ?? 0
                DispatchQueue.main.async {
                    if (200...299).contains(code) {
                        onSuccess()
                    } else {
                        onError("HTTP \(code)")
                    }
                }
            }.resume()
        }
    }
}
