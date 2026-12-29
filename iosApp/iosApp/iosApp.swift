import SwiftUI
import SharedUI

@main
struct ComposeApp: App {
    @Environment(\.scenePhase) private var scenePhase

    init() {
        // Koin starts once per process, before any UI, so background work can use it too.
        MainKt.setUpKoin()
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
                .ignoresSafeArea(.all)
                .onOpenURL { url in
                    // The Share Extension (or any app) hands text/files over through
                    // agenticinbox://compose?...; see iosApp/ShareExtension/README.md.
                    MainKt.handleShareUrl(url: url.absoluteString)
                }
                .onAppear {
                    // Fallback handoff: picks up a share whose URL open never reached the app.
                    MainKt.checkPendingShare()
                }
                .onChange(of: scenePhase) { phase in
                    if phase == .active {
                        MainKt.checkPendingShare()
                    }
                }
        }
    }
}

struct ContentView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        return MainKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {
        // Updates will be handled by Compose
    }
}
