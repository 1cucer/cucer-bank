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
        MainViewControllerKt.MainViewController()
    }

    // Nothing to pass on: the shared code keeps its own state.
    func updateUIViewController(_ controller: UIViewController, context: Context) {}
}
