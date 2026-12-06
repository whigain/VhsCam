import SwiftUI

struct ContentView: View {
    @EnvironmentObject var cam: CameraController

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()

            if cam.hasCamera {
                CameraPreview(session: cam.session).ignoresSafeArea()
            } else {
                VStack(spacing: 12) {
                    Image(systemName: "cable.connector")
                        .font(.system(size: 54))
                    Text(cam.status)
                        .font(.headline)
                }
                .foregroundStyle(.white.opacity(0.8))
            }

            // Bedienleiste rechts (Querformat)
            HStack {
                Spacer()
                VStack(spacing: 22) {
                    Spacer()

                    Button(action: cam.cycleFormat) {
                        VStack(spacing: 2) {
                            Image(systemName: "rectangle.on.rectangle")
                            Text(cam.formatLabel).font(.caption2)
                        }
                    }
                    .disabled(!cam.hasCamera)

                    Button(action: cam.toggleRecord) {
                        ZStack {
                            Circle().stroke(.white, lineWidth: 4).frame(width: 72, height: 72)
                            RoundedRectangle(cornerRadius: cam.isRecording ? 6 : 30)
                                .fill(.red)
                                .frame(width: cam.isRecording ? 30 : 56,
                                       height: cam.isRecording ? 30 : 56)
                                .animation(.easeInOut(duration: 0.15), value: cam.isRecording)
                        }
                    }
                    .disabled(!cam.hasCamera)

                    Button {
                        if let url = URL(string: "photos-redirect://") {
                            UIApplication.shared.open(url)
                        }
                    } label: {
                        VStack(spacing: 2) {
                            Image(systemName: "photo.on.rectangle")
                            Text("Videos").font(.caption2)
                        }
                    }

                    Spacer()
                }
                .foregroundStyle(.white)
                .padding(.trailing, 20)
            }

            // Status oben links
            VStack {
                HStack {
                    Text(cam.status)
                        .font(.caption).bold()
                        .padding(.horizontal, 10).padding(.vertical, 5)
                        .background(.black.opacity(0.5), in: Capsule())
                        .foregroundStyle(cam.isRecording ? .red : .white)
                    Spacer()
                }
                Spacer()
            }
            .padding(16)
        }
        .statusBarHidden(true)
    }
}
