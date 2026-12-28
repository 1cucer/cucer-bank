import CryptoKit
import CucerBank
import FoundationModels
import SwiftUI

/** The iPhone and iPad shell. It opens one window and leaves everything in it to the shared Kotlin code. */
@main
struct CucerBankApp: App {
    var body: some Scene {
        WindowGroup {
            BankView().ignoresSafeArea()
                // A link from another product of the house. The shared code decides whether it means anything.
                .onOpenURL { MainViewControllerKt.opened(address: $0.absoluteString) }
        }
    }
}

/** Puts the shared screen, which is a UIKit view controller, into the SwiftUI window. */
private struct BankView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController(sealer: KeychainSealer(), model: DeviceModel())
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

/**
 * The language model of Apple Intelligence. Only the system model is used, because it runs on the device. Apple also offers
 * one in its cloud, and the figures must never go there.
 */
private final class DeviceModel: AppleModel {
    func isReady() -> Bool {
        guard #available(iOS 26.0, *) else { return false }
        return SystemLanguageModel.default.isAvailable
    }

    func reply(rules: String, text: String, options: [String], done: @escaping (String?) -> Void) {
        guard #available(iOS 26.0, *) else { return done(nil) }
        Task {
            // Every question starts a new session: the shared code decides what is remembered.
            let session = LanguageModelSession(model: SystemLanguageModel.default, instructions: rules)
            do {
                if options.isEmpty {
                    done(try await session.respond(to: text).content)
                } else {
                    let choice = DynamicGenerationSchema(name: "Choice", anyOf: options)
                    let schema = try GenerationSchema(root: choice, dependencies: [])
                    done(try await session.respond(to: text, schema: schema).content.value(String.self))
                }
            } catch {
                // Among other things a language that the model does not speak. The app then answers by itself.
                done(nil)
            }
        }
    }
}
