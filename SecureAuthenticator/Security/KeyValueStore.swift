import Foundation

/// Small persisted key/value state used by the PIN manager. Implementations: Keychain (app) and memory (tests).
protocol KeyValueStore: AnyObject {
    func data(_ key: String) -> Data?
    func set(_ key: String, _ value: Data?)
}

extension KeyValueStore {
    func string(_ key: String) -> String? { data(key).flatMap { String(data: $0, encoding: .utf8) } }
    func setString(_ key: String, _ value: String?) { set(key, value.map { Data($0.utf8) }) }

    func int(_ key: String, default def: Int) -> Int { string(key).flatMap(Int.init) ?? def }
    func setInt(_ key: String, _ value: Int) { setString(key, String(value)) }

    func double(_ key: String, default def: Double) -> Double { string(key).flatMap(Double.init) ?? def }
    func setDouble(_ key: String, _ value: Double) { setString(key, String(value)) }
}

/// Each key becomes one this-device-only Keychain item. Survives app restarts, not reinstalls
/// (the app wipes its Keychain items on first launch after a reinstall, see `AppEnvironment`).
final class KeychainKeyValueStore: KeyValueStore {
    private let prefix: String
    init(prefix: String) { self.prefix = prefix }

    func data(_ key: String) -> Data? { try? Keychain.read(prefix + key) }

    func set(_ key: String, _ value: Data?) {
        if let value { try? Keychain.write(prefix + key, data: value) } else { Keychain.delete(prefix + key) }
    }
}

final class InMemoryKeyValueStore: KeyValueStore {
    private var values: [String: Data] = [:]
    func data(_ key: String) -> Data? { values[key] }
    func set(_ key: String, _ value: Data?) { values[key] = value }
}
