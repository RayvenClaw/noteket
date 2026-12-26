import CryptoKit
import Foundation
import Shared

/// AES-256-GCM for encrypted backups. What is sealed ends with the tag of 16 bytes, as Java has it.
final class CryptoKitGcm: NSObject, Shared.Gcm {
    private static let tag = 16

    func seal(key: Data, nonce: Data, plain: Data) -> Data? {
        guard let nonce = try? AES.GCM.Nonce(data: nonce),
              let box = try? AES.GCM.seal(plain, using: SymmetricKey(data: key), nonce: nonce) else { return nil }
        // a copy: what CryptoKit gives is a piece of something larger, and does not begin at 0
        return Data(box.ciphertext) + box.tag
    }

    /// nil if it was changed, or the key is another one.
    func unseal(key: Data, nonce: Data, sealed: Data) -> Data? {
        guard sealed.count >= Self.tag,
              let nonce = try? AES.GCM.Nonce(data: nonce),
              let box = try? AES.GCM.SealedBox(nonce: nonce, ciphertext: sealed.dropLast(Self.tag), tag: sealed.suffix(Self.tag)) else { return nil }
        return try? AES.GCM.open(box, using: SymmetricKey(data: key))
    }
}
