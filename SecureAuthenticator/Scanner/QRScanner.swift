import AVFoundation
import CoreImage
import PhotosUI
import SwiftUI
import UIKit

/// Live camera QR scanner (AVFoundation metadata output). All decoding is on-device.
final class QRScannerController: UIViewController, AVCaptureMetadataOutputObjectsDelegate {
    var onCode: ((String) -> Void)?
    var onFailure: ((String) -> Void)?
    private let session = AVCaptureSession()
    private var preview: AVCaptureVideoPreviewLayer?
    private var device: AVCaptureDevice?
    private var delivered = false

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .black
        guard let device = AVCaptureDevice.default(for: .video),
              let input = try? AVCaptureDeviceInput(device: device),
              session.canAddInput(input) else {
            onFailure?("No camera is available on this device.")
            return
        }
        self.device = device
        session.addInput(input)
        let output = AVCaptureMetadataOutput()
        guard session.canAddOutput(output) else { onFailure?("The camera can't scan codes right now."); return }
        session.addOutput(output)
        output.setMetadataObjectsDelegate(self, queue: .main)
        output.metadataObjectTypes = [.qr]
        let layer = AVCaptureVideoPreviewLayer(session: session)
        layer.videoGravity = .resizeAspectFill
        view.layer.addSublayer(layer)
        preview = layer
    }

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        preview?.frame = view.bounds
    }

    override func viewWillAppear(_ animated: Bool) {
        super.viewWillAppear(animated)
        let s = session
        DispatchQueue.global(qos: .userInitiated).async { if !s.isRunning { s.startRunning() } }
    }

    override func viewWillDisappear(_ animated: Bool) {
        super.viewWillDisappear(animated)
        setTorch(false)
        let s = session
        DispatchQueue.global(qos: .userInitiated).async { if s.isRunning { s.stopRunning() } }
    }

    var hasTorch: Bool { device?.hasTorch ?? false }

    func setTorch(_ on: Bool) {
        guard let device, device.hasTorch else { return }
        try? device.lockForConfiguration()
        device.torchMode = on ? .on : .off
        device.unlockForConfiguration()
    }

    /// Allow scanning again after a rejected code.
    func resume() { delivered = false }

    func metadataOutput(_ output: AVCaptureMetadataOutput, didOutput metadataObjects: [AVMetadataObject], from connection: AVCaptureConnection) {
        guard !delivered,
              let obj = metadataObjects.first as? AVMetadataMachineReadableCodeObject,
              let value = obj.stringValue else { return }
        delivered = true
        onCode?(value)
    }
}

struct QRCameraView: UIViewControllerRepresentable {
    @Binding var torchOn: Bool
    @Binding var resumeToken: Int
    let onCode: (String) -> Void
    let onFailure: (String) -> Void

    func makeUIViewController(context: Context) -> QRScannerController {
        let vc = QRScannerController()
        vc.onCode = onCode
        vc.onFailure = onFailure
        return vc
    }

    func updateUIViewController(_ vc: QRScannerController, context: Context) {
        vc.setTorch(torchOn)
        if context.coordinator.lastResume != resumeToken {
            context.coordinator.lastResume = resumeToken
            vc.resume()
        }
    }

    func makeCoordinator() -> Coordinator { Coordinator() }
    final class Coordinator { var lastResume = 0 }
}

enum QRImageDecoder {
    /// Finds QR codes in a still image (from the photo library) with Core Image, on-device.
    static func decode(_ image: UIImage) -> [String] {
        guard let ci = CIImage(image: image) ?? image.cgImage.map({ CIImage(cgImage: $0) }) else { return [] }
        let detector = CIDetector(ofType: CIDetectorTypeQRCode, context: nil, options: [CIDetectorAccuracy: CIDetectorAccuracyHigh])
        return (detector?.features(in: ci) ?? []).compactMap { ($0 as? CIQRCodeFeature)?.messageString }
    }
}

struct ScannerScreen: View {
    let onScanned: (OtpAuthData) -> Void
    @EnvironmentObject private var model: AppModel
    @Environment(\.dismiss) private var dismiss
    @State private var torchOn = false
    @State private var resumeToken = 0
    @State private var error: String?
    @State private var cameraStatus = AVCaptureDevice.authorizationStatus(for: .video)
    @State private var photoItem: PhotosPickerItem?

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            switch cameraStatus {
            case .authorized:
                QRCameraView(torchOn: $torchOn, resumeToken: $resumeToken, onCode: handle, onFailure: { error = $0 })
                    .ignoresSafeArea()
                viewfinder
            case .notDetermined:
                ProgressView().tint(.white)
            default:
                permissionDenied
            }
            VStack {
                HStack {
                    circleButton("xmark", "Close") { dismiss() }
                    Spacer()
                    if cameraStatus == .authorized {
                        circleButton(torchOn ? "flashlight.on.fill" : "flashlight.off.fill", torchOn ? "Turn off flashlight" : "Turn on flashlight") { torchOn.toggle() }
                    }
                }
                .padding(20)
                Spacer()
                VStack(spacing: 14) {
                    if let error {
                        Text(error)
                            .font(.system(size: 15, weight: .semibold)).foregroundColor(.white)
                            .multilineTextAlignment(.center)
                            .padding(14)
                            .background(Palette.error.opacity(0.85))
                            .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                    } else {
                        Text("Point your camera at the QR code shown by the website or app.")
                            .font(.system(size: 15, weight: .medium)).foregroundColor(.white.opacity(0.9))
                            .multilineTextAlignment(.center)
                    }
                    PhotosPicker(selection: $photoItem, matching: .images) {
                        Label("Scan from a photo", systemImage: "photo.on.rectangle")
                            .font(.system(size: 16, weight: .semibold)).foregroundColor(.white)
                            .padding(.horizontal, 20).frame(height: 50)
                            .background(.ultraThinMaterial).clipShape(Capsule())
                    }
                }
                .padding(.horizontal, 24)
                .padding(.bottom, 30)
            }
        }
        .task {
            if cameraStatus == .notDetermined {
                _ = await AVCaptureDevice.requestAccess(for: .video)
                cameraStatus = AVCaptureDevice.authorizationStatus(for: .video)
            }
        }
        .onChange(of: photoItem) { item in
            guard let item else { return }
            Task {
                defer { photoItem = nil }
                guard let data = try? await item.loadTransferable(type: Data.self), let image = UIImage(data: data) else {
                    error = "That image couldn't be opened."
                    return
                }
                let codes = QRImageDecoder.decode(image)
                guard let first = codes.first(where: { $0.lowercased().hasPrefix("otpauth") }) ?? codes.first else {
                    error = "No QR code was found in that image."
                    return
                }
                handle(first)
            }
        }
    }

    private func handle(_ raw: String) {
        do {
            let data = try OtpAuthParser.parse(raw)
            Haptics.success(enabled: model.settings.current.haptics)
            torchOn = false
            onScanned(data)
        } catch {
            self.error = (error as? LocalizedError)?.errorDescription ?? "This QR code is not an authenticator code"
            Haptics.error(enabled: model.settings.current.haptics)
            DispatchQueue.main.asyncAfter(deadline: .now() + 1.5) { resumeToken += 1 }
        }
    }

    private var viewfinder: some View {
        RoundedRectangle(cornerRadius: 28, style: .continuous)
            .stroke(LinearGradient(colors: [Palette.cyan, Palette.indigo, Palette.violet], startPoint: .topLeading, endPoint: .bottomTrailing), lineWidth: 4)
            .frame(width: 260, height: 260)
            .shadow(color: Palette.indigo.opacity(0.6), radius: 20)
            .accessibilityHidden(true)
    }

    private var permissionDenied: some View {
        VStack(spacing: 16) {
            Image(systemName: "camera.fill").font(.system(size: 44)).foregroundColor(.white)
            Text("Camera access is off").font(AppFont.title(22)).foregroundColor(.white)
            Text("Allow camera access in Settings to scan QR codes, or scan a QR code from a photo instead.")
                .multilineTextAlignment(.center).foregroundColor(.white.opacity(0.8))
            Button("Open Settings") {
                if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
            }
            .font(.system(size: 16, weight: .semibold))
            .foregroundColor(Palette.cyan)
        }
        .padding(30)
    }

    private func circleButton(_ icon: String, _ label: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: icon).font(.system(size: 18, weight: .semibold)).foregroundColor(.white)
                .frame(width: 46, height: 46).background(.ultraThinMaterial).clipShape(Circle())
        }
        .accessibilityLabel(label)
    }
}
