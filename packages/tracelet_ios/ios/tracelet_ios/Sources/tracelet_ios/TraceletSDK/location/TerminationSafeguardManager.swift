import CoreLocation
import UIKit

/// Gives iOS two reasons to relaunch a terminated app during a session:
/// significant-location changes (~500 m) and leaving a small fence kept around
/// the last good fix (~100-200 m).
public final class TerminationSafeguardManager: NSObject, CLLocationManagerDelegate {
    public static let wakeFenceIdentifier = "com.tracelet.wakeFence"
    /// CoreLocation does not reliably resolve smaller regions.
    public static let wakeFenceRadius: CLLocationDistance = 100

    /// Called when the device leaves the wake fence, including the exit that
    /// relaunched the app.
    public var onWakeFenceExit: (() -> Void)?

    private let locationManager: CLLocationManager
    private var isActive = false
    private var fenceCenter: CLLocation?

    /// Creates the manager eagerly: the exit that relaunched the app is only
    /// delivered to a delegate that already exists.
    public init(locationManager: CLLocationManager = CLLocationManager()) {
        self.locationManager = locationManager
        super.init()
        locationManager.delegate = self
    }

    public func start() {
        guard !isActive else { return }
        isActive = true
        locationManager.startMonitoringSignificantLocationChanges()
    }

    public func stop() {
        isActive = false
        fenceCenter = nil
        locationManager.stopMonitoringSignificantLocationChanges()
        // The region outlives the process, so look it up instead of trusting
        // `isActive`.
        for region in locationManager.monitoredRegions
        where region.identifier == Self.wakeFenceIdentifier {
            locationManager.stopMonitoring(for: region)
        }
    }

    /// Moves the fence once the device is halfway to its edge.
    public func noteFix(latitude: Double, longitude: Double, accuracy: Double) {
        guard isActive, accuracy >= 0, accuracy <= Self.wakeFenceRadius,
              CLLocationManager.isMonitoringAvailable(for: CLCircularRegion.self)
        else { return }

        let fix = CLLocation(latitude: latitude, longitude: longitude)
        if let center = fenceCenter,
           fix.distance(from: center) < Self.wakeFenceRadius / 2 { return }

        fenceCenter = fix
        let region = CLCircularRegion(
            center: fix.coordinate, radius: Self.wakeFenceRadius,
            identifier: Self.wakeFenceIdentifier)
        region.notifyOnEntry = false
        locationManager.startMonitoring(for: region)
    }

    // MARK: - CLLocationManagerDelegate

    public func locationManager(_ manager: CLLocationManager, didExitRegion region: CLRegion) {
        guard region.identifier == Self.wakeFenceIdentifier else { return }
        TraceletLog.lifecycle("wake: left the wake fence — app=\(Self.appStateName)")
        onWakeFenceExit?()
    }

    public func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        guard let fix = locations.last else { return }
        // Starting the service also delivers a cached fix, so the age matters:
        // an old one is not what woke the app.
        let age = Int(-fix.timestamp.timeIntervalSinceNow)
        TraceletLog.lifecycle(
            "wake: significant-change fix — age=\(age)s app=\(Self.appStateName)")
    }

    public func locationManager(
        _ manager: CLLocationManager, monitoringDidFailFor region: CLRegion?, withError error: Error
    ) {
        guard region?.identifier == Self.wakeFenceIdentifier else { return }
        // Let the next fix try again.
        fenceCenter = nil
        TraceletLog.lifecycle("wake: could not monitor the wake fence — \(error.localizedDescription)")
    }

    public func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {}

    static var appStateName: String {
        switch UIApplication.shared.applicationState {
        case .active: return "active"
        case .inactive: return "inactive"
        case .background: return "background"
        @unknown default: return "unknown"
        }
    }
}
