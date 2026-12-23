// Broadcasts a Bluetooth LE beacon while this Mac is unlocked and in use.
import CoreBluetooth
import CoreGraphics
import Foundation

// 4 bytes ("T3NM") on purpose: ClipSync advertises a 16-byte ID from this Mac and only about
// 7 bytes of the shared 31-byte packet are left, so a full-length UUID would be dropped.
let serviceUUID = CBUUID(string: "54334E4D")
let idleLimit = ProcessInfo.processInfo.environment["IDLE_LIMIT_SECONDS"].flatMap(Double.init) ?? 300

func log(_ message: String) {
    print("\(ISO8601DateFormatter().string(from: Date())) \(message)")
    fflush(stdout)
}

func macInUse() -> Bool {
    // No session dictionary or a locked screen both mean nobody is at the Mac.
    guard let session = CGSessionCopyCurrentDictionary() as? [String: Any] else { return false }
    if session["CGSSessionScreenIsLocked"] as? Bool == true { return false }
    // hidSystemState counts only real hardware input, not events agents synthesize.
    let anyInput = CGEventType(rawValue: ~0)!
    return CGEventSource.secondsSinceLastEventType(.hidSystemState, eventType: anyInput) < idleLimit
}

final class Beacon: NSObject, CBPeripheralManagerDelegate {
    private var manager: CBPeripheralManager!
    private var wanted = false

    override init() {
        super.init()
        manager = CBPeripheralManager(delegate: self, queue: .main)
        Timer.scheduledTimer(withTimeInterval: 2, repeats: true) { [weak self] _ in self?.update() }
    }

    func peripheralManagerDidUpdateState(_ peripheral: CBPeripheralManager) {
        log("bluetooth state=\(peripheral.state.rawValue) authorization=\(CBPeripheralManager.authorization.rawValue)")
        wanted = false
        update()
    }

    func peripheralManagerDidStartAdvertising(_ peripheral: CBPeripheralManager, error: Error?) {
        if let error {
            log("advertising failed: \(error.localizedDescription)")
            wanted = false
        } else {
            log("beacon on")
        }
    }

    private func update() {
        guard manager.state == .poweredOn else { return }
        let inUse = macInUse()
        guard inUse != wanted else { return }
        wanted = inUse
        if inUse {
            manager.startAdvertising([CBAdvertisementDataServiceUUIDsKey: [serviceUUID]])
        } else {
            manager.stopAdvertising()
            log("beacon off")
        }
    }
}

let beacon = Beacon()
RunLoop.main.run()
