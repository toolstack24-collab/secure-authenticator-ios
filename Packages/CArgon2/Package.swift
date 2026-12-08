// swift-tools-version:5.9
// Reference implementation of Argon2 (https://github.com/P-H-C/phc-winner-argon2), CC0 / Apache-2.0.
// Only the portable reference code (ref.c) is vendored: no x86 SIMD paths, so it builds for arm64.
import PackageDescription

let package = Package(
    name: "CArgon2",
    platforms: [.iOS(.v16), .macOS(.v13)],
    products: [
        .library(name: "CArgon2", targets: ["CArgon2"]),
    ],
    targets: [
        .target(
            name: "CArgon2",
            path: "Sources/CArgon2",
            publicHeadersPath: "include",
            cSettings: [
                .headerSearchPath("."),
            ]
        ),
    ]
)
