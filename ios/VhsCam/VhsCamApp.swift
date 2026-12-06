import SwiftUI

@main
struct VhsCamApp: App {
    @StateObject private var cam = CameraController()

    var body: some Scene {
        WindowGroup {
            ContentView()
                .environmentObject(cam)
                .statusBarHidden(true)
                .persistentSystemOverlays(.hidden)
                .onAppear { cam.start() }
        }
    }
}
