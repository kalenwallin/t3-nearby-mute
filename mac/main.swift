// Broadcasts a Bluetooth LE beacon while this Mac is unlocked and in use, with a menu bar control.
import AppKit
import CoreBluetooth

// 4 bytes ("T3NM") on purpose: ClipSync advertises a 16-byte ID from this Mac and only about
// 7 bytes of the shared 31-byte packet are left, so a full-length UUID would be dropped.
let serviceUUID = CBUUID(string: "54334E4D")
let idleChoices = [1, 5, 15, 30, 60]

func log(_ message: String) {
    print("\(ISO8601DateFormatter().string(from: Date())) \(message)")
    fflush(stdout)
}

enum Settings {
    private static let store = UserDefaults.standard
    static var paused: Bool {
        get { store.bool(forKey: "paused") }
        set { store.set(newValue, forKey: "paused") }
    }
    static var idleMinutes: Int {
        get { idleChoices.contains(store.integer(forKey: "idleMinutes")) ? store.integer(forKey: "idleMinutes") : 5 }
        set { store.set(newValue, forKey: "idleMinutes") }
    }
}

enum Status: String {
    case on = "On: alerts muted near this Mac"
    case starting = "Starting…"
    case paused = "Paused: phone alerts come through"
    case locked = "Off: Mac is locked"
    case idle = "Off: Mac is idle"
    case noPermission = "Bluetooth permission needed"
    case noBluetooth = "Bluetooth is off"
}

final class Beacon: NSObject, CBPeripheralManagerDelegate {
    private(set) var status = Status.starting
    var onChange: () -> Void = {}
    private var manager: CBPeripheralManager!
    private var wanted = false

    override init() {
        super.init()
        manager = CBPeripheralManager(delegate: self, queue: .main)
        let timer = Timer(timeInterval: 2, repeats: true) { [weak self] _ in self?.update() }
        RunLoop.main.add(timer, forMode: .common) // Keeps running while the menu is open.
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
        update()
    }

    /// Why the beacon should be off, or nil when it should be on.
    private func reasonOff() -> Status? {
        switch manager.state {
        case .poweredOn: break
        case .unauthorized: return .noPermission
        case .poweredOff, .unsupported: return .noBluetooth
        default: return .starting
        }
        if Settings.paused { return .paused }
        // No session dictionary or a locked screen both mean nobody is at the Mac.
        guard let session = CGSessionCopyCurrentDictionary() as? [String: Any],
              session["CGSSessionScreenIsLocked"] as? Bool != true else { return .locked }
        // hidSystemState counts only real hardware input, not events agents synthesize.
        let idle = CGEventSource.secondsSinceLastEventType(.hidSystemState, eventType: CGEventType(rawValue: ~0)!)
        return idle < Double(Settings.idleMinutes * 60) ? nil : .idle
    }

    func update() {
        let off = reasonOff()
        if manager.state == .poweredOn, (off == nil) != wanted {
            wanted = off == nil
            if wanted {
                manager.startAdvertising([CBAdvertisementDataServiceUUIDsKey: [serviceUUID]])
            } else {
                manager.stopAdvertising()
                log("beacon off (\(off!.rawValue))")
            }
        }
        let next = off ?? (manager.isAdvertising ? .on : .starting)
        if next != status {
            status = next
            onChange()
        }
    }
}

final class AppDelegate: NSObject, NSApplicationDelegate {
    private var beacon: Beacon!
    private var item: NSStatusItem!
    private let statusLine = NSMenuItem(title: "", action: nil, keyEquivalent: "")
    private let pauseLine = NSMenuItem(title: "", action: #selector(togglePause), keyEquivalent: "")
    private let idleMenu = NSMenu()

    func applicationDidFinishLaunching(_ notification: Notification) {
        beacon = Beacon()
        item = NSStatusBar.system.statusItem(withLength: NSStatusItem.squareLength)
        item.autosaveName = "NearbyBeacon"

        let menu = NSMenu()
        menu.addItem(statusLine)
        menu.addItem(.separator())
        menu.addItem(pauseLine)
        let idleLine = NSMenuItem(title: "Count Mac as Idle After", action: nil, keyEquivalent: "")
        for minutes in idleChoices {
            let choice = NSMenuItem(title: minutes == 1 ? "1 minute" : "\(minutes) minutes",
                                    action: #selector(setIdle(_:)), keyEquivalent: "")
            choice.tag = minutes
            idleMenu.addItem(choice)
        }
        idleLine.submenu = idleMenu
        menu.addItem(idleLine)
        menu.addItem(NSMenuItem(title: "Open Log", action: #selector(openLog), keyEquivalent: ""))
        menu.addItem(.separator())
        menu.addItem(NSMenuItem(title: "Quit Until Next Login", action: #selector(quit), keyEquivalent: "q"))
        for entry in menu.items + idleMenu.items where entry.action != nil { entry.target = self }
        item.menu = menu

        beacon.onChange = { [weak self] in self?.refresh() }
        refresh()
    }

    private func refresh() {
        let status = beacon.status
        statusLine.title = status.rawValue
        pauseLine.title = Settings.paused ? "Resume" : "Pause"
        for choice in idleMenu.items { choice.state = choice.tag == Settings.idleMinutes ? .on : .off }
        let symbol = status == .on ? "antenna.radiowaves.left.and.right" : "antenna.radiowaves.left.and.right.slash"
        item.button?.image = NSImage(systemSymbolName: symbol, accessibilityDescription: "Nearby Beacon")
        item.button?.toolTip = "Nearby Beacon. \(status.rawValue)"
    }

    @objc private func togglePause() {
        Settings.paused.toggle()
        beacon.update()
        refresh()
    }

    @objc private func setIdle(_ sender: NSMenuItem) {
        Settings.idleMinutes = sender.tag
        beacon.update()
        refresh()
    }

    @objc private func openLog() {
        NSWorkspace.shared.open(FileManager.default.homeDirectoryForCurrentUser
            .appendingPathComponent("Library/Logs/nearby-beacon.log"))
    }

    @objc private func quit() {
        log("quit from menu")
        NSApp.terminate(nil)
    }
}

let app = NSApplication.shared
let delegate = AppDelegate()
app.delegate = delegate
app.setActivationPolicy(.accessory)
app.run()
