import SwiftUI
import StrandDesign

/// One of the three scores: its number or what it waits for.
struct Score: Identifiable {
    let id: Int
    let title: String
    let preset: AuraPreset
    /// The number as shown; nil while there is none.
    let value: String?
    let fraction: Double
    /// Shown instead of a number.
    let empty: String
    let status: String
    var note: String?
    /// A score carried over from an earlier day is dimmed and dated, so it cannot pass for today's.
    var dimmed = false
    let door: Door
    let guide: ScoreSection
}

/// The day on one dial. The ring is the clock, midnight at the top: big dots are sleep, orange dots are workouts,
/// small dots are the rest of the day so far. The rays inside it are heart rate. The middle holds one of [scores];
/// the beads under the dial choose which. The four corners lead to what belongs to the moment.
struct DayDial: View {
    let scores: [Score]
    let marks: DayMarks
    let bedtime: Date?
    let coach: Bool
    let go: (Door) -> Void

    @SceneStorage("meridian.dial") private var focus = 1

    var body: some View {
        let m = scores[min(max(focus, 0), scores.count - 1)]
        VStack(spacing: 0) {
            ZStack {
                Button { go(m.door) } label: { DialFace(score: m, marks: marks, bedtime: bedtime) }
                    .buttonStyle(PressIn())
                    .frame(maxWidth: 336).aspectRatio(1, contentMode: .fit)
                    .accessibilityElement(children: .ignore)
                    .accessibilityLabel([m.title, m.value ?? m.empty, m.status].joined(separator: ", "))
                    .accessibilityAddTraits(.isButton)
                VStack {
                    HStack {
                        if coach { RoundButton(icon: "sparkles", label: tr("nav_coach")) { go(.more(.coach)) } }
                        Spacer()
                        RoundButton(icon: "info", label: m.title) { go(.guide(m.guide)) }
                    }
                    Spacer()
                    HStack {
                        RoundButton(icon: "heart", label: tr("nav_live")) { go(.more(.live)) }
                        Spacer()
                        RoundButton(icon: "chart.bar.fill", label: tr("nav_trends")) { go(.more(.trends)) }
                    }
                }
            }
            .fixedSize(horizontal: false, vertical: true)
            legend
            HStack(spacing: 8) {
                ForEach(scores) { s in ScoreBead(score: s, on: s.id == m.id) { focus = s.id } }
            }
            .padding(.top, 14)
        }
        .sensoryFeedback(.selection, trigger: focus)
    }

    /// What the dots mean, for the kinds that are on the dial today.
    private var legend: some View {
        HStack(spacing: 16) {
            if marks.hasSleep { mark(.white, tr("dial_asleep")) }
            if marks.hasWorkout { mark(DialFace.workout, tr("dial_workout")) }
            if let bedtime { mark(Aura.lime, tr("dial_bed", Say.clock(bedtime))) }
        }
        .padding(.top, 10)
    }

    private func mark(_ color: Color, _ text: String) -> some View {
        HStack(spacing: 6) {
            Circle().fill(color).frame(width: 7, height: 7)
            Text(text).font(StrandFont.footnote).foregroundStyle(StrandPalette.textSecondary).lineLimit(1)
        }
    }
}

private struct DialFace: View {
    static let workout = Color(rgb: 0xFFB066)

    let score: Score
    let marks: DayMarks
    let bedtime: Date?

    var body: some View {
        GeometryReader { box in
            let side = min(box.size.width, box.size.height)
            ZStack {
                AuraSurface(preset: score.preset, radius: side / 2)
                Canvas { context, size in draw(context, size) }
                VStack(spacing: 2) {
                    Text(score.title).font(StrandFont.headline).opacity(0.8)
                    if let value = score.value {
                        Text(value).font(StrandFont.dot(value.count > 2 ? 58 : 76)).fits(0.6).contentTransition(.numericText())
                        Text(score.status).font(StrandFont.headline).fits(0.6)
                        if let note = score.note { Text(note).font(StrandFont.footnote).opacity(0.75).lineLimit(2).minimumScaleFactor(0.7) }
                    } else {
                        Text(score.empty).font(StrandFont.title2).lineLimit(3).minimumScaleFactor(0.6)
                        if let note = score.note { Text(note).font(StrandFont.footnote).opacity(0.75).lineLimit(3).minimumScaleFactor(0.7) }
                    }
                }
                .multilineTextAlignment(.center)
                .frame(width: side * 0.44)
                .opacity(score.dimmed ? 0.8 : 1)
                .animation(.snappy, value: score.id)
            }
            .foregroundStyle(.white)
            .frame(width: box.size.width, height: box.size.height)
        }
    }

    private func draw(_ context: GraphicsContext, _ size: CGSize) {
        let mid = CGPoint(x: size.width / 2, y: size.height / 2)
        let ring = min(size.width, size.height) / 2 - 17
        let floor = ring - 40
        func at(_ slot: Double, _ r: CGFloat) -> CGPoint {
            let a = 2 * Double.pi * slot / Double(DayMarks.count) - .pi / 2
            return CGPoint(x: mid.x + r * cos(a), y: mid.y + r * sin(a))
        }
        for (i, kind) in marks.slots.enumerated() {
            let p = at(Double(i) + 0.5, ring)
            switch kind {
            case .asleep: context.dot(p, 4.2, .white)
            case .before: context.dot(p, 4.2, .white, 0.45)
            case .workout: context.dot(p, 4.8, Self.workout)
            case .awake: context.dot(p, 1.9, .white, 0.8)
            case .ahead: context.dot(p, 1.3, .white, 0.35)
            }
            if let beat = marks.pulse[i] {
                context.ray(at(Double(i) + 0.5, floor), at(Double(i) + 0.5, floor + 2 + 24 * beat), 2.2, .white, 0.45 + 0.5 * beat)
            }
        }
        for hour in stride(from: 0, to: 24, by: 6) {
            context.draw(Text(String(hour)).font(StrandFont.doto(13, relativeTo: nil)).foregroundStyle(.white.opacity(0.7)), at: at(Double(hour * 4), floor - 15))
        }
        context.ray(at(marks.now, ring - 40), at(marks.now, ring + 9), 3.2, Aura.lime)
        if let bedtime {
            let slot = DayMarks.slot(bedtime)
            context.ray(at(slot, ring - 7), at(slot, ring + 9), 3.2, Aura.lime)
        }
    }
}

/// One score under the dial: its number and name. The chosen one carries its colour and sits in the dial.
private struct ScoreBead: View {
    let score: Score
    let on: Bool
    let pick: () -> Void

    var body: some View {
        Button(action: pick) {
            VStack(spacing: 2) {
                Text(score.value ?? "--").font(StrandFont.dot(24)).fits()
                Text(score.title).font(StrandFont.footnote).foregroundStyle(on ? .white : StrandPalette.textSecondary).fits(0.6)
                DotProgress(fraction: score.fraction, count: 14, ink: on ? .white : StrandPalette.textPrimary).padding(.horizontal, 10)
            }
            .foregroundStyle(on ? .white : StrandPalette.textPrimary)
            .padding(.horizontal, 8).padding(.top, 10).padding(.bottom, 4)
            .frame(maxWidth: .infinity, minHeight: 76)
            .modifier(BeadSurface(preset: on ? score.preset : nil))
        }
        .buttonStyle(PressIn())
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(on ? [.isSelected] : [])
    }
}

private struct BeadSurface: ViewModifier {
    let preset: AuraPreset?

    func body(content: Content) -> some View {
        if let preset { content.background(AuraSurface(preset: preset, radius: 30)) } else { content.matteGlass(RoundedRectangle(cornerRadius: 30, style: .continuous)) }
    }
}
