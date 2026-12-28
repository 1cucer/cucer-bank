import CryptoKit
import CucerBank
import SwiftUI

/** The iPhone and iPad shell. It opens one window and leaves everything in it to the shared Kotlin code. */
@main
struct CucerBankApp: App {
    var body: some Scene {
        WindowGroup {
            BankView().ignoresSafeArea()
        }
    }
}

/** Puts the shared screen, which is a UIKit view controller, into the SwiftUI window. */
private struct BankView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController(sealer: KeychainSealer())
    }

    // Nothing to pass on: the shared code keeps its own state.
    func updateUIViewController(_ controller: UIViewController, context: Context) {}
}

/**
 * Encrypts with AES-GCM and a key from the keychain. The key can be read only while the device is unlocked. It moves to a
 * new device inside an encrypted backup, together with the figures it opens.
 */
private final class KeychainSealer: Sealer {
    private let item: [CFString: Any] = [
        kSecClass: kSecClassGenericPassword,
        kSecAttrService: "com.cucer.bank",
        kSecAttrAccount: "figures",
    ]

    func seal(text: String) -> String? {
        guard let key = key(create: true) else { return nil }
        return try? AES.GCM.seal(Data(text.utf8), using: key).combined?.base64EncodedString()
    }

    func unseal(sealed: String) -> String? {
        // A missing key is never replaced here: a new one could not open the old text.
        guard let key = key(create: false), let data = Data(base64Encoded: sealed),
              let box = try? AES.GCM.SealedBox(combined: data),
              let text = try? AES.GCM.open(box, using: key) else { return nil }
        return String(data: text, encoding: .utf8)
    }

    /** The key from the keychain. When there is none yet, `create` makes one. */
    private func key(create: Bool) -> SymmetricKey? {
        var found: CFTypeRef?
        let status = SecItemCopyMatching(item.merging([kSecReturnData: true]) { $1 } as CFDictionary, &found)
        if status == errSecSuccess, let data = found as? Data { return SymmetricKey(data: data) }
        guard create, status == errSecItemNotFound else { return nil }
        let key = SymmetricKey(size: .bits256)
        let data = key.withUnsafeBytes { Data($0) }
        let new = item.merging([kSecValueData: data, kSecAttrAccessible: kSecAttrAccessibleWhenUnlocked]) { $1 }
        return SecItemAdd(new as CFDictionary, nil) == errSecSuccess ? key : nil
    }
}
