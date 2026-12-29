import Foundation
import UIKit
import CoreLocation
import UserNotifications
import FirebaseCore
import FirebaseAuth
import FirebaseFirestore

/// Manages iOS CoreLocation 500-ft circular geofences (up to Apple's 20-region limit) with:
/// - Smart 3-minute drive-by filter: captures exact arrival timestamp on entry, schedules the
///   "Recording: [Range] · started H:MM PM" notification at +3 min, and auto-discards untouched
///   visits shorter than 3 minutes on exit.
/// - 15-minute brief-departure merge (re-entering the same range resumes the same session).
/// - 30-minute cooldown after manually tapping "Stop Clock".
/// - Offline-first Firestore writes (queued locally inside indoor bays with no signal).
/// - Single summary notification for multiple unfilled range visits, or quiet saved confirmation
///   if the visit was already filled in at the range.
final class IosGeofenceManager: NSObject, CLLocationManagerDelegate, UNUserNotificationCenterDelegate {
    static let shared = IosGeofenceManager()

    static let openSessionUserInfoKey = "rangevault_open_session_id"
    static let openUnfilledQueueToken = "__UNFILLED_QUEUE__"

    private let defaults = UserDefaults.standard
    private let locationManager = CLLocationManager()

    private let keyUserId = "rv_geo_user_id"
    private let keyRangesJson = "rv_geo_ranges_json"
    private let keyDefaultFirearmId = "rv_geo_default_firearm_id"
    private let keyDefaultFirearmName = "rv_geo_default_firearm_name"
    private let keyActiveVisits = "rv_geo_active_visits_json"
    private let keyRecentlyEnded = "rv_geo_recently_ended_json"
    private let keyUnfilledVisits = "rv_geo_unfilled_visits_json"
    private let keyReviewedIds = "rv_geo_reviewed_ids_json"

    private let dwellSeconds: TimeInterval = 3 * 60
    private let reentryMergeSeconds: TimeInterval = 15 * 60
    private let manualStopCooldownSeconds: TimeInterval = 30 * 60

    private let unfilledSummaryNotifId = "rv_unfilled_summary"
    private let quietSavedNotifId = "rv_quiet_saved"

    private var hasNotificationPermission: Bool = true
    private var pendingPermissionCallback: ((String) -> Void)?
    private var pendingGpsCallbacks: [(onSuccess: (Double, Double) -> Void, onError: (String) -> Void)] = []

    private struct StoredRange: Codable {
        let id: String
        let name: String
        let latitude: Double?
        let longitude: Double?
        let radiusFeet: Int?
        let isHome: Bool?
        let autoTrackEnabled: Bool?
    }

    private struct ActiveVisitRecord: Codable {
        let sessionId: String
        let rangeId: String
        let rangeName: String
        let startedAt: String
    }

    private struct RecentlyEndedRecord: Codable {
        let sessionId: String
        let rangeId: String
        let rangeName: String
        let startedAt: String
        let endedAt: String
        let manuallyStopped: Bool
    }

    struct UnfilledVisitSummary: Codable {
        let sessionId: String
        let rangeName: String
        let durationMinutes: Int
    }

    private override init() {
        super.init()
        locationManager.delegate = self
        locationManager.desiredAccuracy = kCLLocationAccuracyHundredMeters
    }

    func bootstrap() {
        refreshNotificationPermissionState(completion: nil)
    }

    // MARK: - Status & Permissions

    func readStatusJson() -> String {
        let auth = locationManager.authorizationStatus
        let fg = (auth == .authorizedWhenInUse || auth == .authorizedAlways)
        let bg = (auth == .authorizedAlways)
        let monitoredCount = (fg && bg) ? locationManager.monitoredRegions.count : 0

        let dict: [String: Any] = [
            "supported": true,
            "hasForegroundPermission": fg,
            "hasBackgroundPermission": bg,
            "hasNotificationPermission": hasNotificationPermission,
            "activeGeofenceCount": monitoredCount
        ]
        return Self.encodeJsonObject(dict)
    }

    func requestPermissions(onUpdatedJson: @escaping (String) -> Void) {
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound, .badge]) { granted, _ in
            DispatchQueue.main.async {
                self.hasNotificationPermission = granted
                let auth = self.locationManager.authorizationStatus
                switch auth {
                case .notDetermined:
                    self.pendingPermissionCallback = onUpdatedJson
                    self.locationManager.requestWhenInUseAuthorization()
                case .authorizedWhenInUse:
                    self.pendingPermissionCallback = onUpdatedJson
                    self.locationManager.requestAlwaysAuthorization()
                    // iOS only shows the upgrade prompt once; return current status cleanly after a short beat if OS didn't present UI
                    DispatchQueue.main.asyncAfter(deadline: .now() + 1.0) {
                        if let cb = self.pendingPermissionCallback {
                            self.pendingPermissionCallback = nil
                            self.reregisterFromDefaults()
                            cb(self.readStatusJson())
                        }
                    }
                case .denied, .restricted:
                    if let url = URL(string: UIApplication.openSettingsURLString) {
                        UIApplication.shared.open(url)
                    }
                    onUpdatedJson(self.readStatusJson())
                case .authorizedAlways:
                    self.reregisterFromDefaults()
                    onUpdatedJson(self.readStatusJson())
                @unknown default:
                    onUpdatedJson(self.readStatusJson())
                }
            }
        }
    }

    func fetchCurrentLocation(
        onLocation: @escaping (Double, Double) -> Void,
        onError: @escaping (String) -> Void
    ) {
        DispatchQueue.main.async {
            let auth = self.locationManager.authorizationStatus
            if auth == .denied || auth == .restricted {
                onError("Location permission is denied. Enable Location for RangeVault in iOS Settings.")
                return
            }
            self.pendingGpsCallbacks.append((onLocation, onError))
            if auth == .notDetermined {
                self.locationManager.requestWhenInUseAuthorization()
            } else {
                self.locationManager.desiredAccuracy = kCLLocationAccuracyBest
                self.locationManager.requestLocation()
            }
        }
    }

    // MARK: - Geofence Sync & Clear

    func syncGeofences(
        userId: String,
        rangesJson: String,
        defaultFirearmId: String?,
        defaultFirearmName: String?,
        onSyncedJson: @escaping (String) -> Void
    ) {
        defaults.set(userId, forKey: keyUserId)
        defaults.set(rangesJson, forKey: keyRangesJson)
        defaults.set(defaultFirearmId, forKey: keyDefaultFirearmId)
        defaults.set(defaultFirearmName, forKey: keyDefaultFirearmName)

        refreshNotificationPermissionState {
            DispatchQueue.main.async {
                self.reregisterFromDefaults()
                onSyncedJson(self.readStatusJson())
            }
        }
    }

    func clearAllGeofences() {
        for region in locationManager.monitoredRegions {
            locationManager.stopMonitoring(for: region)
        }
        let activeMap = loadActiveVisits()
        let notifIds = activeMap.keys.map { activeNotificationId(for: $0) } + [unfilledSummaryNotifId, quietSavedNotifId]
        let center = UNUserNotificationCenter.current()
        center.removePendingNotificationRequests(withIdentifiers: notifIds)
        center.removeDeliveredNotifications(withIdentifiers: notifIds)

        defaults.removeObject(forKey: keyUserId)
        defaults.removeObject(forKey: keyRangesJson)
        defaults.removeObject(forKey: keyDefaultFirearmId)
        defaults.removeObject(forKey: keyDefaultFirearmName)
        defaults.removeObject(forKey: keyActiveVisits)
        defaults.removeObject(forKey: keyRecentlyEnded)
        defaults.removeObject(forKey: keyUnfilledVisits)
        defaults.removeObject(forKey: keyReviewedIds)
    }

    private func reregisterFromDefaults() {
        for region in locationManager.monitoredRegions {
            locationManager.stopMonitoring(for: region)
        }
        let auth = locationManager.authorizationStatus
        guard auth == .authorizedAlways else { return }

        let ranges = loadStoredRanges()
            .filter { ($0.isHome ?? false) == false && ($0.autoTrackEnabled ?? true) && $0.latitude != nil && $0.longitude != nil }
            .prefix(20) // Apple CoreLocation hard limit: 20 monitored regions

        for range in ranges {
            guard let lat = range.latitude, let lng = range.longitude else { continue }
            let feet = min(max(range.radiusFeet ?? 500, 100), 5000)
            let meters = min(max(Double(feet) * 0.3048, 30.0), locationManager.maximumRegionMonitoringDistance)
            let region = CLCircularRegion(
                center: CLLocationCoordinate2D(latitude: lat, longitude: lng),
                radius: meters,
                identifier: range.id
            )
            region.notifyOnEntry = true
            region.notifyOnExit = true
            locationManager.startMonitoring(for: region)
        }
    }

    // MARK: - CLLocationManagerDelegate

    func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        let auth = manager.authorizationStatus
        if auth == .authorizedWhenInUse || auth == .authorizedAlways {
            if !pendingGpsCallbacks.isEmpty {
                manager.desiredAccuracy = kCLLocationAccuracyBest
                manager.requestLocation()
            }
        } else if auth == .denied || auth == .restricted {
            let cbs = pendingGpsCallbacks
            pendingGpsCallbacks.removeAll()
            cbs.forEach { $0.onError("Location permission denied.") }
        }

        if let cb = pendingPermissionCallback {
            if auth == .authorizedWhenInUse {
                // Step 2: immediately upgrade to Always so background geofencing works
                manager.requestAlwaysAuthorization()
                return
            }
            pendingPermissionCallback = nil
            reregisterFromDefaults()
            cb(readStatusJson())
        } else if auth == .authorizedAlways {
            reregisterFromDefaults()
        }
    }

    func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        guard let loc = locations.last else { return }
        let cbs = pendingGpsCallbacks
        pendingGpsCallbacks.removeAll()
        cbs.forEach { $0.onSuccess(loc.coordinate.latitude, loc.coordinate.longitude) }
    }

    func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {
        let cbs = pendingGpsCallbacks
        pendingGpsCallbacks.removeAll()
        cbs.forEach { $0.onError("Could not read GPS location: \(error.localizedDescription)") }
    }

    func locationManager(_ manager: CLLocationManager, didEnterRegion region: CLRegion) {
        guard let range = loadStoredRanges().first(where: { $0.id == region.identifier }) else { return }
        handleArrival(range: range)
    }

    func locationManager(_ manager: CLLocationManager, didExitRegion region: CLRegion) {
        guard let range = loadStoredRanges().first(where: { $0.id == region.identifier }) else { return }
        handleDeparture(range: range)
    }

    // MARK: - Arrival & Departure State Machine

    private func handleArrival(range: StoredRange) {
        guard let uid = resolveUserId(), let db = resolveFirestore() else { return }

        var activeMap = loadActiveVisits()
        if let existing = activeMap[range.id] {
            scheduleRecordingNotification(rangeName: range.name, rangeId: range.id, sessionId: existing.sessionId, startedAtIso: existing.startedAt, delaySeconds: 1)
            return
        }

        let now = Date()
        var recentMap = loadRecentlyEnded()
        if let recent = recentMap[range.id], let endedDate = Self.parseIsoDate(recent.endedAt) {
            let secondsSinceEnd = now.timeIntervalSince(endedDate)
            if recent.manuallyStopped && secondsSinceEnd >= 0 && secondsSinceEnd <= manualStopCooldownSeconds {
                return
            }
            if !recent.manuallyStopped && secondsSinceEnd >= 0 && secondsSinceEnd <= reentryMergeSeconds {
                // Resume the same range visit on brief re-entry (< 15 min)
                recentMap.removeValue(forKey: range.id)
                saveRecentlyEnded(recentMap)

                let unfilled = loadUnfilledVisits().filter { $0.sessionId != recent.sessionId }
                saveUnfilledVisits(unfilled)
                updateUnfilledSummaryNotification(unfilled: unfilled)

                activeMap[range.id] = ActiveVisitRecord(
                    sessionId: recent.sessionId,
                    rangeId: range.id,
                    rangeName: range.name,
                    startedAt: recent.startedAt
                )
                saveActiveVisits(activeMap)
                scheduleRecordingNotification(rangeName: range.name, rangeId: range.id, sessionId: recent.sessionId, startedAtIso: recent.startedAt, delaySeconds: 1)

                db.collection("users").document(uid)
                    .collection("sessions").document(recent.sessionId)
                    .updateData([
                        "endedAt": NSNull(),
                        "durationMinutes": NSNull(),
                        "isActiveVisit": true,
                        "updatedAt": FieldValue.serverTimestamp()
                    ])
                return
            }
        }

        let startedAtIso = Self.formatIsoTimestamp(now)
        let sessionId = "sess-\(UUID().uuidString.lowercased().prefix(12))"
        let today = Self.formatLocalIsoDate(now)

        let defaultGunId = defaults.string(forKey: keyDefaultFirearmId)?.trimmingCharacters(in: .whitespacesAndNewlines)
        let defaultGunName = defaults.string(forKey: keyDefaultFirearmName)?.trimmingCharacters(in: .whitespacesAndNewlines)

        let firearmIds: [String] = (defaultGunId?.isEmpty == false) ? [defaultGunId!] : []
        let firearmEntries: [[String: Any]]
        if let gunId = defaultGunId, !gunId.isEmpty, let gunName = defaultGunName, !gunName.isEmpty {
            firearmEntries = [[
                "firearmId": gunId,
                "firearmNameSnapshot": gunName,
                "roundsFired": Int64(0),
                "ammoBrand": NSNull(),
                "ammoGrain": Int64(124),
                "ammoType": "FMJ",
                "drills": []
            ]]
        } else {
            firearmEntries = []
        }

        let payload: [String: Any] = [
            "id": sessionId,
            "sessionDate": today,
            "sessionType": "LIVE_FIRE",
            "rangeId": range.id,
            "location": range.name,
            "instructorOrOrg": NSNull(),
            "durationMinutes": NSNull(),
            "totalRounds": Int64(0),
            "firearmIds": firearmIds,
            "firearmEntries": firearmEntries,
            "photos": [],
            "notes": NSNull(),
            "importHash": NSNull(),
            "startedAt": startedAtIso,
            "endedAt": NSNull(),
            "isActiveVisit": true,
            "autoLogged": true,
            "needsReview": true,
            "createdAt": FieldValue.serverTimestamp(),
            "updatedAt": FieldValue.serverTimestamp()
        ]

        // Persist local tracking immediately so offline indoor bays never drop a visit
        activeMap[range.id] = ActiveVisitRecord(
            sessionId: sessionId,
            rangeId: range.id,
            rangeName: range.name,
            startedAt: startedAtIso
        )
        saveActiveVisits(activeMap)

        // Smart 3-minute drive-by filter: schedule the recording notification at +3 min.
        // If user leaves before 3 minutes without editing, handleDeparture cancels it & deletes the draft!
        scheduleRecordingNotification(
            rangeName: range.name,
            rangeId: range.id,
            sessionId: sessionId,
            startedAtIso: startedAtIso,
            delaySeconds: dwellSeconds
        )

        db.collection("users").document(uid)
            .collection("sessions").document(sessionId)
            .setData(payload)
    }

    private func handleDeparture(range: StoredRange) {
        guard let uid = resolveUserId(), let db = resolveFirestore() else { return }

        var activeMap = loadActiveVisits()
        let cached = activeMap.removeValue(forKey: range.id)
        saveActiveVisits(activeMap)

        let activeNotifId = activeNotificationId(for: range.id)
        let center = UNUserNotificationCenter.current()
        center.removePendingNotificationRequests(withIdentifiers: [activeNotifId])
        center.removeDeliveredNotifications(withIdentifiers: [activeNotifId])

        let now = Date()
        let nowIso = Self.formatIsoTimestamp(now)
        let sessionsCol = db.collection("users").document(uid).collection("sessions")

        guard let visit = cached else {
            // Fallback query if active state wasn't cached locally
            sessionsCol
                .whereField("rangeId", isEqualTo: range.id)
                .whereField("isActiveVisit", isEqualTo: true)
                .getDocuments { snap, _ in
                    guard let docs = snap?.documents, !docs.isEmpty else { return }
                    let batch = db.batch()
                    let reviewed = self.loadReviewedIds()
                    var unfilled = self.loadUnfilledVisits()
                    var lastQuiet: (String, Int)?

                    for doc in docs {
                        let started = doc.data()["startedAt"] as? String
                        let elapsed = Self.computeElapsedMinutes(startIso: started, endDate: now)
                        let needsReview = ((doc.data()["needsReview"] as? Bool) ?? true) && !reviewed.contains(doc.documentID)
                        if needsReview {
                            unfilled.removeAll { $0.sessionId == doc.documentID }
                            unfilled.append(UnfilledVisitSummary(sessionId: doc.documentID, rangeName: range.name, durationMinutes: elapsed))
                        } else {
                            lastQuiet = (doc.documentID, elapsed)
                        }
                        batch.updateData([
                            "endedAt": nowIso,
                            "durationMinutes": Int64(elapsed),
                            "isActiveVisit": false,
                            "updatedAt": FieldValue.serverTimestamp()
                        ], forDocument: doc.reference)
                    }
                    self.saveUnfilledVisits(unfilled)
                    if !unfilled.isEmpty {
                        self.updateUnfilledSummaryNotification(unfilled: unfilled)
                    } else if let quiet = lastQuiet {
                        self.showQuietSavedNotification(rangeName: range.name, elapsedMinutes: quiet.1, sessionId: quiet.0)
                    }
                    batch.commit()
                }
            return
        }

        let alreadyReviewed = loadReviewedIds().contains(visit.sessionId)
        let startDate = Self.parseIsoDate(visit.startedAt) ?? now
        let elapsedSeconds = now.timeIntervalSince(startDate)

        // Smart 3-minute drive-by filter: discard untouched visits under 3 minutes
        if !alreadyReviewed && elapsedSeconds < dwellSeconds {
            sessionsCol.document(visit.sessionId).delete()
            return
        }

        let elapsedMinutes = max(1, Int((elapsedSeconds / 60.0).rounded()))

        var recentMap = loadRecentlyEnded()
        recentMap[range.id] = RecentlyEndedRecord(
            sessionId: visit.sessionId,
            rangeId: range.id,
            rangeName: range.name,
            startedAt: visit.startedAt,
            endedAt: nowIso,
            manuallyStopped: false
        )
        saveRecentlyEnded(recentMap)

        if alreadyReviewed {
            showQuietSavedNotification(rangeName: range.name, elapsedMinutes: elapsedMinutes, sessionId: visit.sessionId)
        } else {
            var unfilled = loadUnfilledVisits().filter { $0.sessionId != visit.sessionId }
            unfilled.append(UnfilledVisitSummary(sessionId: visit.sessionId, rangeName: range.name, durationMinutes: elapsedMinutes))
            saveUnfilledVisits(unfilled)
            updateUnfilledSummaryNotification(unfilled: unfilled)
        }

        sessionsCol.document(visit.sessionId).updateData([
            "endedAt": nowIso,
            "durationMinutes": Int64(elapsedMinutes),
            "isActiveVisit": false,
            "updatedAt": FieldValue.serverTimestamp()
        ])
    }

    // MARK: - Local Sync Hooks from App Actions

    func markVisitReviewedLocally(sessionId: String) {
        var reviewed = loadReviewedIds()
        reviewed.insert(sessionId)
        saveReviewedIds(reviewed)

        let unfilled = loadUnfilledVisits().filter { $0.sessionId != sessionId }
        saveUnfilledVisits(unfilled)
        updateUnfilledSummaryNotification(unfilled: unfilled)
    }

    func markVisitFinishedLocally(sessionId: String, manuallyStopped: Bool) {
        var activeMap = loadActiveVisits()
        let matching = activeMap.filter { $0.value.sessionId == sessionId }
        if !matching.isEmpty {
            let nowIso = Self.formatIsoTimestamp(Date())
            var recentMap = loadRecentlyEnded()
            let center = UNUserNotificationCenter.current()
            for (rangeId, rec) in matching {
                activeMap.removeValue(forKey: rangeId)
                let notifId = activeNotificationId(for: rangeId)
                center.removePendingNotificationRequests(withIdentifiers: [notifId])
                center.removeDeliveredNotifications(withIdentifiers: [notifId])
                recentMap[rangeId] = RecentlyEndedRecord(
                    sessionId: rec.sessionId,
                    rangeId: rangeId,
                    rangeName: rec.rangeName,
                    startedAt: rec.startedAt,
                    endedAt: nowIso,
                    manuallyStopped: manuallyStopped
                )
            }
            saveActiveVisits(activeMap)
            saveRecentlyEnded(recentMap)
        }

        let unfilled = loadUnfilledVisits().filter { $0.sessionId != sessionId }
        saveUnfilledVisits(unfilled)
        updateUnfilledSummaryNotification(unfilled: unfilled)
    }

    func syncUnfilledVisitNotifications(unfilledJson: String) {
        guard let data = unfilledJson.data(using: .utf8),
              let summaries = try? JSONDecoder().decode([UnfilledVisitSummary].self, from: data) else {
            return
        }
        saveUnfilledVisits(summaries)
        updateUnfilledSummaryNotification(unfilled: summaries)
    }

    // MARK: - Standard iOS Notifications & Delegate

    private static let supportedLocales: Set<String> = [
        "en", "es", "pt", "fr", "de", "it", "pl", "cs", "nl", "sv", "nb", "fi"
    ]

    private func resolvedLocaleCode() -> String {
        let pref = defaults.string(forKey: "rv_str_app_language")?
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .lowercased()
        let raw: String
        if let p = pref, !p.isEmpty, p != "auto" {
            raw = p
        } else {
            raw = (Locale.preferredLanguages.first ?? Locale.current.identifier).lowercased()
        }
        let prefix = raw.split(whereSeparator: { $0 == "-" || $0 == "_" }).first.map(String.init) ?? "en"
        let normalized = (prefix == "no" || prefix == "nn") ? "nb" : prefix
        return Self.supportedLocales.contains(normalized) ? normalized : "en"
    }

    private func localizedNotifStrings() -> (
        recTitle: String, recBody: String,
        finTitle: String, finBody: String,
        unfTitle: String, unfBody: String,
        savTitle: String, savBody: String
    ) {
        switch resolvedLocaleCode() {
        case "es": return ("Registrando: %@", "Inició a las %@. Toca para agregar disparos, munición y fotos.",
                           "Finalizada: %@ (%d min)", "El reloj se detuvo al salir del campo. Toca para completar tu registro.",
                           "%d visitas pendientes por completar", "Toca para completar tus visitas anteriores: %@",
                           "Visita guardada: %@ (%d min)", "El reloj se detuvo al salir. Toca para ver tu sesión completa.")
        case "pt": return ("Registrando: %@", "Iniciado às %@. Toque para adicionar tiros, munição e fotos.",
                           "Finalizada: %@ (%d min)", "O cronômetro parou ao sair do estande. Toque para completar seu registro.",
                           "%d visitas pendentes", "Toque para completar suas visitas anteriores: %@",
                           "Visita salva: %@ (%d min)", "O cronômetro parou na saída. Toque para ver sua sessão completa.")
        case "fr": return ("Enregistrement : %@", "Démarré à %@. Touchez pour ajouter tirs, munitions et photos.",
                           "Terminé : %@ (%d min)", "Chrono arrêté à votre départ. Touchez pour compléter votre session.",
                           "%d visites à compléter", "Touchez pour compléter vos visites passées : %@",
                           "Visite enregistrée : %@ (%d min)", "Chrono arrêté au départ. Touchez pour voir votre session.")
        case "de": return ("Läuft: %@", "Gestartet um %@. Tippen für Schüsse, Munition & Fotos.",
                           "Beendet: %@ (%d Min.)", "Timer beim Verlassen gestoppt. Tippen, um den Eintrag zu vervollständigen.",
                           "%d offene Standbesuche", "Tippen zum Ausfüllen: %@",
                           "Besuch gespeichert: %@ (%d Min.)", "Timer beim Verlassen gestoppt. Tippen für Details.")
        case "it": return ("In corso: %@", "Avviato alle %@. Tocca per aggiungere colpi, munizioni e foto.",
                           "Conclusa: %@ (%d min)", "Timer fermato all'uscita. Tocca per completare il registro.",
                           "%d visite da completare", "Tocca per completare le visite passate: %@",
                           "Visita salvata: %@ (%d min)", "Timer fermato all'uscita. Tocca per vedere la sessione.")
        case "pl": return ("Nagrywanie: %@", "Start o %@. Dotknij, aby dodać strzały, amunicję i zdjęcia.",
                           "Zakończono: %@ (%d min)", "Stoper zatrzymany po wyjściu. Dotknij, aby uzupełnić wpis.",
                           "%d nieuzupełnionych wizyt", "Dotknij, aby uzupełnić poprzednie wizyty: %@",
                           "Wizyta zapisana: %@ (%d min)", "Stoper zatrzymany przy wyjściu. Dotknij, aby zobaczyć sesję.")
        case "cs": return ("Záznam: %@", "Zahájeno v %@. Klepnutím doplníte rány, střelivo a fotky.",
                           "Dokončeno: %@ (%d min)", "Stopky se zastavily při odchodu. Klepnutím doplňte záznam.",
                           "%d nevyplněných návštěv", "Klepnutím doplňte předchozí návštěvy: %@",
                           "Návštěva uložena: %@ (%d min)", "Stopky se zastavily při odchodu. Klepnutím zobrazíte relaci.")
        case "nl": return ("Bezig: %@", "Gestart om %@. Tik om schoten, munitie en foto's in te vullen.",
                           "Voltooid: %@ (%d min)", "Timer gestopt bij vertrek. Tik om je logboek aan te vullen.",
                           "%d openstaande bezoeken", "Tik om eerdere bezoeken in te vullen: %@",
                           "Bezoek opgeslagen: %@ (%d min)", "Timer gestopt bij vertrek. Tik om je sessie te bekijken.")
        case "sv": return ("Pågår: %@", "Startade kl %@. Tryck för att fylla i skott, ammunition och foton.",
                           "Avslutad: %@ (%d min)", "Timern stoppades när du gick. Tryck för att fylla i passet.",
                           "%d ofyllda banbesök", "Tryck för att fylla i tidigare besök: %@",
                           "Besök sparat: %@ (%d min)", "Timern stoppades vid avfärd. Tryck för att visa passet.")
        case "nb": return ("Pågår: %@", "Startet kl %@. Trykk for å fylle inn skudd, ammunisjon og bilder.",
                           "Fullført: %@ (%d min)", "Timeren stoppet da du dro. Trykk for å fylle inn økten.",
                           "%d ufullførte besøk", "Trykk for å fylle inn tidligere besøk: %@",
                           "Besøk lagret: %@ (%d min)", "Timeren stoppet ved avreise. Trykk for å vise økten.")
        case "fi": return ("Käynnissä: %@", "Aloitettu klo %@. Napauta lisätäksesi laukaukset, patruunat ja kuvat.",
                           "Päättynyt: %@ (%d min)", "Ajastin pysähtyi poistuessasi. Napauta täyttääksesi merkinnän.",
                           "%d täyttämätöntä käyntiä", "Napauta täyttääksesi aiemmat käynnit: %@",
                           "Käynti tallennettu: %@ (%d min)", "Ajastin pysähtyi lähdettäessä. Napauta nähdäksesi harjoituksen.")
        default:   return ("Recording: %@", "Started at %@. Tap to log rounds, ammo & target photos.",
                           "Finished: %@ (%d min)", "Clock stopped when you left the range. Tap to fill in your log entry.",
                           "%d unfilled range visits", "Tap to fill in your past trips: %@",
                           "Visit Saved: %@ (%d min)", "Clock stopped on departure. Tap to view your completed session.")
        }
    }

    private func scheduleRecordingNotification(
        rangeName: String,
        rangeId: String,
        sessionId: String,
        startedAtIso: String,
        delaySeconds: TimeInterval
    ) {
        let s = localizedNotifStrings()
        let startLabel = Self.formatShortClockTime(iso: startedAtIso)
        let content = UNMutableNotificationContent()
        content.title = String(format: s.recTitle, rangeName)
        content.body = String(format: s.recBody, startLabel)
        content.sound = .default
        content.userInfo = [Self.openSessionUserInfoKey: sessionId]

        let trigger = UNTimeIntervalNotificationTrigger(timeInterval: max(1, delaySeconds), repeats: false)
        let request = UNNotificationRequest(
            identifier: activeNotificationId(for: rangeId),
            content: content,
            trigger: trigger
        )
        UNUserNotificationCenter.current().add(request)
    }

    private func updateUnfilledSummaryNotification(unfilled: [UnfilledVisitSummary]) {
        let center = UNUserNotificationCenter.current()
        if unfilled.isEmpty {
            center.removePendingNotificationRequests(withIdentifiers: [unfilledSummaryNotifId])
            center.removeDeliveredNotifications(withIdentifiers: [unfilledSummaryNotifId])
            return
        }

        let s = localizedNotifStrings()
        let content = UNMutableNotificationContent()
        if unfilled.count == 1, let single = unfilled.first {
            content.title = String(format: s.finTitle, single.rangeName, single.durationMinutes)
            content.body = s.finBody
            content.userInfo = [Self.openSessionUserInfoKey: single.sessionId]
        } else {
            let names = unfilled.suffix(3).map { "\($0.rangeName) (\($0.durationMinutes)m)" }.joined(separator: ", ")
            content.title = String(format: s.unfTitle, unfilled.count)
            content.body = String(format: s.unfBody, names)
            content.userInfo = [Self.openSessionUserInfoKey: Self.openUnfilledQueueToken]
        }
        content.sound = .default

        let request = UNNotificationRequest(
            identifier: unfilledSummaryNotifId,
            content: content,
            trigger: UNTimeIntervalNotificationTrigger(timeInterval: 1, repeats: false)
        )
        center.add(request)
    }

    private func showQuietSavedNotification(rangeName: String, elapsedMinutes: Int, sessionId: String) {
        let s = localizedNotifStrings()
        let content = UNMutableNotificationContent()
        content.title = String(format: s.savTitle, rangeName, elapsedMinutes)
        content.body = s.savBody
        content.sound = nil
        content.userInfo = [Self.openSessionUserInfoKey: sessionId]

        let request = UNNotificationRequest(
            identifier: quietSavedNotifId,
            content: content,
            trigger: UNTimeIntervalNotificationTrigger(timeInterval: 1, repeats: false)
        )
        UNUserNotificationCenter.current().add(request)
    }

    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        willPresent notification: UNNotification,
        withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void
    ) {
        completionHandler([.banner, .list, .sound])
    }

    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        didReceive response: UNNotificationResponse,
        withCompletionHandler completionHandler: @escaping () -> Void
    ) {
        if let sessionId = response.notification.request.content.userInfo[Self.openSessionUserInfoKey] as? String,
           !sessionId.isEmpty {
            IosNativeHostImpl.shared.setPendingOpenSessionId(sessionId)
        }
        completionHandler()
    }

    // MARK: - Helpers

    private func refreshNotificationPermissionState(completion: (() -> Void)?) {
        UNUserNotificationCenter.current().getNotificationSettings { settings in
            DispatchQueue.main.async {
                self.hasNotificationPermission = (settings.authorizationStatus == .authorized || settings.authorizationStatus == .provisional)
                completion?()
            }
        }
    }

    private func resolveUserId() -> String? {
        if FirebaseApp.app() != nil, let uid = Auth.auth().currentUser?.uid, !uid.isEmpty {
            return uid
        }
        return defaults.string(forKey: keyUserId)?.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    private func resolveFirestore() -> Firestore? {
        guard FirebaseApp.app() != nil else { return nil }
        return Firestore.firestore()
    }

    private func activeNotificationId(for rangeId: String) -> String {
        return "rv_active_\(rangeId)"
    }

    private func loadStoredRanges() -> [StoredRange] {
        guard let raw = defaults.string(forKey: keyRangesJson),
              let data = raw.data(using: .utf8),
              let list = try? JSONDecoder().decode([StoredRange].self, from: data) else {
            return []
        }
        return list
    }

    private func loadActiveVisits() -> [String: ActiveVisitRecord] {
        guard let raw = defaults.string(forKey: keyActiveVisits),
              let data = raw.data(using: .utf8),
              let map = try? JSONDecoder().decode([String: ActiveVisitRecord].self, from: data) else {
            return [:]
        }
        return map
    }

    private func saveActiveVisits(_ map: [String: ActiveVisitRecord]) {
        if let data = try? JSONEncoder().encode(map), let str = String(data: data, encoding: .utf8) {
            defaults.set(str, forKey: keyActiveVisits)
        }
    }

    private func loadRecentlyEnded() -> [String: RecentlyEndedRecord] {
        guard let raw = defaults.string(forKey: keyRecentlyEnded),
              let data = raw.data(using: .utf8),
              let map = try? JSONDecoder().decode([String: RecentlyEndedRecord].self, from: data) else {
            return [:]
        }
        return map
    }

    private func saveRecentlyEnded(_ map: [String: RecentlyEndedRecord]) {
        if let data = try? JSONEncoder().encode(map), let str = String(data: data, encoding: .utf8) {
            defaults.set(str, forKey: keyRecentlyEnded)
        }
    }

    private func loadUnfilledVisits() -> [UnfilledVisitSummary] {
        guard let raw = defaults.string(forKey: keyUnfilledVisits),
              let data = raw.data(using: .utf8),
              let list = try? JSONDecoder().decode([UnfilledVisitSummary].self, from: data) else {
            return []
        }
        return list
    }

    private func saveUnfilledVisits(_ list: [UnfilledVisitSummary]) {
        if let data = try? JSONEncoder().encode(list), let str = String(data: data, encoding: .utf8) {
            defaults.set(str, forKey: keyUnfilledVisits)
        }
    }

    private func loadReviewedIds() -> Set<String> {
        guard let raw = defaults.string(forKey: keyReviewedIds),
              let data = raw.data(using: .utf8),
              let list = try? JSONDecoder().decode([String].self, from: data) else {
            return []
        }
        return Set(list)
    }

    private func saveReviewedIds(_ set: Set<String>) {
        let bounded = Array(set.suffix(50))
        if let data = try? JSONEncoder().encode(bounded), let str = String(data: data, encoding: .utf8) {
            defaults.set(str, forKey: keyReviewedIds)
        }
    }

    static func formatIsoTimestamp(_ date: Date) -> String {
        let f = ISO8601DateFormatter()
        f.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        f.timeZone = TimeZone(secondsFromGMT: 0)
        return f.string(from: date)
    }

    static func formatLocalIsoDate(_ date: Date) -> String {
        let f = DateFormatter()
        f.dateFormat = "yyyy-MM-dd"
        f.locale = Locale(identifier: "en_US_POSIX")
        f.timeZone = TimeZone.current
        return f.string(from: date)
    }

    static func parseIsoDate(_ iso: String?) -> Date? {
        guard let iso = iso, !iso.isEmpty else { return nil }
        let frac = ISO8601DateFormatter()
        frac.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        if let d = frac.date(from: iso) { return d }
        let plain = ISO8601DateFormatter()
        plain.formatOptions = [.withInternetDateTime]
        return plain.date(from: iso)
    }

    static func computeElapsedMinutes(startIso: String?, endDate: Date) -> Int {
        guard let start = parseIsoDate(startIso) else { return 1 }
        return max(1, Int((endDate.timeIntervalSince(start) / 60.0).rounded()))
    }

    private static func formatShortClockTime(iso: String) -> String {
        let date = parseIsoDate(iso) ?? Date()
        let f = DateFormatter()
        f.timeStyle = .short
        f.dateStyle = .none
        return f.string(from: date)
    }

    static func encodeJsonObject(_ dict: [String: Any]) -> String {
        guard let data = try? JSONSerialization.data(withJSONObject: dict),
              let str = String(data: data, encoding: .utf8) else {
            return "{}"
        }
        return str
    }
}
