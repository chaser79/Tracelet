import CoreLocation
import XCTest

@testable import tracelet_ios

private final class SpyLocationManager: CLLocationManager {
    var regions: [CLRegion] = []
    var registrations = 0
    override var monitoredRegions: Set<CLRegion> { Set(regions) }
    override func startMonitoring(for region: CLRegion) {
        registrations += 1
        regions.removeAll { $0.identifier == region.identifier }
        regions.append(region)
    }
    override func stopMonitoring(for region: CLRegion) {
        regions.removeAll { $0.identifier == region.identifier }
    }
    override func startMonitoringSignificantLocationChanges() {}
    override func stopMonitoringSignificantLocationChanges() {}
}

final class WakeFenceTests: XCTestCase {
    private let spy = SpyLocationManager()
    private lazy var safeguard = TerminationSafeguardManager(locationManager: spy)
    private let other = CLCircularRegion(
        center: CLLocationCoordinate2D(latitude: 0, longitude: 0), radius: 300, identifier: "other")
    private var wakeFence: CLCircularRegion? {
        spy.regions.first { $0.identifier == TerminationSafeguardManager.wakeFenceIdentifier }
            as? CLCircularRegion
    }

    func testFenceFollowsTheDeviceOnlyOncePastHalfway() {
        safeguard.start()
        safeguard.noteFix(latitude: 51.0, longitude: 0, accuracy: 5)
        safeguard.noteFix(latitude: 51.0003, longitude: 0, accuracy: 5) // ~33 m
        XCTAssertEqual(spy.registrations, 1)

        safeguard.noteFix(latitude: 51.0006, longitude: 0, accuracy: 5) // ~67 m
        XCTAssertEqual(spy.registrations, 2)
        XCTAssertEqual(wakeFence?.center.latitude ?? 0, 51.0006, accuracy: 0.00001)
        XCTAssertEqual(wakeFence?.notifyOnEntry, false)
    }

    func testIgnoresPoorFixesAndFixesOutsideASession() {
        safeguard.noteFix(latitude: 51, longitude: 0, accuracy: 5)
        safeguard.start()
        safeguard.noteFix(latitude: 51, longitude: 0, accuracy: -1)
        safeguard.noteFix(latitude: 51, longitude: 0, accuracy: 1000)
        XCTAssertNil(wakeFence)
    }

    func testStopRemovesAFenceLeftByAnEarlierProcessButNotOthers() {
        spy.regions = [
            other,
            CLCircularRegion(
                center: other.center, radius: 100,
                identifier: TerminationSafeguardManager.wakeFenceIdentifier),
        ]
        safeguard.stop()
        XCTAssertEqual(spy.regions.map(\.identifier), ["other"])
    }

    func testOnlyLeavingTheWakeFenceCallsBack() {
        var exits = 0
        safeguard.onWakeFenceExit = { exits += 1 }
        safeguard.start()
        safeguard.noteFix(latitude: 51, longitude: 0, accuracy: 5)

        safeguard.locationManager(spy, didExitRegion: other)
        XCTAssertEqual(exits, 0)
        safeguard.locationManager(spy, didExitRegion: wakeFence!)
        XCTAssertEqual(exits, 1)
    }

    func testAFailedRegistrationIsRetriedOnTheNextFix() {
        safeguard.start()
        safeguard.noteFix(latitude: 51, longitude: 0, accuracy: 5)
        safeguard.locationManager(
            spy, monitoringDidFailFor: wakeFence, withError: CLError(.regionMonitoringFailure))
        safeguard.noteFix(latitude: 51, longitude: 0, accuracy: 5)
        XCTAssertEqual(spy.registrations, 2)
    }
}
