import Shared
import XCTest
@testable import Noteket

/// What only the finished app can do: its encryption is written in Swift, and its backups in Kotlin.
final class BackupTests: XCTestCase {
    private func hex(_ text: String) -> Data {
        var bytes = Data()
        var at = text.startIndex
        while at < text.endIndex {
            let next = text.index(at, offsetBy: 2)
            bytes.append(UInt8(text[at..<next], radix: 16)!)
            at = next
        }
        return bytes
    }

    /// Test case 14 of the paper by McGrew and Viega.
    func testEncryptionIsThatOfEverybody() {
        let gcm = CryptoKitGcm()
        let key = Data(count: 32), nonce = Data(count: 12), plain = Data(count: 16)
        let sealed = hex("cea7403d4d606b6e074ec5d3baf39d18d0d1c8a799996bf0265b98b5d48ab919")
        XCTAssertEqual(gcm.seal(key: key, nonce: nonce, plain: plain), sealed)
        XCTAssertEqual(gcm.unseal(key: key, nonce: nonce, sealed: sealed), plain)
        var bad = sealed
        bad[3] ^= 1
        XCTAssertNil(gcm.unseal(key: key, nonce: nonce, sealed: bad))
        XCTAssertNil(gcm.unseal(key: key, nonce: nonce, sealed: Data(count: 5)))
    }

    /// Both were written by the app on Android.
    @MainActor
    func testBackupsOfAnAndroidPhoneAreRead() async throws {
        let core = try XCTUnwrap(UIApplication.shared.delegate as? AppDelegate).core
        for (name, passphrase) in [("old.zip", nil), ("old.noteket", "correct horse 🐈")] as [(String, String?)] {
            let url = try XCTUnwrap(Bundle(for: Self.self).url(forResource: name, withExtension: nil))
            let contents = try await core.backup.check(uri: Link(url: url), passphrase: passphrase)
            XCTAssertEqual(contents.library.pets.prefix(2).map(\.name), ["Mimi", "Rex"], name)
            XCTAssertEqual(contents.files.count, 3, name)
        }
    }
}
