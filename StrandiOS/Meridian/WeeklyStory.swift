import SwiftUI
import StrandAnalytics
import StrandDesign

extension StoryDay.Kind {
    var title: String {
        switch self {
        case .night: tr("story_night")
        case .hardest: tr("story_hardest")
        case .calmest: tr("story_calmest")
        }
    }
    var preset: AuraPreset {
        switch self {
        case .night: .rest
        case .hardest: .effort
        case .calmest: .sage
        }
    }
    /// What a full bar is worth.
    var top: Double { self == .calmest ? 3 : 100 }

    func text(_ v: Double, _ scale: EffortScale) -> String {
        switch self {
        case .night: Say.whole(v)
        case .hardest: UnitFormatter.effortDisplay(v, scale: scale)
        case .calmest: v.formatted(.number.precision(.fractionLength(1)))
        }
    }

    /// What the bars count, in words.
    func meaning(_ scale: EffortScale) -> String {
        switch self {
        case .night: tr("story_means_sleep")
        case .hardest: tr("story_means_effort", UnitFormatter.effortScaleMax(scale))
        case .calmest: tr("story_means_stress")
        }
    }
}

/// "21 - 27 Dec 2026"
private func weekRange(_ monday: String) -> String {
    guard let from = DayKey.date(monday), let to = DayKey.date(WeeklyDigestEngine.addDays(monday, 6)) else { return "" }
    return (from..<to).formatted(.interval.day().month(.abbreviated).year())
}

/// The card that opens the story: the first story, its day and its number.
struct StoryEntry: View {
    let go: (Door) -> Void
    @EnvironmentObject private var day: DayModel
    @AppStorage(UnitPrefs.effortScaleKey) private var scaleRaw = EffortScale.hundred.rawValue

    var body: some View {
        if let first = day.stories.first {
            let scale = UnitPrefs.resolveEffortScale(scaleRaw)
            AuraCard(.orchid, gap: 12, onOpen: { go(.story) }) {
                CardHead(tr("story_title"), .orchid, arrow: true)
                HStack(alignment: .bottom) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(first.kind.title).font(StrandFont.subhead).opacity(0.85)
                        Text(DayKey.weekday(WeeklyDigestEngine.addDays(day.storyMonday, first.index), .wide)).font(StrandFont.dot(30)).fits()
                    }
                    Spacer()
                    Text(first.kind.text(first.value, scale)).font(StrandFont.dot(48)).lineLimit(1)
                }
                DotProgress(fraction: first.value / first.kind.top)
            }
            .foregroundStyle(.white)
        }
    }
}

/// The week in a few full-screen cards: best night, hardest day, calmest day, and what changed.
struct WeeklyStoryView: View {
    let stories: [StoryDay]
    let monday: String
    let digest: WeeklyDigest?
    let close: () -> Void

    @AppStorage(UnitPrefs.effortScaleKey) private var scaleRaw = EffortScale.hundred.rawValue
    @State private var page = 0

    private var scale: EffortScale { UnitPrefs.resolveEffortScale(scaleRaw) }
    private var changes: [WeeklyMetricSummary] { digest?.metrics.filter { $0.thisWeek.n > 0 && $0.weekOverWeek.previous.n > 0 } ?? [] }
    private var count: Int { stories.count + (changes.isEmpty ? 0 : 1) }

    var body: some View {
        VStack(spacing: 14) {
            HStack(spacing: 10) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(tr("story_title")).font(StrandFont.dot(28))
                    Text(weekRange(monday)).font(StrandFont.subhead).foregroundStyle(StrandPalette.textSecondary)
                }
                Spacer()
                if let picture { ShareLink(item: picture, preview: SharePreview(tr("story_title"), image: picture)) { roundIcon("square.and.arrow.up") }.accessibilityLabel(tr("story_share")) }
                Button(action: close) { roundIcon("xmark") }.accessibilityLabel(tr("story_close"))
            }
            .padding(.horizontal, 24).padding(.top, 12)
            TabView(selection: $page) {
                ForEach(0..<count, id: \.self) { i in card(i, still: false).padding(.horizontal, 16).tag(i) }
            }
            .tabViewStyle(.page(indexDisplayMode: .never))
            HStack(spacing: 8) {
                ForEach(0..<count, id: \.self) { i in Circle().fill(.white.opacity(i == page ? 1 : 0.4)).frame(width: i == page ? 7 : 5, height: i == page ? 7 : 5) }
            }
            .accessibilityHidden(true)
            AuraCta(title: tr(page >= count - 1 ? "story_done" : "story_next"), icon: page >= count - 1 ? "checkmark" : "arrow.right") {
                if page >= count - 1 { close() } else { withAnimation { page += 1 } }
            }
            .padding(.horizontal, 16).padding(.bottom, 8)
        }
        .foregroundStyle(StrandPalette.textPrimary)
        .background { AuraBackdrop(flow: .welcome).ignoresSafeArea() }
    }

    private func roundIcon(_ name: String) -> some View {
        Image(systemName: name).font(.system(size: 18, weight: .semibold)).frame(width: 48, height: 48).matteGlass(Circle()).foregroundStyle(StrandPalette.textPrimary)
    }

    @ViewBuilder private func card(_ i: Int, still: Bool) -> some View {
        if i < stories.count { StoryPage(story: stories[i], monday: monday, scale: scale, still: still) } else { ChangePage(changes: changes, scale: scale, still: still) }
    }

    /// The page on screen as a picture, with where the app comes from on it. Drawn when the page changes.
    private var picture: Image? {
        let view = VStack(spacing: 18) {
            card(min(page, count - 1), still: true).frame(width: 360, height: 560)
            HStack {
                Text("Meridian").font(StrandFont.headline)
                Spacer()
                Text("github.com/adityaaravind/meridian").font(StrandFont.footnote).opacity(0.7)
            }
            .foregroundStyle(.white)
        }
        .padding(24).background(.black).environment(\.colorScheme, .dark)
        let renderer = ImageRenderer(content: view)
        renderer.scale = 3
        return renderer.uiImage.map(Image.init(uiImage:))
    }
}

/// A story card's surface. Pictures cannot hold the live shader, so they get the same colours as a still gradient.
private struct StorySurface: ViewModifier {
    let preset: AuraPreset
    let still: Bool

    func body(content: Content) -> some View {
        if still {
            content.background(
                RoundedRectangle(cornerRadius: NoopMetrics.cardRadius, style: .continuous)
                    .fill(LinearGradient(colors: [preset.core, preset.deep, preset.mid, preset.rim].map { Color(rgb: $0) }, startPoint: .top, endPoint: .bottom)))
        } else { content.background(AuraSurface(preset: preset)) }
    }
}

private struct StoryPage: View {
    let story: StoryDay
    let monday: String
    let scale: EffortScale
    let still: Bool

    var body: some View {
        let text = story.kind.text(story.value, scale)
        VStack(alignment: .leading, spacing: 0) {
            Text(story.kind.title).font(StrandFont.title2).opacity(0.85)
            Text(DayKey.weekday(WeeklyDigestEngine.addDays(monday, story.index), .wide)).font(StrandFont.dot(38)).fits()
            Spacer(minLength: 0)
            Text(text).font(StrandFont.dot(text.count > 3 ? 92 : 124)).fits()
            Text(tr("story_average", story.kind.text(story.average, scale))).font(StrandFont.subhead).opacity(0.85)
            Spacer(minLength: 0)
            WeekBars(values: story.week, names: (0..<7).map { DayKey.weekday(WeeklyDigestEngine.addDays(monday, $0), .narrow) }, lit: story.index, top: story.kind.top, format: { story.kind.text($0, scale) }).frame(height: 180)
            Text(story.kind.meaning(scale)).font(StrandFont.footnote).opacity(0.8).padding(.top, 8)
        }
        .foregroundStyle(.white)
        .padding(.horizontal, 30).padding(.vertical, 36)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
        .modifier(StorySurface(preset: story.kind.preset, still: still))
    }
}

/// This week against the one before, a row per score. Dots to the right of the mark are a change for the better.
private struct ChangePage: View {
    let changes: [WeeklyMetricSummary]
    let scale: EffortScale
    let still: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(tr("story_changed")).font(StrandFont.dot(34)).fits()
            Text(tr("story_versus")).font(StrandFont.subhead).opacity(0.85)
            ForEach(changes, id: \.metric) { s in
                Spacer(minLength: 6)
                VStack(alignment: .leading, spacing: 6) {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(name(s.metric)).font(StrandFont.headline)
                            Text(shown(s, s.wowDelta, signed: true)).font(StrandFont.subhead).opacity(0.85)
                        }
                        Spacer()
                        Text(shown(s, s.thisWeek.mean)).font(StrandFont.dot(30)).lineLimit(1)
                    }
                    Canvas { context, size in
                        let n = 24, mid = n / 2
                        let move = min(12, Int((abs(s.normalisedMove) * 12).rounded())) * s.wowGoodness
                        let tint = s.isRoughComparison ? Color.white : move >= 0 ? Aura.lime : Color(rgb: 0xFF8A73)
                        for i in 0...n {
                            let on = move > 0 ? i > mid && i <= mid + move : i < mid && i >= mid + move
                            context.dot(CGPoint(x: 4 + (size.width - 8) * Double(i) / Double(n), y: size.height / 2), on ? 3.4 : 1.2, on ? tint : .white, on ? 1 : 0.5)
                        }
                        context.ray(CGPoint(x: size.width / 2, y: 1), CGPoint(x: size.width / 2, y: size.height - 1), 2, .white, 0.8)
                    }
                    .frame(height: 16)
                }
                .accessibilityElement(children: .combine)
            }
            Spacer(minLength: 6)
            Text(tr("story_better")).font(StrandFont.footnote).opacity(0.75)
        }
        .foregroundStyle(.white)
        .padding(.horizontal, 30).padding(.vertical, 36)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
        .modifier(StorySurface(preset: .orchid, still: still))
    }

    private func name(_ m: WeeklyMetric) -> String { String(localized: String.LocalizationValue(m.label)) }

    private func shown(_ s: WeeklyMetricSummary, _ v: Double, signed: Bool = false) -> String {
        let whoop = s.metric == .effort && scale == .whoop
        let n = (whoop ? UnitFormatter.effortValue(v, scale: scale) : v).formatted(.number.precision(.fractionLength(whoop ? 1 : 0)).sign(strategy: signed ? .always() : .automatic))
        return s.metric.unit.isEmpty ? n : "\(n) \(s.metric.unit)"
    }
}
