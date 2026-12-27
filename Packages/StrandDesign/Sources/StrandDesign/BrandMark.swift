import SwiftUI

// MARK: - BrandMark — the NOOP logo mark (Titanium & Gold)
//
// The app's identity glyph, rendered natively for use as a hero on onboarding,
// "about", and empty states. Per the design handoff ("Engraved" app-icon
// direction + the brand glyph spec):
//
//   • a circular DEEP-NAVY tile (Circle filled with the navy ramp, a faint top
//     sheen, and a 1px hairline rim), over which sits
//   • an OPEN GOLD recovery ring — an ~80% arc starting at 12 o'clock (-90°) and
//     sweeping clockwise, stroked with the gold ramp and round-capped (a THICK
//     stroke to match the app icon), and
//   • a solid GOLD CORE DOT centred ("on-device core").
//
// Gold-on-navy, matching the app icon (the maintainer's brand direction, 2026-06-15).
//
// It reads as the "O" in NOOP and as a small echo of the hero recovery ring.
// CLEAN and flat by design: no bloom, no shadow, no glow — the titanium does the
// depth via its gradient + sheen, the gold ring does the accent. Everything is
// driven off a single `size`, so the mark stays crisp from a 28pt list avatar up
// to a 120pt onboarding hero.

public struct BrandMark: View {

    /// Edge length of the square mark; everything scales from this.
    public var size: CGFloat

    public init(size: CGFloat = 120) {
        self.size = size
    }

    // The open ring sweeps ~80% of a full turn (≈291° of 364, per the logo spec),
    // starting at 12 o'clock and going clockwise — the same orientation as the
    // hero recovery ring, so the two read as one family.
    /// The app icon as a coin: a day of dots, split by the meridian.
    public var body: some View {
        Canvas { context, canvas in
            let u = canvas.width / 72
            let mid = CGPoint(x: canvas.width / 2, y: canvas.height / 2)
            context.fill(Path(ellipseIn: CGRect(origin: .zero, size: canvas)), with: .color(Color(hex: "#5B2A86")))
            for (x, y, r, hex) in [(66.0, 2.0, 62.0, "#FF7EB6"), (6, 12, 50, "#C04BD0"), (2, 74, 56, "#2A2BB8"), (72, 76, 46, "#FFA26B")] {
                context.fill(Path(ellipseIn: CGRect(origin: .zero, size: canvas)),
                             with: .radialGradient(Gradient(colors: [Color(hex: hex), Color(hex: hex).opacity(0)]),
                                                   center: CGPoint(x: x * u, y: y * u), startRadius: 0, endRadius: r * u))
            }
            let shade = Color(hex: "#07030C")
            context.fill(Path(ellipseIn: CGRect(origin: .zero, size: canvas)),
                         with: .radialGradient(Gradient(stops: [.init(color: shade, location: 0), .init(color: shade, location: 0.55), .init(color: shade.opacity(0), location: 1)]),
                                               center: mid, startRadius: 0, endRadius: 36 * u))
            for i in 0..<24 where i % 12 != 0 && i % 12 != 11 {
                let angle = (Double(i) + 0.5) / 24 * 2 * .pi
                let r = i < 12 ? 1.9 * u : 1.15 * u
                let at = CGPoint(x: mid.x + sin(angle) * 22.5 * u, y: mid.y - cos(angle) * 22.5 * u)
                context.fill(Path(ellipseIn: CGRect(x: at.x - r, y: at.y - r, width: r * 2, height: r * 2)), with: .color(.white.opacity(i < 12 ? 1 : 0.55)))
            }
            var hand = Path()
            hand.move(to: CGPoint(x: mid.x, y: mid.y - 27 * u))
            hand.addLine(to: CGPoint(x: mid.x, y: mid.y + 27 * u))
            for w in [12.0, 9, 6.4, 4.5] { context.stroke(hand, with: .color(Color(hex: "#D4F53C").opacity(0.1)), style: StrokeStyle(lineWidth: w * u, lineCap: .round)) }
            context.stroke(hand, with: .color(Color(hex: "#E2FF4A")), style: StrokeStyle(lineWidth: 2.2 * u, lineCap: .round))
        }
        .frame(width: size, height: size)
        .clipShape(Circle())
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text(verbatim: "Meridian"))
        .accessibilityAddTraits(.isImage)
    }
}

#if DEBUG
#Preview("BrandMark — sizes") {
    VStack(spacing: 40) {
        BrandMark(size: 120)
        HStack(spacing: 28) {
            BrandMark(size: 72)
            BrandMark(size: 44)
            BrandMark(size: 28)
        }
    }
    .padding(48)
    .frame(width: 420, height: 460)
    .background(StrandPalette.surfaceBase)
    .preferredColorScheme(.dark)
}
#endif
