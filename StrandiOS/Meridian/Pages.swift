import SwiftUI
import StrandAnalytics
import StrandDesign
import WhoopStore

/// Where a card leads. RootTabView opens it on the page the reader is on.
enum Door {
    case more(MoreDestination)
    case route(TabRoute)
    case guide(ScoreSection)
    case you, devices, startWorkout, activeWorkout, pace, story
}

/// The four pages, in the order they stand in the bar. "You" holds everything else.
enum Room: Int, CaseIterable {
    case night, now, move, mind, you

    static let bar: [Room] = [.night, .now, .move, .mind]
    var title: String {
        switch self {
        case .night: tr("room_night")
        case .now: tr("room_now")
        case .move: tr("room_move")
        case .mind: tr("room_mind")
        case .you: tr("room_you")
        }
    }
    var icon: String {
        switch self {
        case .night: "moon"
        case .now: "circle.circle"
        case .move: "figure.run"
        case .mind: "figure.mind.and.body"
        case .you: "person"
        }
    }
    var preset: AuraPreset {
        switch self {
        case .night: .rest
        case .now: .charge
        case .move: .effort
        case .mind: .dawn
        case .you: .glass
        }
    }
    var flow: FlowPreset {
        switch self {
        case .night: .rest
        case .now: .welcome
        case .move: .effort
        case .mind: .mind
        case .you: .system
        }
    }
}

/// The frame of every page: moving colour behind it, its name and date on top, the strap and "You" on the right.
struct PageFrame<Content: View>: View {
    let room: Room
    let go: (Door) -> Void
    @ViewBuilder let content: () -> Content

    @EnvironmentObject private var repo: Repository
    @EnvironmentObject private var ble: BLEManager
    @Environment(\.scrollToTopSignal) private var toTop

    var body: some View {
        ScrollViewReader { proxy in
            ScrollView {
                VStack(spacing: NoopMetrics.gap) {
                    HStack(alignment: .center, spacing: 10) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(room.title).font(StrandFont.dot(34)).foregroundStyle(StrandPalette.textPrimary).accessibilityAddTraits(.isHeader)
                            Text(Date().formatted(.dateTime.weekday(.wide).day().month())).font(StrandFont.subhead).foregroundStyle(StrandPalette.textSecondary)
                        }
                        Spacer(minLength: 0)
                        StrapPill { go(.devices) }
                        RoundButton(icon: "person", label: tr("room_you"), size: 44) { go(.you) }
                    }
                    .padding(.top, 12).padding(.bottom, 6).id("top")
                    content()
                }
                .padding(.horizontal, NoopMetrics.screenHPadding)
                .padding(.bottom, 120)
                .frame(maxWidth: 700).frame(maxWidth: .infinity)
            }
            .scrollIndicators(.hidden)
            #if DEBUG
            .defaultScrollAnchor(CommandLine.arguments.contains("--end") ? .bottom : .top)
            #endif
            .refreshable {
                ble.syncNow()
                await repo.refresh()
            }
            .onChange(of: toTop) { _, _ in withAnimation(.easeOut(duration: 0.35)) { proxy.scrollTo("top", anchor: .top) } }
        }
        .background { AuraBackdrop(flow: room.flow).ignoresSafeArea() }
    }
}

/// The strap in one word: its battery while it is connected, or that it is not.
private struct StrapPill: View {
    let open: () -> Void
    @EnvironmentObject private var live: LiveState

    var body: some View {
        Button(action: open) {
            HStack(spacing: 7) {
                Circle().fill(live.connected ? Aura.lime : StrandPalette.textTertiary).frame(width: 7, height: 7)
                if live.connected, let pct = live.batteryPct { Text("\(Int(pct.rounded()))%").font(StrandFont.footnote) } else { Image(systemName: "applewatch.side.right").font(.system(size: 14)) }
            }
            .foregroundStyle(StrandPalette.textPrimary).padding(.horizontal, 14).frame(height: 44).matteGlass(Capsule())
        }
        .buttonStyle(PressIn())
        .accessibilityLabel(Text(live.connected ? "Connected" : "Not connected"))
    }
}

/// The pill at the foot of the screen. The page you are on shows its name in its own colour.
struct RoomBar: View {
    let room: Room
    let pick: (Room) -> Void

    var body: some View {
        HStack(spacing: 4) {
            ForEach(Room.bar, id: \.self) { r in
                Button { pick(r) } label: {
                    HStack(spacing: 8) {
                        Image(systemName: r.icon).font(.system(size: 18, weight: .semibold))
                        if r == room { Text(r.title).font(StrandFont.headline).lineLimit(1).fixedSize() }
                    }
                    .foregroundStyle(r == room ? .white : StrandPalette.textSecondary)
                    .padding(.horizontal, r == room ? 18 : 0)
                    .frame(minWidth: 52).frame(height: 50)
                    .background { if r == room { AuraSurface(preset: r.preset, radius: 25).transition(.opacity) } }
                    .contentShape(Capsule())
                }
                .buttonStyle(PressIn())
                .accessibilityLabel(r.title)
                .accessibilityAddTraits(r == room ? [.isSelected] : [])
            }
        }
        .padding(6).matteGlass(Capsule())
        .shadow(color: .black.opacity(0.5), radius: 18, y: 8)
        .animation(.spring(response: 0.38, dampingFraction: 0.82), value: room)
        .sensoryFeedback(.selection, trigger: room)
    }
}

// MARK: - Now

struct NowPage: View {
    @EnvironmentObject private var day: DayModel
    @AppStorage("noop.coachEnabled") private var coachEnabled = true
    @AppStorage(UnitPrefs.effortScaleKey) private var scaleRaw = EffortScale.hundred.rawValue
    let go: (Door) -> Void

    private var scale: EffortScale { UnitPrefs.resolveEffortScale(scaleRaw) }

    var body: some View {
        PageFrame(room: .now, go: go) {
            DayDial(scores: scores, marks: day.marks, bedtime: day.bedtime?.bed, coach: coachEnabled, go: go).padding(.bottom, 4)
            let hour = Calendar.current.component(.hour, from: Date())
            if hour >= 18 || hour < 4 { BedtimeCard(plan: day.bedtime, loaded: day.loaded, go: go) }
            PlanCard(charge: day.charge.pct, effort: day.effort, waiting: waiting, steps: steps, scale: scale, go: go) { go(.route(.metric("strain"))) }
            BodyCard(go: go)
            StoryEntry(go: go)
            WeekGoalsCard(go: go)
            HeartbeatCard { go(.more(.live)) }
        }
    }

    private var waiting: String {
        if case .calibrating(let n) = day.charge { return tr("plan_wear_note", n, Baselines.minNightsSeed) }
        return tr("plan_no_charge")
    }

    private var scores: [Score] {
        let rest = day.rest, charge = day.charge.pct, effort = day.effort
        let out = scale == .whoop ? 21.0 : 100.0
        let shown = (effort ?? 0) / 100 * out
        let aim = CoupledView.optimalStrainRange(recovery: charge)
        var carried: String?
        if case .carried(_, let caption) = day.charge { carried = caption }
        return [
            Score(id: 0, title: String(localized: "Rest"), preset: .rest, value: rest.map(Say.whole), fraction: (rest ?? 0) / 100, empty: tr("tile_at_night"),
                  status: rest.map(sleepWord) ?? "", door: .route(.sleep), guide: .rest),
            Score(id: 1, title: String(localized: "Charge"), preset: .charge, value: charge.map(Say.whole), fraction: (charge ?? 0) / 100, empty: day.charge.stateLabel,
                  status: word(charge), note: carried ?? day.charge.calibrationDetail, dimmed: carried != nil, door: .route(.metric(HeroRingMetric.charge)), guide: .charge),
            Score(id: 2, title: String(localized: "Effort"), preset: .effort, value: effort.map { _ in shown.formatted(.number.precision(.fractionLength(scale == .whoop ? 1 : 0))) },
                  fraction: (effort ?? 0) / 100, empty: tr("tile_moving"), status: "",
                  note: aim.map { tr("aura_target_range", Int((Double($0.lowerBound) / 21 * out).rounded()), Int((Double($0.upperBound) / 21 * out).rounded())) },
                  door: .route(.metric(HeroRingMetric.effort)), guide: .effort),
        ]
    }

    /// The same five words, at the same steps, as on Android.
    private func word(_ v: Double?) -> String {
        guard let v else { return "" }
        return tr(v < 25 ? "today_synthesis_depleted" : v < 50 ? "today_synthesis_low" : v < 70 ? "today_synthesis_steady" : v < 88 ? "today_synthesis_strong" : "today_synthesis_peak")
    }

    /// What today asks for, from what is known today. Every line works on the first day.
    private var steps: [PlanStep] {
        let calm = day.calm[Repository.localDayKey(Date())] ?? 0
        let steps = day.steps ?? 0
        var out = [
            PlanStep(title: tr("plan_steps", day.goalSteps.formatted()), note: tr("plan_so_far", steps.formatted()), part: Double(steps) / Double(day.goalSteps), door: .route(.metric("steps_est"))),
            PlanStep(title: tr("plan_calm", calmMinutes), note: tr("plan_so_far", tr("mind_minutes", Int(calm))), part: calm / Double(calmMinutes), door: .more(.breathe)),
            PlanStep(title: tr("plan_journal"), note: tr(day.written ? "plan_journal_done" : "plan_journal_note"), part: day.written ? 1 : 0, door: .more(.insights)),
        ]
        if case .calibrating(let n) = day.charge { out.append(PlanStep(title: tr("plan_wear"), note: tr("plan_wear_note", n, Baselines.minNightsSeed), part: nil, door: .route(.sleep))) }
        if let bed = day.bedtime?.bed { out.append(PlanStep(title: tr("plan_bed", Say.clock(bed)), note: tr("plan_bed_note"), part: nil, door: .route(.sleep))) }
        return out
    }
}

/// One thing to do today. [part] is how much of it is done, or nil when it only happens tonight.
struct PlanStep {
    let title: String
    let note: String
    let part: Double?
    let door: Door
    var done: Bool { (part ?? 0) >= 1 }
}

/// Today's plan: how hard to go, from Charge, how much of it is done, and the steps of the day.
struct PlanCard: View {
    let charge: Double?
    let effort: Double?
    let waiting: String
    var steps: [PlanStep] = []
    let scale: EffortScale
    var go: (Door) -> Void = { _ in }
    let onOpen: () -> Void

    init(charge: Double?, effort: Double?, waiting: String, steps: [PlanStep] = [], scale: EffortScale, go: @escaping (Door) -> Void = { _ in }, onOpen: @escaping () -> Void) {
        self.charge = charge
        self.effort = effort
        self.waiting = waiting
        self.steps = steps
        self.scale = scale
        self.go = go
        self.onOpen = onOpen
    }

    var body: some View {
        let top = scale == .whoop ? 21.0 : 100.0
        let f = (effort ?? 0) / 100
        let now = f * top
        let aim = CoupledView.optimalStrainRange(recovery: charge).map { Double($0.lowerBound) / 21...Double($0.upperBound) / 21 }
        VStack(alignment: .leading, spacing: 0) {
            VStack(alignment: .leading, spacing: 0) {
                let counted = steps.filter { $0.part != nil }
                CardHead(tr(steps.isEmpty ? "plan_effort_title" : "plan_title"), .effort, trailing: counted.isEmpty ? nil : tr("plan_count", counted.filter(\.done).count, counted.count), arrow: steps.isEmpty)
                Text(aim.map { word($0.lowerBound) } ?? tr("plan_effort_now", Int(now.rounded()))).font(StrandFont.dot(44)).fits().padding(.top, 6)
                Text(note(now, aim, top)).font(StrandFont.subhead).opacity(0.85).fixedSize(horizontal: false, vertical: true)
                TickRuler(fraction: f, aim: aim).padding(.top, 14)
                HStack {
                    Text(aim == nil ? tr("plan_no_aim") : tr("plan_done", Int(now.rounded())))
                    Spacer()
                    if let aim { Text(tr("plan_aim", Int((aim.lowerBound * top).rounded()), Int((aim.upperBound * top).rounded()))) }
                }
                .font(StrandFont.footnote).opacity(0.8)
                if (effort ?? 0) < 1 { Text(tr("plan_effort_zero")).font(StrandFont.footnote).opacity(0.7).padding(.top, 10) }
            }
            .multilineTextAlignment(.leading)
            .opens(onOpen)
            if !steps.isEmpty {
                VStack(spacing: 8) { ForEach(steps.indices, id: \.self) { row(steps[$0]) } }.padding(.top, 14)
            }
        }
        .foregroundStyle(.white)
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(24)
        .auraSurface(.effort)
    }

    private func word(_ low: Double) -> String {
        let w = tr(low < 0.3 ? "plan_easy" : low < 0.6 ? "plan_steady" : "plan_push")
        return w.prefix(1).uppercased() + w.dropFirst()
    }

    private func note(_ now: Double, _ aim: ClosedRange<Double>?, _ top: Double) -> String {
        guard let aim else { return waiting }
        if now < aim.lowerBound * top { return tr("plan_to_go", max(1, Int((aim.lowerBound * top - now).rounded()))) }
        return tr(now <= aim.upperBound * top ? "plan_reached" : "plan_over")
    }

    private func row(_ step: PlanStep) -> some View {
        Button { go(step.door) } label: {
            HStack(spacing: 14) {
                ZStack {
                    if let part = step.part {
                        if step.done {
                            Circle().fill(Aura.lime)
                            Image(systemName: "checkmark").font(.system(size: 13, weight: .black)).foregroundStyle(.black)
                        } else {
                            Circle().strokeBorder(.white.opacity(0.3), lineWidth: 3)
                            Circle().inset(by: 1.5).trim(from: 0, to: part).stroke(Aura.lime, style: StrokeStyle(lineWidth: 3, lineCap: .round)).rotationEffect(.degrees(-90))
                        }
                    } else { Image(systemName: "moon").font(.system(size: 19, weight: .semibold)) }
                }
                .frame(width: 28, height: 28)
                VStack(alignment: .leading, spacing: 2) {
                    Text(step.title).font(StrandFont.body)
                    Text(step.note).font(StrandFont.footnote).opacity(0.75)
                }
                .multilineTextAlignment(.leading)
                Spacer(minLength: 0)
                Image(systemName: "chevron.right").font(.system(size: 13, weight: .semibold)).opacity(0.6)
            }
            .padding(.horizontal, 16).padding(.vertical, 10).frame(minHeight: 64)
            .background(.black.opacity(0.24), in: RoundedRectangle(cornerRadius: 22, style: .continuous))
        }
        .buttonStyle(PressIn())
        .accessibilityElement(children: .combine)
        .accessibilityValue(step.part == nil ? "" : tr(step.done ? "plan_state_done" : "plan_state_open"))
    }
}

/// Ticks that swell around the reading, with a lime marker on it. The brighter stretch is the range to aim for.
struct TickRuler: View {
    let fraction: Double
    let aim: ClosedRange<Double>?

    var body: some View {
        Canvas { context, size in
            let n = 56
            let f = min(max(fraction, 0), 1)
            let bottom = size.height - 13
            for i in 0..<n {
                let p = Double(i) / Double(n - 1)
                let near = max(0, 1 - abs(p - f) * 7)
                let lit = aim?.contains(p) ?? false
                context.ray(CGPoint(x: 2 + (size.width - 4) * p, y: bottom), CGPoint(x: 2 + (size.width - 4) * p, y: bottom - 11 - 14 * near), 1.8, .white, lit || p <= f ? 0.95 : 0.35)
            }
            let x = 2 + (size.width - 4) * f
            context.ray(CGPoint(x: x, y: bottom), CGPoint(x: x, y: bottom - 31), 3.2, Aura.lime)
            var tip = Path()
            tip.move(to: CGPoint(x: x, y: bottom + 4))
            tip.addLine(to: CGPoint(x: x - 4.5, y: bottom + 11))
            tip.addLine(to: CGPoint(x: x + 4.5, y: bottom + 11))
            tip.closeSubpath()
            context.fill(tip, with: .color(Aura.lime))
        }
        .frame(height: 48)
        .accessibilityHidden(true)
    }
}

/// The body in one card: the heart as it beats now and six readings of the last night.
struct BodyCard: View {
    let go: (Door) -> Void
    @EnvironmentObject private var live: LiveState
    @EnvironmentObject private var repo: Repository
    @AppStorage(UnitPrefs.systemKey) private var systemRaw = ""
    @AppStorage(UnitPrefs.temperatureKey) private var temperatureRaw = ""

    private struct Cell: Identifiable {
        let id: String
        let title: String
        let value: String?
        let unit: String
        let door: Door
    }

    var body: some View {
        let cells = cells
        let bpm = live.connected && live.worn ? live.heartRate : nil
        VStack(alignment: .leading, spacing: 14) {
            VStack(alignment: .leading, spacing: 6) {
                CardHead(tr("room_body"), .azure, arrow: true)
                HStack(alignment: .lastTextBaseline, spacing: 12) {
                    if let bpm { Text(String(bpm)).font(StrandFont.dot(64)).contentTransition(.numericText()) }
                    Text(tr(bpm == nil ? "body_not_worn" : "body_beating")).font(StrandFont.subhead).opacity(0.85).multilineTextAlignment(.leading)
                }
            }
            .opens { go(.route(.health)) }
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 8), count: 3), spacing: 8) {
                ForEach(cells) { c in
                    VStack(alignment: .leading, spacing: 4) {
                        Text(c.title).font(StrandFont.footnote).opacity(0.78).fits(0.5)
                        Spacer(minLength: 0)
                        Text(c.value ?? "--").font(StrandFont.dot(26)).opacity(c.value == nil ? 0.5 : 1).fits()
                        Text(c.value == nil ? " " : c.unit).font(StrandFont.footnote).opacity(0.7).lineLimit(1)
                    }
                    .padding(12).frame(maxWidth: .infinity, alignment: .leading).frame(height: 98)
                    .background(.black.opacity(0.24), in: RoundedRectangle(cornerRadius: 22, style: .continuous))
                    .opens { go(c.door) }
                    .accessibilityElement(children: .combine)
                }
            }
            if cells.prefix(3).allSatisfy({ $0.value == nil }) { Text(tr("body_first_night")).font(StrandFont.footnote).opacity(0.78) }
        }
        .foregroundStyle(.white)
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(24)
        .auraSurface(.azure)
    }

    private var cells: [Cell] {
        let key = repo.today?.day ?? Repository.logicalDayKey(Date())
        let days = repo.days
        let hrv = Repository.lastHrvDay(days: days, todayKey: key)?.avgHrv
        let rhr = Repository.lastRestingHrDay(days: days, todayKey: key)?.restingHr
        let resp = Repository.lastRespDay(days: days, todayKey: key)?.respRateBpm
        let spo2 = Repository.lastSpo2Day(days: days, todayKey: key)?.spo2Pct
        let skin = Repository.lastSkinTempDay(days: days, todayKey: key)?.skinTempDevC
        let system = UnitSystem(rawValue: systemRaw) ?? .metric
        let unit = UnitPrefs.resolveTemperature(system: system, override: temperatureRaw)
        let one = FloatingPointFormatStyle<Double>.number.precision(.fractionLength(1))
        return [
            Cell(id: "hrv", title: String(localized: "HRV"), value: hrv.map(Say.whole), unit: "ms", door: .route(.metric("hrv"))),
            Cell(id: "rhr", title: String(localized: "Resting HR"), value: rhr.map(String.init), unit: "bpm", door: .route(.metric("rhr"))),
            Cell(id: "resp", title: String(localized: "Respiratory"), value: resp.map { $0.formatted(one) }, unit: "/min", door: .route(.metric("resp_rate"))),
            Cell(id: "spo2", title: String(localized: "Blood Oxygen"), value: spo2.map(Say.whole), unit: "%", door: .route(.metric("spo2"))),
            Cell(id: "skin", title: String(localized: "Skin Temp"), value: skin.map { (unit == .fahrenheit ? UnitFormatter.celsiusDeltaToFahrenheit($0) : $0).formatted(one.sign(strategy: .always())) }, unit: UnitFormatter.temperatureUnit(unit), door: .route(.metric("skin_temp"))),
            Cell(id: "kcal", title: String(localized: "Calories"), value: repo.today?.activeKcalEst.map(Say.whole), unit: "kcal", door: .route(.health)),
        ]
    }
}

/// This week's sleep, steps and calm. Absent until a first night is measured.
struct WeekGoalsCard: View {
    let go: (Door) -> Void
    @EnvironmentObject private var day: DayModel

    var body: some View {
        if day.goals.count == 3 {
            AuraCard(.indigo) {
                CardHead(tr("goals_title"), .indigo)
                Text(tr("goals_note", WeekGoal.goodDays)).font(StrandFont.subhead).opacity(0.85).padding(.top, 4).padding(.bottom, 10)
                row(tr("goals_sleep", Int(WeekGoal.goodNight / 60)), day.goals[0]) { go(.route(.sleep)) }
                row(tr("plan_steps", day.goalSteps.formatted()), day.goals[1]) { go(.route(.metric("steps_est"))) }
                row(tr("goals_calm", calmMinutes), day.goals[2]) { go(.more(.breathe)) }
            }
            .foregroundStyle(.white)
        }
    }

    private func row(_ title: String, _ goal: WeekGoal, _ open: @escaping () -> Void) -> some View {
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(StrandFont.body)
                Text(tr("plan_count", goal.reached, WeekGoal.goodDays) + (goal.lastWeek.map { " · " + tr("goals_last_week", $0) } ?? "")).font(StrandFont.footnote).opacity(0.75)
            }
            .multilineTextAlignment(.leading)
            Spacer(minLength: 0)
            Canvas { context, size in
                for (i, hit) in goal.days.enumerated() {
                    let at = CGPoint(x: Double(i) * 14 + 7, y: size.height / 2)
                    switch hit {
                    case true: context.dot(at, 5, Aura.lime)
                    case false: context.stroke(Path(ellipseIn: CGRect(x: at.x - 4, y: at.y - 4, width: 8, height: 8)), with: .color(.white.opacity(0.55)), lineWidth: 1.5)
                    case nil: context.dot(at, 1.8, .white, 0.45)
                    }
                }
            }
            .frame(width: 98, height: 16).accessibilityHidden(true)
        }
        .padding(.vertical, 8).frame(minHeight: 56)
        .opens(open)
        .accessibilityElement(children: .combine)
    }
}

/// Every heartbeat the strap has counted, since its first pulse. Between two counts of the stored pulse the number
/// goes on with the live pulse, so it moves while the heart beats.
struct HeartbeatCard: View {
    let onOpen: () -> Void
    @EnvironmentObject private var day: DayModel
    @EnvironmentObject private var live: LiveState
    @State private var ahead = 0.0
    private let tick = Timer.publish(every: 1, on: .main, in: .common).autoconnect()

    var body: some View {
        let today = Repository.localDayKey(Date())
        let total = day.heartDays.values.reduce(0, +)
        AuraCard(.heart, gap: 10, onOpen: onOpen) {
            CardHead(tr("hb_section"), .heart, arrow: true)
            if let first = day.heartDays.keys.min(), let since = DayKey.date(first) {
                number(total + ahead, 56, tr("hb_since", since.formatted(date: .abbreviated, time: .omitted)))
                if first < today { number((day.heartDays[today] ?? 0) + ahead, 32, tr("hb_today")) }
                let week = (0..<7).map { WeeklyDigestEngine.addDays(today, $0 - 6) }
                let beats = week.map { day.heartDays[$0] }
                if beats.compactMap({ $0 }).count >= 2 {
                    WeekBars(values: beats, names: week.map { DayKey.weekday($0) }, lit: 6, top: beats.compactMap { $0 }.max() ?? 1, format: { "\(Int(($0 / 1000).rounded()))k" }).frame(height: 120)
                }
                Text(tr("hb_note", Say.duration(day.heartSeconds / 60))).font(StrandFont.footnote).opacity(0.75).multilineTextAlignment(.leading)
            } else {
                Text(tr("hb_empty")).font(StrandFont.subhead).multilineTextAlignment(.leading)
            }
        }
        .foregroundStyle(.white)
        .onReceive(tick) { _ in if live.connected, live.worn, let bpm = live.heartRate { ahead += Double(bpm) / 60 } }
        // A new count of the stored pulse holds some of the beats added here since the last one.
        .onChange(of: total) { old, new in if old > 0 { ahead = max(0, ahead - (new - old)) } }
    }

    private func number(_ v: Double, _ size: CGFloat, _ caption: String) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(Int(v.rounded()).formatted()).font(StrandFont.dot(size)).fits()
            Text(caption).font(StrandFont.subhead).opacity(0.8)
        }
    }
}

// MARK: - Night

/// The same four words, at the same steps, as the Sleep page.
func sleepWord(_ score: Double) -> String {
    score >= 85 ? String(localized: "Optimal") : score >= 70 ? String(localized: "Good") : score >= 50 ? String(localized: "Fair") : String(localized: "Poor")
}

struct NightPage: View {
    @EnvironmentObject private var day: DayModel
    let go: (Door) -> Void

    var body: some View {
        PageFrame(room: .night, go: go) {
            if let night = day.night { hero(night) } else { empty }
            HStack(spacing: NoopMetrics.gap) {
                HalfCard(title: tr("night_alarm"), value: day.alarm.map(Say.clock) ?? tr("night_alarm_off"), note: day.alarm.map(alarmDay) ?? tr("night_alarm_set"), preset: .indigo, icon: "alarm") { go(.more(.alarms)) }
                HalfCard(title: String(localized: "Naps"), value: day.naps == 0 ? "0" : Say.duration(day.napMin), note: day.naps == 0 ? tr("night_naps_none") : tr("night_naps_count", day.naps), preset: .indigo, icon: "sun.max") { go(.route(.sleep)) }
            }
            BedtimeCard(plan: day.bedtime, loaded: day.loaded, go: go)
            if let night = day.night, night.stages.total > 0 { StagesPanel(night: night) { go(.route(.sleep)) } }
            if let debt = day.debt { DebtCard(debt: debt) { go(.route(.sleep)) } }
        }
    }

    private func hero(_ night: Night) -> some View {
        AuraCard(.dusk, gap: 14, onOpen: { go(.route(.sleep)) }) {
            ZStack {
                AuraDial(fraction: day.rest.map { $0 / 100 })
                VStack(spacing: 6) {
                    Text(lastNight(night)).font(StrandFont.subhead).opacity(0.8)
                    Text(day.rest.map(Say.whole) ?? "--").font(StrandFont.dot(76))
                    if let score = day.rest { Text(sleepWord(score)).font(StrandFont.headline) }
                }
            }
            .frame(height: 256).frame(maxWidth: .infinity)
            HStack {
                fact(tr("dial_asleep"), Say.clock(Date(timeIntervalSince1970: Double(night.session.effectiveStartTs))))
                fact(tr("rest_slept"), Say.duration(night.stages.asleep))
                fact(tr("rest_usual_wake"), Say.clock(Date(timeIntervalSince1970: Double(night.session.endTs))))
            }
        }
        .foregroundStyle(.white)
    }

    /// An older night carries its date, so it cannot pass for the last one.
    private func lastNight(_ night: Night) -> String {
        let end = Date(timeIntervalSince1970: Double(night.session.endTs))
        return Calendar.current.isDateInToday(end) ? tr("night_last") : end.formatted(.dateTime.weekday(.abbreviated).day().month())
    }

    private var empty: some View {
        AuraCard(.dusk, gap: 10) {
            AuraDial(fraction: nil).frame(height: 200).frame(maxWidth: .infinity)
            Text(tr("night_first_title")).font(StrandFont.title2)
            Text(tr("night_first_body")).font(StrandFont.subhead).opacity(0.85)
        }
        .foregroundStyle(.white)
    }

    private func fact(_ name: String, _ value: String) -> some View {
        VStack(spacing: 4) {
            Text(name).font(StrandFont.footnote).opacity(0.75).fits(0.6)
            Text(value).font(StrandFont.dot(20)).fits()
        }
        .frame(maxWidth: .infinity)
    }

    private func alarmDay(_ date: Date) -> String {
        if Calendar.current.isDateInToday(date) { return tr("day_today") }
        if Calendar.current.isDateInTomorrow(date) { return tr("day_tomorrow") }
        return Say.weekday(date, .wide)
    }
}

/// Tonight: when to go to bed, and the sum behind it, line by line, so it is plain that the time is worked out and from what.
struct BedtimeCard: View {
    let plan: BedtimePlan?
    let loaded: Bool
    let go: (Door) -> Void

    var body: some View {
        AuraCard(.dusk, onOpen: { go(plan == nil ? .more(.alarms) : .route(.sleep)) }) {
            CardHead(tr("bedtime_title"), .dusk, arrow: true)
            if let plan {
                Text(Say.clock(plan.bed)).font(StrandFont.dot(54)).fits().padding(.top, 4).padding(.bottom, 10)
                line(tr(plan.mornings == 0 ? "bedtime_from_alarm" : "bedtime_from_mornings"), plan.mornings == 0 ? nil : tr("bedtime_mornings", plan.mornings), Say.clock(plan.wake))
                line(tr("bedtime_need"), plan.needNights == 0 ? tr("bedtime_need_usual", AnalyticsEngine.Rest.minNeedNights) : tr("bedtime_nights", plan.needNights), "\u{2212}" + Say.duration(Double(plan.sleepMin - plan.paybackMin)))
                if plan.paybackMin >= 5 { line(tr("bedtime_short_nights"), nil, "\u{2212}" + Say.duration(Double(plan.paybackMin))) }
                line(tr("bedtime_fall_asleep"), nil, "\u{2212}" + Say.duration(plan.wake.timeIntervalSince(plan.bed) / 60 - Double(plan.sleepMin)))
            } else {
                Text(loaded ? tr("bedtime_no_wake") : " ").font(StrandFont.body).opacity(0.85).multilineTextAlignment(.leading).padding(.top, 8)
            }
        }
        .foregroundStyle(.white)
    }

    private func line(_ label: String, _ from: String?, _ amount: String) -> some View {
        HStack(alignment: .top, spacing: 12) {
            VStack(alignment: .leading, spacing: 2) {
                Text(label).font(StrandFont.subhead)
                if let from { Text(from).font(StrandFont.footnote).opacity(0.75) }
            }
            .multilineTextAlignment(.leading)
            Spacer(minLength: 0)
            Text(amount).font(StrandFont.title2).fits(0.7)
        }
        .padding(.vertical, 5)
        .accessibilityElement(children: .combine)
    }
}

/// The four stages, each with its share, its time and where in the night it fell.
struct StagesPanel: View {
    let night: Night
    let onOpen: () -> Void

    var body: some View {
        let s = night.stages
        AuraCard(.lampB, gap: 16, onOpen: onOpen) {
            CardHead(String(localized: "Sleep stages"), .lampB, arrow: true)
            row(String(localized: "Awake"), s.awake, .awake, Color(rgb: 0xFFB9A3))
            row(String(localized: "REM"), s.rem, .rem, Color(rgb: 0xE3B5FF))
            row(String(localized: "Light"), s.light, .light, Color(rgb: 0x9FC4FF))
            row(String(localized: "Deep"), s.deep, .deep, Color(rgb: 0x7F8BFF))
            HStack {
                Text(Say.clock(Date(timeIntervalSince1970: Double(night.session.effectiveStartTs))))
                Spacer()
                Text(Say.clock(Date(timeIntervalSince1970: Double(night.session.endTs))))
            }
            .font(StrandFont.footnote).opacity(0.7)
        }
        .foregroundStyle(.white)
    }

    private func row(_ name: String, _ minutes: Double, _ stage: SleepStage, _ color: Color) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(alignment: .firstTextBaseline, spacing: 8) {
                Text(name).font(StrandFont.subhead)
                Text(night.stages.total > 0 ? "\(Int((minutes / night.stages.total * 100).rounded()))%" : "").font(StrandFont.footnote).foregroundStyle(color)
                Spacer()
                Text(Say.duration(minutes)).font(StrandFont.dot(22))
            }
            if let segments = night.realSegments, let from = segments.first?.start, let to = segments.last?.end, to > from {
                Canvas { context, size in
                    let n = Int(size.width / 6)
                    for i in 0..<n {
                        let t = from + (to - from) * (Double(i) + 0.5) / Double(n)
                        let on = segments.contains { $0.stage == stage && $0.start <= t && t < $0.end }
                        context.dot(CGPoint(x: (Double(i) + 0.5) * size.width / Double(n), y: size.height / 2), on ? 2.4 : 0.9, on ? color : .white, on ? 1 : 0.35)
                    }
                }
                .frame(height: 10)
            }
        }
        .accessibilityElement(children: .combine)
    }
}

/// How far behind the nights are, and the last seven as bars. The dashed line is what you need.
struct DebtCard: View {
    let debt: SleepDebtLedger
    let onOpen: () -> Void

    var body: some View {
        let nights = Array(debt.nights.suffix(7))
        let top = max(nights.map(\.sleptMin).max() ?? 1, debt.needMin)
        AuraCard(.lampB, gap: 8, onOpen: onOpen) {
            CardHead(tr("rest_debt"), .lampB, arrow: true)
            Text(debt.isDebt ? Say.duration(debt.magnitudeMin) : "0").font(StrandFont.dot(48)).fits()
            WeekBars(values: nights.map { $0.sleptMin / 60 }, names: nights.map { DayKey.weekday($0.day) }, lit: nights.count - 1, top: top / 60, format: { $0.formatted(.number.precision(.fractionLength(1))) }, ink: Color(rgb: 0xB9C4FF))
                .frame(height: 150)
            Text(tr("bedtime_need") + ": " + Say.duration(debt.needMin)).font(StrandFont.footnote).opacity(0.78)
        }
        .foregroundStyle(.white)
    }
}

// MARK: - Move

struct MovePage: View {
    @EnvironmentObject private var day: DayModel
    @AppStorage(UnitPrefs.effortScaleKey) private var scaleRaw = EffortScale.hundred.rawValue
    let go: (Door) -> Void

    var body: some View {
        let scale = UnitPrefs.resolveEffortScale(scaleRaw)
        PageFrame(room: .move, go: go) {
            PlanCard(charge: day.charge.pct, effort: day.effort, waiting: tr("plan_no_charge"), scale: scale) { go(.route(.metric(HeroRingMetric.effort))) }
            TrainCards(go: go)
            ForEach(day.workouts, id: \.startTs) { w in WorkoutCard(row: w, scale: scale) { go(.route(.workouts)) } }
            AuraCta(title: tr("nav_workouts"), icon: "list.bullet") { go(.route(.workouts)) }
        }
    }
}

/// The four ways to train, two by two. On its own, because the app model it follows changes with every pulse.
private struct TrainCards: View {
    @EnvironmentObject private var app: AppModel
    @EnvironmentObject private var lift: LiftSessionController
    let go: (Door) -> Void

    var body: some View {
        VStack(spacing: NoopMetrics.gap) {
            HStack(spacing: NoopMetrics.gap) {
                HalfCard(title: tr("nav_strength"), value: tr("train_strength_value"), note: tr(lift.isActive ? "train_running" : "train_strength_note"), preset: .orange, icon: "dumbbell.fill") { go(.more(.liftLog)) }
                HalfCard(title: app.activeWorkout?.sport ?? tr("train_workout"), value: tr("train_workout_value"), note: tr(app.activeWorkout == nil ? "train_workout_note" : "train_running"), preset: .effort, icon: "figure.run") {
                    go(app.activeWorkout == nil ? .startWorkout : .activeWorkout)
                }
            }
            HStack(spacing: NoopMetrics.gap) {
                HalfCard(title: tr("train_guided"), value: band, note: tr("train_guided_note"), preset: .ember, icon: "target") { go(.pace) }
                HalfCard(title: tr("nav_intervals"), value: "30/15", note: tr("train_intervals_note", "8"), preset: .magenta, icon: "repeat") { go(.more(.intervals)) }
            }
        }
    }

    /// The pulse the pace coach will hold you in, from the same sum the session starts with.
    private var band: String {
        let resting = app.repo.today?.restingHr ?? app.repo.days.last { $0.restingHr != nil }?.restingHr ?? 60
        let band = LiveSessionEngine.band(config: LiveSessionEngine.Config(restingHR: Double(resting), hrMax: Double(app.profile.hrMax), charge: app.repo.today?.recovery))
        return "\(Int(band.floorBpm.rounded()))-\(Int(band.ceilingBpm.rounded()))"
    }
}

private struct WorkoutCard: View {
    let row: WorkoutRow
    let scale: EffortScale
    let onOpen: () -> Void

    var body: some View {
        AuraCard(.glass, gap: 10, onOpen: onOpen) {
            CardHead(String(localized: String.LocalizationValue(row.sport)), .glass, trailing: Date(timeIntervalSince1970: Double(row.startTs)).formatted(.dateTime.weekday(.abbreviated).day().month().hour().minute()), arrow: true)
            HStack(alignment: .bottom) {
                fact(Say.duration((row.durationS ?? Double(row.endTs - row.startTs)) / 60), String(localized: "Duration"))
                if let hr = row.avgHr { fact(String(hr), String(localized: "Avg HR")) }
                if let strain = row.strain { fact(UnitFormatter.effortDisplay(strain, scale: scale), String(localized: "Effort")) }
            }
        }
        .foregroundStyle(.white)
    }

    private func fact(_ value: String, _ name: String) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(value).font(StrandFont.dot(26)).fits()
            Text(name).font(StrandFont.footnote).opacity(0.7).fits(0.6)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityElement(children: .combine)
    }
}

// MARK: - Mind

struct MindPage: View {
    @EnvironmentObject private var day: DayModel
    @EnvironmentObject private var repo: Repository
    @AppStorage("noop.coachEnabled") private var coachEnabled = true
    let go: (Door) -> Void

    var body: some View {
        let today = Repository.localDayKey(Date())
        PageFrame(room: .mind, go: go) {
            HStack(spacing: NoopMetrics.gap) {
                HalfCard(title: tr("nav_breathe"), value: tr("mind_minutes", Int(day.calm[today] ?? 0)), note: tr("plan_calm", calmMinutes), preset: .sage, icon: "wind") { go(.more(.breathe)) }
                HalfCard(title: tr("plan_journal"), value: day.written ? tr("plan_state_done") : "+", note: tr(day.written ? "plan_journal_done" : "plan_journal_note"), preset: .dawn, icon: "square.and.pencil") { go(.more(.insights)) }
            }
            MoodCard(value: day.moods[today], week: (0..<7).map { day.moods[WeeklyDigestEngine.addDays(today, $0 - 6)] }) { v in Task { await day.pickMood(v, repo) } }
            StressCard(score: day.stress, week: day.stressWeek) { go(.route(.stress)) }
            if coachEnabled {
                AuraCard(.dusk, onOpen: { go(.more(.coach)) }) { CardHead(tr("nav_coach"), .dusk, arrow: true) }.foregroundStyle(.white)
            }
        }
    }
}

/// How do you feel today: five bars, one tap.
struct MoodCard: View {
    let value: Int?
    let week: [Int?]
    let pick: (Int) -> Void

    var body: some View {
        AuraCard(.dawn, gap: 12) {
            CardHead(String(localized: "How's your mood today?"), .dawn)
            HStack(alignment: .bottom, spacing: 10) {
                ForEach(1...5, id: \.self) { v in
                    Button { pick(v) } label: {
                        VStack(spacing: 8) {
                            RoundedRectangle(cornerRadius: 14, style: .continuous).fill(v == value ? Aura.lime : .white.opacity(0.35)).frame(height: 30 + CGFloat(v) * 16)
                            Text(tr("mood_\(v)")).font(StrandFont.footnote).fits(0.5)
                        }
                        .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(PressIn())
                    .accessibilityAddTraits(v == value ? [.isSelected] : [])
                }
            }
            Text(tr("mood_pick")).font(StrandFont.footnote).opacity(0.8)
        }
        .foregroundStyle(.white)
        .sensoryFeedback(.selection, trigger: value)
    }
}

/// The stress number, 0 to 3, and the last seven days as bars.
struct StressCard: View {
    let score: Double?
    let week: [(day: String, value: Double)]
    let onOpen: () -> Void

    var body: some View {
        AuraCard(.sage, gap: 8, onOpen: onOpen) {
            CardHead(tr("nav_stress"), .sage, trailing: score.map { tr($0 < 1 ? "stress_low" : $0 < 2 ? "stress_medium" : "stress_high") }, arrow: true)
            if let score {
                Text(score.formatted(.number.precision(.fractionLength(1)))).font(StrandFont.dot(56))
                if week.count >= 2 {
                    WeekBars(values: week.map(\.value), names: week.map { DayKey.weekday($0.day) }, lit: week.count - 1, top: 3, format: { $0.formatted(.number.precision(.fractionLength(1))) }).frame(height: 130)
                }
                Text(tr("story_means_stress")).font(StrandFont.footnote).opacity(0.78).multilineTextAlignment(.leading)
            } else {
                Text(tr("stress_first_title")).font(StrandFont.title2)
                Text(tr("stress_first_need", Baselines.minNightsSeed)).font(StrandFont.subhead).opacity(0.85).multilineTextAlignment(.leading)
            }
        }
        .foregroundStyle(.white)
    }
}
