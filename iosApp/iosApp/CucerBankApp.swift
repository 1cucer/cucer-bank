import CucerBank
import SwiftUI

@main
struct CucerBankApp: App {
    var body: some Scene {
        WindowGroup {
            BankView().ignoresSafeArea()
        }
    }
}

private struct BankView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ controller: UIViewController, context: Context) {}
}
