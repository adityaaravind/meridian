import SwiftUI
import StrandDesign

/// One card look. Colours are 0xRRGGBB. The four reach values say how far colour comes in from the left, top,
/// right and bottom, as a fraction of the short side. The same numbers as Android's `Aura.kt`.
struct AuraPreset: Equatable {
    var core: Int, deep: Int, mid: Int, rim: Int, rim2: Int
    var left: Double, top: Double, right: Double, bottom: Double
    var blur: Double
    var halo = 0.25
    var flow = 0.11
    var blob = 0, blobX = 0.5, blobY = 0.5, blobR = 0.1, blobA = 0.0
}

extension AuraPreset {
    static let charge = AuraPreset(core: 0x26071D, deep: 0x26071D, mid: 0x67266F, rim: 0xC35399, rim2: 0xD968A8, left: -0.094, top: 0.13, right: -0.079, bottom: -0.35, blur: 0.34, halo: 0.75)
    static let rest = AuraPreset(core: 0x000210, deep: 0x040823, mid: 0x141C62, rim: 0x655D99, rim2: 0x4A49A0, left: 0.024, top: 0.069, right: 0.023, bottom: -0.02, blur: 0.287, halo: 0.4)
    static let slate = AuraPreset(core: 0x020202, deep: 0x010101, mid: 0x0F0E11, rim: 0x2F2E35, rim2: 0x26252B, left: -0.004, top: -0.01, right: -0.008, bottom: -0.005, blur: 0.342)
    static let navy = AuraPreset(core: 0x020214, deep: 0x040822, mid: 0x0B1143, rim: 0x121C5F, rim2: 0x18267C, left: 0.068, top: -0.6, right: 0.077, bottom: -0.038, blur: 0.562)
    static let effort = AuraPreset(core: 0x000000, deep: 0x431E19, mid: 0x904235, rim: 0xC94735, rim2: 0xE0532F, left: -0.083, top: -0.231, right: -0.088, bottom: 0.143, blur: 0.25)
    static let wind = AuraPreset(core: 0x171A26, deep: 0x08164A, mid: 0x013EB5, rim: 0x85A1E5, rim2: 0xA298D5, left: 0.032, top: 0.082, right: 0.016, bottom: 0.068, blur: 0.316)
    static let weather = AuraPreset(core: 0x9A0454, deep: 0x4F0341, mid: 0x900030, rim: 0xE9353A, rim2: 0xD65A55, left: -0.042, top: 0.086, right: -0.049, bottom: 0.067, blur: 0.317, blob: 0x160D5F, blobX: 0.494, blobY: 0.227, blobR: 0.356, blobA: 0.223)
    static let heart = AuraPreset(core: 0x000000, deep: 0x000000, mid: 0x440A09, rim: 0x721616, rim2: 0x8A1D14, left: 0.006, top: 0.019, right: -0.004, bottom: 0.01, blur: 0.373)
    static let hrv = AuraPreset(core: 0x000000, deep: 0x000000, mid: 0x42051E, rim: 0x6D0F34, rim2: 0x85133F, left: 0.043, top: 0.105, right: 0.043, bottom: 0.111, blur: 0.317)
    static let spo2 = AuraPreset(core: 0x000000, deep: 0x000000, mid: 0x1E0D4A, rim: 0x361980, rim2: 0x4A22A6, left: 0.01, top: 0.006, right: 0.002, bottom: 0.003, blur: 0.33)
    static let resp = AuraPreset(core: 0x090F0A, deep: 0x000000, mid: 0x042D1A, rim: 0x09452C, rim2: 0x0B5B3A, left: 0.005, top: 0.029, right: 0.003, bottom: 0.01, blur: 0.326)
    static let body = AuraPreset(core: 0x040405, deep: 0x000000, mid: 0x44180D, rim: 0x6D2616, rim2: 0x8A2F1A, left: 0.154, top: 0.037, right: 0.146, bottom: 0.039, blur: 0.392)
    static let indigo = AuraPreset(core: 0x050305, deep: 0x151335, mid: 0x201E52, rim: 0x342D95, rim2: 0x4A40C0, left: -0.007, top: -0.006, right: -0.012, bottom: -0.011, blur: 0.296)
    static let forest = AuraPreset(core: 0x050D18, deep: 0x020B15, mid: 0x0E2924, rim: 0x2D7348, rim2: 0x3FAE6A, left: 0.024, top: 0.046, right: 0.033, bottom: 0.028, blur: 0.114, blob: 0x2459B1, blobX: 0.492, blobY: 0.162, blobR: 0.43, blobA: 0.839)
    static let ocean = AuraPreset(core: 0x1F4585, deep: 0x1F4685, mid: 0x1E4E8A, rim: 0x25818D, rim2: 0x2F8FA8, left: 0.029, top: 0.017, right: 0.032, bottom: 0.352, blur: 0.16)
    static let orange = AuraPreset(core: 0xD3650C, deep: 0xD1650E, mid: 0xD46909, rim: 0xE59650, rim2: 0xF0A050, left: 0.038, top: 0.037, right: 0.04, bottom: 0.035, blur: 0.138, blob: 0xF4CFA4, blobX: 0.637, blobY: 0.578, blobR: 0.2, blobA: 0.557)
    static let moss = AuraPreset(core: 0x874300, deep: 0x515A4E, mid: 0x495B57, rim: 0x3F709A, rim2: 0x5B6FAE, left: -0.024, top: -0.001, right: -0.039, bottom: 0.481, blur: 0.307, blob: 0xAA5D31, blobX: 0.308, blobY: 0.134, blobR: 0.453, blobA: 0.723)
    static let lampW = AuraPreset(core: 0x070A0A, deep: 0x1D1A18, mid: 0x877B6C, rim: 0xFADEBD, rim2: 0xFFD2A0, left: -0.07, top: 0.452, right: -0.064, bottom: -0.246, blur: 0.328)
    static let lampR = AuraPreset(core: 0x0F100F, deep: 0x673C35, mid: 0xB06053, rim: 0xF5816E, rim2: 0xFF9A7A, left: -0.082, top: 0.445, right: -0.084, bottom: -0.231, blur: 0.225)
    static let lampB = AuraPreset(core: 0x101010, deep: 0x434465, mid: 0x63679B, rim: 0x8489D5, rim2: 0xA08CE6, left: -0.096, top: 0.435, right: -0.095, bottom: -0.243, blur: 0.226)
    static let lampG = AuraPreset(core: 0x0D0C0D, deep: 0x363636, mid: 0x525252, rim: 0x636363, rim2: 0x56565C, left: -0.229, top: -0.6, right: -0.227, bottom: 0.373, blur: 0.367)
    static let lampL = AuraPreset(core: 0x000705, deep: 0x893345, mid: 0xD0606D, rim: 0xEC968C, rim2: 0xE07A90, left: -0.276, top: 0.25, right: -0.282, bottom: -0.6, blur: 0.441)
    static let magenta = AuraPreset(core: 0x0D0A1D, deep: 0x670E45, mid: 0xB2135B, rim: 0xAE3C7A, rim2: 0xD84F8C, left: -0.059, top: -0.422, right: -0.029, bottom: 0.217, blur: 0.378)
    static let azure = AuraPreset(core: 0x0A0642, deep: 0x0D41B2, mid: 0x2A87DD, rim: 0x6D8AD2, rim2: 0x8FB2EE, left: -0.033, top: 0.024, right: -0.051, bottom: 0.218, blur: 0.303)
    static let dusk = AuraPreset(core: 0x6C6CC7, deep: 0x272A45, mid: 0x1D1D28, rim: 0x131313, rim2: 0x131313, left: -0.37, top: 0.436, right: -0.529, bottom: -0.593, blur: 0.333, blob: 0xA79BE6, blobX: 0.86, blobY: 1.02, blobR: 0.34, blobA: 0.8)
    static let blaze = AuraPreset(core: 0xC1584E, deep: 0x432926, mid: 0x2B1F1E, rim: 0x131313, rim2: 0x131313, left: -0.6, top: 0.5, right: -0.6, bottom: -0.6, blur: 0.373, blob: 0xCDB2AB, blobX: 0.94, blobY: 1.0, blobR: 0.26, blobA: 0.7)
    static let mint = AuraPreset(core: 0x8FC1B0, deep: 0x305248, mid: 0x1F2A25, rim: 0x141414, rim2: 0x141414, left: -0.437, top: 0.468, right: -0.6, bottom: -0.6, blur: 0.418, blob: 0x5FC3A2, blobX: 0.1, blobY: 1.0, blobR: 0.36, blobA: 0.8)
    static let sage = AuraPreset(core: 0x04040F, deep: 0x0B1218, mid: 0x3F5C50, rim: 0x86AE9A, rim2: 0x789F8C, left: 0.05, top: 0.07, right: 0.05, bottom: 0.05, blur: 0.36)
    static let orchid = AuraPreset(core: 0x4C0F3A, deep: 0xA42068, mid: 0xD9569F, rim: 0xCFA0C9, rim2: 0xDA82BC, left: 0.03, top: 0.05, right: 0.03, bottom: 0.03, blur: 0.4)
    static let ember = AuraPreset(core: 0xB04F2B, deep: 0xB04F2B, mid: 0xB4532E, rim: 0xBE5C38, rim2: 0xB24E2A, left: 0.0, top: 0.0, right: 0.0, bottom: 0.0, blur: 0.2, blob: 0x3246C8, blobX: 0.84, blobY: 0.28, blobR: 0.34, blobA: 0.95)
    static let glass = AuraPreset(core: 0x111113, deep: 0x131315, mid: 0x17171A, rim: 0x1C1C20, rim2: 0x1A1A1E, left: 0.0, top: 0.05, right: 0.0, bottom: 0.0, blur: 0.4, flow: 0)
    static let dawn = AuraPreset(core: 0x140A2C, deep: 0x26145A, mid: 0x7A3F96, rim: 0xF09A78, rim2: 0xF6C08A, left: 0.02, top: 0.06, right: 0.02, bottom: 0.10, blur: 0.34, halo: 0.6)
}

enum Aura {
    static let lime = Color(rgb: 0xD8F04A)
}

/// The moving colour behind a page.
struct FlowPreset: Equatable {
    var a: Int, b: Int, c: Int

    static let welcome = FlowPreset(a: 0xC35399, b: 0x1B2A9A, c: 0xE0582F)
    static let rest = FlowPreset(a: 0x6B62C8, b: 0x121A66, c: 0x8FA8FF)
    static let effort = FlowPreset(a: 0xE0532F, b: 0x4A160E, c: 0xF2A24A)
    static let mind = FlowPreset(a: 0xF09A78, b: 0x2A1658, c: 0x9A7BF0)
    static let system = FlowPreset(a: 0x4A4C5C, b: 0x15161C, c: 0x6E6A78)
}

extension Color {
    init(rgb: Int) {
        self.init(.sRGB, red: Double(rgb >> 16 & 0xFF) / 255, green: Double(rgb >> 8 & 0xFF) / 255, blue: Double(rgb & 0xFF) / 255, opacity: 1)
    }
}

private extension Shader.Argument {
    static func rgb(_ v: Int) -> Shader.Argument {
        .float3(Double(v >> 16 & 0xFF) / 255, Double(v >> 8 & 0xFF) / 255, Double(v & 0xFF) / 255)
    }
}

/// Card outline with superellipse corners, the same curve the shader uses for its edge light.
struct Squircle: Shape {
    var radius: CGFloat = NoopMetrics.cardRadius

    func path(in rect: CGRect) -> Path {
        let r = min(radius, min(rect.width, rect.height) / 2)
        guard r > 0 else { return Path(rect) }
        var path = Path()
        let centres = [(rect.maxX - r, rect.maxY - r), (rect.minX + r, rect.maxY - r), (rect.minX + r, rect.minY + r), (rect.maxX - r, rect.minY + r)]
        for (quarter, centre) in centres.enumerated() {
            for i in 0...14 {
                let a = (Double(quarter) + Double(i) / 14) * .pi / 2
                let x = centre.0 + (cos(a) < 0 ? -1 : 1) * pow(abs(cos(a)), 2 / 2.6) * r
                let y = centre.1 + (sin(a) < 0 ? -1 : 1) * pow(abs(sin(a)), 2 / 2.6) * r
                if path.isEmpty { path.move(to: CGPoint(x: x, y: y)) } else { path.addLine(to: CGPoint(x: x, y: y)) }
            }
        }
        path.closeSubpath()
        return path
    }
}

/// Runs its content on the shared clock, about 30 times a second. Stands still for Reduce Motion and Low Power Mode.
private struct AuraTime<Content: View>: View {
    var moves = true
    @ViewBuilder var content: (Double) -> Content
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.scenePhase) private var phase
    private static var start: Date { AuraEpoch.start }

    var body: some View {
        let still = !moves || reduceMotion || ProcessInfo.processInfo.isLowPowerModeEnabled || phase == .background
        TimelineView(.animation(minimumInterval: 1 / 30, paused: still)) { line in
            content(still ? 6 : 6 + line.date.timeIntervalSince(Self.start))
        }
    }
}

private enum AuraEpoch { static let start = Date() }

/// The live colour of a card.
struct AuraSurface: View {
    let preset: AuraPreset
    var radius: CGFloat = NoopMetrics.cardRadius
    var edge = 0.16
    @State private var seed = Double(Int.random(in: 0..<40)) * 7.3

    var body: some View {
        GeometryReader { geo in
            AuraTime(moves: preset.flow > 0) { time in
                Rectangle().fill(Color(rgb: preset.core)).colorEffect(shader(geo.size, time + seed))
            }
        }
        .clipShape(Squircle(radius: radius))
        .accessibilityHidden(true)
    }

    private func shader(_ size: CGSize, _ time: Double) -> Shader {
        let p = preset
        return ShaderLibrary.meridianAura(
            .float2(max(size.width, 1), max(size.height, 1)), .float3(time, 0, 0),
            .float4(min(radius, min(size.width, size.height) / 2), p.blur, p.flow, p.halo), .float2(edge, 0.032),
            .float4(p.left, p.top, p.right, p.bottom),
            .rgb(p.core), .rgb(p.deep), .rgb(p.mid), .rgb(p.rim), .rgb(p.rim2), .rgb(p.blob), .float4(p.blobX, p.blobY, p.blobR, p.blobA))
    }
}

/// Moving colour that fills its space. [orb] is centre x, centre y, radius and softness; a radius of 0 fills it all.
struct AuraFlow: View {
    let preset: FlowPreset
    var orb: (Double, Double, Double, Double) = (0, 0, 0, 0)
    var fade: (Double, Double) = (2, 3)

    var body: some View {
        GeometryReader { geo in
            AuraTime { time in
                Rectangle().fill(.black).colorEffect(ShaderLibrary.meridianFlow(
                    .float2(max(geo.size.width, 1), max(geo.size.height, 1)), .float3(time, 0, 0),
                    .rgb(preset.a), .rgb(preset.b), .rgb(preset.c), .float3(0, 0, 0),
                    .float4(orb.0, orb.1, orb.2, orb.3), .float2(fade.0, fade.1)))
            }
        }
        .accessibilityHidden(true)
    }
}

/// What stands behind every page: the page's moving colour at the top, melting into a black field of faint dots.
struct AuraBackdrop: View {
    var flow = FlowPreset.system
    @Environment(\.colorScheme) private var scheme

    var body: some View {
        ZStack(alignment: .top) {
            StrandPalette.surfaceBase
            if scheme == .dark { AuraFlow(preset: flow, fade: (0, 0.98)).frame(height: 460).opacity(0.8) }
            Canvas { context, size in
                var dots = Path()
                for x in stride(from: 6.5, to: size.width, by: 13) {
                    for y in stride(from: 6.5, to: size.height, by: 13) { dots.addEllipse(in: CGRect(x: x - 0.75, y: y - 0.75, width: 1.5, height: 1.5)) }
                }
                context.fill(dots, with: .color(scheme == .dark ? .white.opacity(0.07) : .black.opacity(0.08)))
            }
        }
        .ignoresSafeArea()
        .accessibilityHidden(true)
    }
}
