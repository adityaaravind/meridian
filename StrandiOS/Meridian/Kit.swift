import SwiftUI
import StrandDesign

// The parts every Meridian page is built from. The iPhone twin of Android's AuraCards.kt and AuraKit.kt.

/// A card is a button when it opens something, and presses in under the finger.
struct PressIn: ButtonStyle {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed && !reduceMotion ? 0.97 : 1)
            .opacity(configuration.isPressed && reduceMotion ? 0.8 : 1)
            .animation(.spring(response: 0.3, dampingFraction: 0.7), value: configuration.isPressed)
            .contentShape(Rectangle())
    }
}

private struct CardButton: ViewModifier {
    let onOpen: (() -> Void)?

    func body(content: Content) -> some View {
        if let onOpen { Button(action: onOpen) { content }.buttonStyle(PressIn()) } else { content }
    }
}

extension View {
    /// The card's surface: live colour with a [preset], matte glass without one.
    @ViewBuilder func auraSurface(_ preset: AuraPreset?, radius: CGFloat = NoopMetrics.cardRadius) -> some View {
        if let preset { background(AuraSurface(preset: preset, radius: radius)) } else { frostedCardSurface(cornerRadius: radius) }
    }

    func opens(_ action: (() -> Void)?) -> some View { modifier(CardButton(onOpen: action)) }

    /// Matte glass fill with a lit edge, for round buttons, pills and the bar.
    func matteGlass<S: InsettableShape>(_ shape: S) -> some View {
        background(shape.fill(NoopVisualStyle.surface)).overlay(shape.strokeBorder(MatteGlass.lip, lineWidth: 1))
    }

    /// One line that shrinks before it is cut.
    func fits(_ scale: CGFloat = 0.45) -> some View { lineLimit(1).minimumScaleFactor(scale) }
}

func inkOn(_ preset: AuraPreset?) -> Color { preset == nil ? StrandPalette.textPrimary : .white }

/// The card every page is built from. The whole card is the button.
struct AuraCard<Content: View>: View {
    var preset: AuraPreset?
    var gap: CGFloat = 0
    var onOpen: (() -> Void)?
    @ViewBuilder var content: () -> Content

    init(_ preset: AuraPreset? = nil, gap: CGFloat = 0, onOpen: (() -> Void)? = nil, @ViewBuilder content: @escaping () -> Content) {
        self.preset = preset
        self.gap = gap
        self.onOpen = onOpen
        self.content = content
    }

    var body: some View {
        VStack(alignment: .leading, spacing: gap, content: content)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(24)
            .auraSurface(preset)
            .opens(onOpen)
    }
}

/// The top line of a card: its name, and on the right one short fact or an arrow when the card opens a page.
struct CardHead: View {
    let title: String
    var preset: AuraPreset?
    var trailing: String?
    var arrow = false

    init(_ title: String, _ preset: AuraPreset? = nil, trailing: String? = nil, arrow: Bool = false) {
        self.title = title
        self.preset = preset
        self.trailing = trailing
        self.arrow = arrow
    }

    var body: some View {
        HStack(spacing: 8) {
            Text(title).font(StrandFont.headline).lineLimit(2).multilineTextAlignment(.leading).frame(maxWidth: .infinity, alignment: .leading)
            if let trailing { Text(trailing).font(StrandFont.footnote).opacity(0.75).lineLimit(1) }
            if arrow { Image(systemName: "chevron.right").font(.system(size: 14, weight: .semibold)).opacity(0.7).accessibilityHidden(true) }
        }
        .foregroundStyle(inkOn(preset))
    }
}

/// Half a row: a name, one reading and one line about it. The same height wherever it stands.
struct HalfCard: View {
    let title: String
    let value: String
    let note: String
    var preset: AuraPreset?
    var icon: String?
    var onOpen: (() -> Void)?

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack {
                Text(title).font(StrandFont.headline).fits(0.6)
                Spacer(minLength: 4)
                if let icon { Image(systemName: icon).font(.system(size: 17, weight: .semibold)).opacity(0.85).accessibilityHidden(true) }
            }
            Spacer(minLength: 0)
            Text(value).font(StrandFont.dot(40)).fits()
            Text(note).font(StrandFont.footnote).opacity(0.78).lineLimit(3).multilineTextAlignment(.leading)
        }
        .foregroundStyle(inkOn(preset))
        .padding(.horizontal, 22).padding(.vertical, 20)
        .frame(maxWidth: .infinity, alignment: .leading)
        .frame(height: 176)
        .auraSurface(preset)
        .opens(onOpen)
        .accessibilityElement(children: .combine)
    }
}

/// A round matte button with one symbol.
struct RoundButton: View {
    let icon: String
    let label: String
    var size: CGFloat = 48
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: icon).font(.system(size: size * 0.38, weight: .semibold)).foregroundStyle(StrandPalette.textPrimary)
                .frame(width: size, height: size).matteGlass(Circle())
        }
        .buttonStyle(PressIn())
        .accessibilityLabel(label)
    }
}

/// The big lime or white call at the foot of a card or page.
struct AuraCta: View {
    let title: String
    var icon: String?
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 10) {
                if let icon { Image(systemName: icon).font(.system(size: 16, weight: .bold)) }
                Text(title).font(StrandFont.headline).fits(0.7)
            }
            .foregroundStyle(.black).frame(maxWidth: .infinity).frame(height: 56).background(Aura.lime, in: Capsule())
        }
        .buttonStyle(PressIn())
    }
}

// MARK: - Dots and ticks

extension GraphicsContext {
    func dot(_ at: CGPoint, _ r: CGFloat, _ color: Color, _ alpha: Double = 1) {
        fill(Path(ellipseIn: CGRect(x: at.x - r, y: at.y - r, width: r * 2, height: r * 2)), with: .color(color.opacity(alpha)))
    }

    func ray(_ a: CGPoint, _ b: CGPoint, _ width: CGFloat, _ color: Color, _ alpha: Double = 1) {
        var p = Path()
        p.move(to: a)
        p.addLine(to: b)
        stroke(p, with: .color(color.opacity(alpha)), style: StrokeStyle(lineWidth: width, lineCap: .round))
    }

    /// One bar with round ends standing on [bottom]. Without a reading only its foot is drawn.
    func bar(_ x: CGFloat, _ bottom: CGFloat, _ width: CGFloat, _ top: CGFloat?, _ color: Color) {
        guard let top else {
            return fill(Path(roundedRect: CGRect(x: x - width / 2, y: bottom - 3, width: width, height: 3), cornerRadius: 1.5), with: .color(color.opacity(0.25)))
        }
        let h = max(bottom - top, 3)
        fill(Path(roundedRect: CGRect(x: x - width / 2, y: bottom - h, width: width, height: h), cornerRadius: min(width / 2, 9)), with: .color(color))
    }
}

/// Progress as dots: filled up to [fraction], then faint, with a lime marker at the value.
struct DotProgress: View {
    let fraction: Double
    var count = 44
    var ink = Color.white
    var marker = true

    var body: some View {
        Canvas { context, size in
            let f = min(max(fraction, 0), 1)
            for i in 0..<count {
                let p = Double(i) / Double(count - 1)
                context.dot(CGPoint(x: 3 + (size.width - 6) * p, y: size.height / 2), p <= f ? 2.1 : 0.9, ink, p <= f ? 0.95 : 0.5)
            }
            if marker {
                let x = 3 + (size.width - 6) * f
                context.fill(Path(roundedRect: CGRect(x: x - 1.7, y: size.height / 2 - 8, width: 3.4, height: 16), cornerRadius: 1), with: .color(Aura.lime))
            }
        }
        .frame(height: 18)
        .accessibilityHidden(true)
    }
}

/// Progress as [need] dots, [have] of them lit.
struct StepDots: View {
    let have: Int
    let need: Int
    var ink = Color.white

    var body: some View {
        Canvas { context, size in
            for i in 0..<need { context.dot(CGPoint(x: CGFloat(i) * 16 + 8, y: size.height / 2), i < have ? 4.2 : 2.4, i < have ? Aura.lime : ink, i < have ? 1 : 0.6) }
        }
        .frame(width: CGFloat(need) * 16, height: 10)
        .accessibilityHidden(true)
    }
}

/// Monday to Sunday, or any few days: a number on every bar, [names] below, and day [lit] in lime. [top] is a full bar.
struct WeekBars: View {
    let values: [Double?]
    let names: [String]
    let lit: Int
    let top: Double
    let format: (Double) -> String
    var ink = Color.white

    var body: some View {
        Canvas { context, size in
            let slot = size.width / CGFloat(max(values.count, 1))
            let bottom = size.height - 24
            for (i, v) in values.enumerated() {
                let x = (CGFloat(i) + 0.5) * slot
                let y = v.map { bottom - min(max($0 / top, 0.03), 1) * (bottom - 22) }
                context.bar(x, bottom, min(slot * 0.62, 34), y, i == lit ? Aura.lime : ink.opacity(0.75))
                if let y, let v {
                    let number = context.resolve(Text(format(v)).font(StrandFont.dot(15)).foregroundStyle(.white))
                    let room = number.measure(in: CGSize(width: 200, height: 30)).width
                    context.drawLayer { layer in
                        layer.translateBy(x: x, y: y - 11)
                        let k = min(1, slot * 0.96 / max(room, 1))
                        layer.scaleBy(x: k, y: k)
                        layer.draw(number, at: .zero)
                    }
                }
                context.draw(Text(names[i]).font(StrandFont.dot(13)).foregroundStyle(.white), at: CGPoint(x: x, y: size.height - 8))
            }
        }
        .accessibilityElement()
        .accessibilityLabel(values.indices.map { "\(names[$0]): \(values[$0].map(format) ?? "--")" }.joined(separator: ", "))
    }
}

/// A ring of ticks filled to [fraction], with a lime marker at the reading. Nil draws it unlit.
struct AuraDial: View {
    let fraction: Double?
    var ink = Color.white

    var body: some View {
        Canvas { context, size in
            let r = min(size.width, size.height) / 2
            let mid = CGPoint(x: size.width / 2, y: size.height / 2)
            let large = r > 60
            let n = r > 90 ? 72 : large ? 56 : 32
            let at = Int((min(max(fraction ?? 0, 0), 1) * Double(n)).rounded())
            for i in 0..<n {
                let a = Double(i) / Double(n) * 2 * .pi - .pi / 2
                let here = fraction != nil && at > 0 && i == at % n
                let w = large ? 1.7 : 1.3
                let inner = r * (large ? 0.85 : 0.72), outer = r * 0.95 + (here ? (large ? 4 : 1) : 0)
                context.ray(CGPoint(x: mid.x + cos(a) * inner, y: mid.y + sin(a) * inner), CGPoint(x: mid.x + cos(a) * outer, y: mid.y + sin(a) * outer),
                            here ? w * 1.7 : w, here ? Aura.lime : ink, here || (fraction != nil && i < at) ? 0.95 : 0.26)
            }
        }
        .accessibilityHidden(true)
    }
}

// MARK: - Words for numbers

enum Say {
    static func whole(_ v: Double) -> String { v.formatted(.number.precision(.fractionLength(0))) }

    /// "7 h 32 min", in the reader's language.
    static func duration(_ minutes: Double) -> String {
        let m = Int(minutes.rounded())
        let units: Set<Duration.UnitsFormatStyle.Unit> = m >= 60 ? [.hours, .minutes] : [.minutes]
        return Duration.seconds(m * 60).formatted(.units(allowed: units, width: .narrow))
    }

    static func clock(_ date: Date) -> String { date.formatted(date: .omitted, time: .shortened) }

    static func weekday(_ date: Date, _ style: Date.FormatStyle.Symbol.Weekday = .abbreviated) -> String { date.formatted(.dateTime.weekday(style)) }
}
