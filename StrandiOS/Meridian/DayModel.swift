import SwiftUI
import StrandAnalytics
import StrandDesign
import WhoopStore

/// Everything the four Meridian pages show, read once per change of the stored data.
@MainActor
final class DayModel: ObservableObject {
    @Published private(set) var loaded = false
    @Published private(set) var today = Repository.logicalDayKey(Date())

    // Scores
    @Published private(set) var charge: LiquidTodayView.ChargeDisplay = .noData
    @Published private(set) var rest: Double?
    /// Stored 0 to 100, whatever scale is on screen.
    @Published private(set) var effort: Double?
    @Published private(set) var stress: Double?
    @Published private(set) var stressWeek: [(day: String, value: Double)] = []
    @Published private(set) var marks = DayMarks.empty

    // Night
    @Published private(set) var night: Night?
    @Published private(set) var naps = 0
    @Published private(set) var napMin = 0.0
    @Published private(set) var bedtime: BedtimePlan?
    @Published private(set) var debt: SleepDebtLedger?
    @Published private(set) var alarm: Date?

    // The day
    @Published private(set) var steps: Int?
    @Published private(set) var goalSteps = 7_000
    @Published private(set) var calm: [String: Double] = [:]
    @Published private(set) var written = false
    @Published private(set) var workouts: [WorkoutRow] = []
    @Published private(set) var goals: [WeekGoal] = []
    @Published private(set) var moods: [String: Int] = [:]

    // The week
    @Published private(set) var stories: [StoryDay] = []
    @Published private(set) var storyMonday = ""
    @Published private(set) var storyIsThisWeek = true
    @Published private(set) var digest: WeeklyDigest?

    // Heart
    @Published private(set) var heartDays: [String: Double] = [:]
    @Published private(set) var heartSeconds = 0.0

    var stepsByDay: [String: Int] = [:]

    func load(_ app: AppModel) async {
        let repo = app.repo
        let now = Date()
        let cal = Calendar.current
        let key = Repository.logicalDayKey(now)
        let days = repo.days
        let day = repo.today ?? days.last { $0.day == key }

        // Charge: the same steps as the classic Today screen, so both agree.
        let nights = RecoveryScorer.calibrationNights(
            nightlyHrv: repo.chargeBaselines?.hrvHistory.values ?? [], dayKeys: repo.chargeBaselines?.hrvHistory.dayKeys ?? [], hasRecovery: day?.recovery != nil)
        let shownKey = day?.day ?? key
        let prior = TodayView.lastScoredRecoveryDay(days: days, selectedDayKey: shownKey, isToday: true, todayScored: day?.recovery != nil, isCalibrating: nights != nil)
        let chargeNow = LiquidTodayView.ChargeDisplay.resolve(todayRecovery: day?.recovery, priorScored: prior, calibrationNights: nights, todayKey: shownKey)

        // Effort so far, from the stored pulse of the day.
        let start = Int(cal.startOfDay(for: Repository.logicalDay(now)).timeIntervalSince1970)
        let nowTs = Int(now.timeIntervalSince1970)
        let samples = await repo.hrSamples(from: start, to: nowTs, limit: 200_000)
        let maxHR = app.profile.effortHRmax, sex = app.profile.sex, method = PuffinExperiment.effortMethod
        let resting = day?.restingHr.map(Double.init) ?? StrainScorer.defaultRestingHR
        let live = await Task.detached(priority: .utility) { StrainScorer.strain(samples, maxHR: maxHR, restingHR: resting, method: method, sex: sex) }.value
        let effortNow = StrainScorer.effectiveEffort(live: live, stored: day?.strain)

        let restSeries = await repo.exploreSeries(key: "sleep_performance", source: "my-whoop")
        let restByDay = Dictionary(restSeries.map { ($0.day, $0.value) }, uniquingKeysWith: { _, last in last })
        let restNow = TodayView.freshRestScore(todayValue: restByDay[key], lastDay: restSeries.last?.day, lastValue: restSeries.last?.value, isTodaySelected: true, todayKey: key)
        let storedStress = await repo.series(key: "stress", source: "my-whoop")
        let model = StressModel(days: days, stored: storedStress)
        let stressSeries = (model?.fullTrend ?? []).map { (day: DayKey.utc($0.date), value: $0.value) }

        // The night, its naps and what the strap saw since midnight.
        let sessions = await repo.allSleepSessions(days: 60)
        let midsleep = await repo.habitualMidsleepSec()
        let nav = SleepModel.navDays(navSessions: sessions)
        let last = SleepModel.decodedNight(at: 0, navDays: nav, habitualMidsleepSec: midsleep, motionByStart: [:])
        let midnight = Int(cal.startOfDay(for: now).timeIntervalSince1970)
        let block = nav.first.map { SleepView.mainNightGroup($0, habitualMidsleepSec: midsleep) } ?? []
        var span: ClosedRange<Int>?
        if let from = block.map(\.effectiveStartTs).min(), let to = block.map(\.endTs).max(), to >= midnight, to > from { span = from...to }
        let napsToday = nav.first.map { group -> [CachedSleepSession] in
            guard let end = group.first?.endTs, end >= midnight else { return [] }
            let main = Set(block.map(\.startTs))
            return group.filter { !main.contains($0.startTs) }
        } ?? []
        let napByDay = SleepModel.napSleepMinutesByDay(navDays: nav, habitualMidsleepSec: midsleep)

        let rows = await repo.workoutRows(days: 90).filter { $0.startTs <= nowTs }.sorted { $0.startTs > $1.startTs }
        let buckets = await repo.hrBuckets(from: midnight, to: nowTs, bucketSeconds: DayMarks.seconds)
        let ranges = rows.filter { $0.endTs > midnight && $0.endTs > $0.startTs }.map { $0.startTs...$0.endTs }
        let marksNow = DayMarks(now: now, sleep: span, workouts: ranges, heart: buckets.map { (ts: $0.ts, bpm: $0.bpm) })

        // Steps: the strap's own count, then the phone's, then the estimate from movement.
        let apple = await repo.appleDailyRows(days: 60)
        let estimated = await repo.exploreSeries(key: "steps_est", source: "my-whoop")
        var stepDays: [String: Int] = [:]
        for s in estimated { stepDays[s.day] = Int(s.value) }
        for a in apple { if let s = a.steps { stepDays[a.day] = s } }
        for d in days { if let s = d.steps { stepDays[d.day] = s } }
        let goal = stepGoal(stepDays.filter { $0.key < key }.sorted { $0.key < $1.key }.map(\.value))

        // Tonight, from the same need and debt as the Sleep page.
        let behavior = app.behavior
        let ring = behavior.smartAlarmEnabled && !(app.whoop5Detected && !PuffinExperiment.isEnabled)
            ? AppModel.nextSmartAlarmDate(minutes: behavior.smartAlarmMinutes, weekdays: behavior.smartAlarmWeekdays, overrides: WindDownNudge.perDayWakeOverrides, from: now) : nil
        let ends = nav.prefix(14).compactMap { group -> Date? in
            let main = SleepView.mainNightGroup(group, habitualMidsleepSec: midsleep)
            guard let from = main.map(\.effectiveStartTs).min(), let to = main.map(\.endTs).max(), to - from > 3 * 3600, to > nowTs - 14 * 86_400 else { return nil }
            return Date(timeIntervalSince1970: Double(to))
        }
        let hours = days.compactMap { $0.totalSleepMin.map { $0 / 60 } }.filter { $0 > 0 }
        let need = AnalyticsEngine.Rest.personalizedNeedHours(nightlyHours: hours, age: nil)
        let ledger = SleepDebt.ledger(series: days.map { ($0.day, SleepDebt.creditedSleepMin(mainSleepMin: $0.totalSleepMin, napSleepMin: napByDay[$0.day] ?? 0)) }, needHours: need)
        let wake = BedtimePlan.nextWake(alarm: ring, usual: BedtimePlan.usualWake(ends), now: now)
        let plan = wake.map {
            BedtimePlan(wake: $0, needMin: need * 60, debtMin: ledger.isDebt && ledger.nightCount >= BedtimePlan.paybackNights ? ledger.magnitudeMin : 0,
                        mornings: $0 == ring ? 0 : ends.count, needNights: hours.count < AnalyticsEngine.Rest.minNeedNights ? 0 : hours.count)
        }

        let calmDays = await repo.practiceMinutes()
        let journal = await repo.journalEntries(days: 2)
        let moodDays = await repo.moodSeries(days: 60)

        // The week in three habits.
        let byDay = Dictionary(days.map { ($0.day, $0) }, uniquingKeysWith: { _, last in last })
        let firstCalm = calmDays.keys.min()
        let week = days.contains { $0.totalSleepMin != nil } ? [
            WeekGoal(today: key, goal: WeekGoal.goodNight) { byDay[$0]?.totalSleepMin },
            WeekGoal(today: key, goal: Double(goal)) { stepDays[$0].map(Double.init) },
            // A day without practice is a day that was not reached. A day before the first one is unknown.
            WeekGoal(today: key, goal: Double(calmMinutes)) { d in calmDays[d] ?? firstCalm.flatMap { d > $0 ? 0 : nil } },
        ] : []

        // The story of this week, or of the last one while this week has nothing to compare.
        var nightScore = restByDay
        for d in days where nightScore[d.day] == nil { nightScore[d.day] = AnalyticsEngine.Rest.composite(daily: d) }
        let effortByDay = Dictionary(days.compactMap { d in d.strain.map { (d.day, $0) } }, uniquingKeysWith: { _, last in last })
        let stressByDay = Dictionary(stressSeries.map { ($0.day, $0.value) }, uniquingKeysWith: { _, last in last })
        let monday = WeeklyDigestEngine.mondayOfWeek(containing: key) ?? key
        var shownMonday = monday
        var picked = StoryDay.pick(monday: monday, rest: nightScore, effort: effortByDay, stress: stressByDay)
        if picked.isEmpty {
            shownMonday = WeeklyDigestEngine.addDays(monday, -7)
            picked = StoryDay.pick(monday: shownMonday, rest: nightScore, effort: effortByDay, stress: stressByDay)
        }

        today = key
        charge = chargeNow
        effort = effortNow
        rest = restNow
        stress = model?.score
        stressWeek = Array(stressSeries.suffix(7))
        marks = marksNow
        night = last
        naps = napsToday.count
        napMin = napsToday.isEmpty ? 0 : napByDay[Repository.localDayKey(now)] ?? 0
        bedtime = plan
        debt = ledger.nightCount > 0 ? ledger : nil
        alarm = ring
        steps = stepDays[key]
        stepsByDay = stepDays
        goalSteps = goal
        calm = calmDays
        written = journal.contains { $0.day == Repository.localDayKey(now) }
        workouts = Array(rows.prefix(3))
        goals = week
        moods = Dictionary(moodDays.map { ($0.day, Int($0.value.rounded())) }, uniquingKeysWith: { _, last in last })
        stories = picked
        storyMonday = shownMonday
        storyIsThisWeek = shownMonday == monday
        digest = WeeklyDigestSource.digest(from: days, anchorDay: shownMonday == monday ? key : WeeklyDigestEngine.addDays(key, -7))
        loaded = true

        await countHeart(repo, now: now)
    }

    func pickMood(_ value: Int, _ repo: Repository) async {
        let day = Repository.localDayKey(Date())
        moods[day] = value
        await repo.saveMood(day: day, value: value)
    }

    /// Beats = mean pulse times the seconds it was stored for. Kept per day, so the total stays when old raw pulse is cleared.
    private func countHeart(_ repo: Repository, now: Date) async {
        guard let store = await repo.storeHandle() else { return }
        let source = "noop-heart:" + repo.deviceId
        var beats = Dictionary((await repo.series(key: "beats", source: source)).map { ($0.day, $0.value) }, uniquingKeysWith: { _, last in last })
        var seconds = Dictionary((await repo.series(key: "seconds", source: source)).map { ($0.day, $0.value) }, uniquingKeysWith: { _, last in last })
        let today = Repository.localDayKey(now)
        // The first time every day is counted; later only the two weeks a sync can still change.
        let from = beats.isEmpty ? min(repo.freshness.earliestDay ?? today, WeeklyDigestEngine.addDays(today, -13)) : WeeklyDigestEngine.addDays(today, -13)
        var fresh: [MetricPoint] = []
        var day = from
        while day <= today {
            if let start = DayKey.date(day), let end = DayKey.date(WeeklyDigestEngine.addDays(day, 1)),
               let s = try? await store.hrWindowStats(primaryId: repo.deviceId, secondaryId: Repository.whoopSource, from: Int(start.timeIntervalSince1970), to: Int(end.timeIntervalSince1970) - 1),
               let mean = s.avg, s.n > 0, Double(s.n) >= seconds[day] ?? 0 {
                let n = mean * Double(s.n) / 60
                if beats[day] != n {
                    beats[day] = n
                    seconds[day] = Double(s.n)
                    fresh += [MetricPoint(day: day, key: "beats", value: n), MetricPoint(day: day, key: "seconds", value: Double(s.n))]
                }
            }
            day = WeeklyDigestEngine.addDays(day, 1)
        }
        if !fresh.isEmpty { _ = try? await store.upsertMetricSeries(fresh, deviceId: source) }
        heartDays = beats
        heartSeconds = seconds.values.reduce(0, +)
    }
}

/// Day keys ("2026-12-27") as dates.
enum DayKey {
    private static func formatter(_ zone: TimeZone) -> DateFormatter {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.timeZone = zone
        f.dateFormat = "yyyy-MM-dd"
        return f
    }
    private static let here = formatter(.current)
    private static let gmt = formatter(TimeZone(secondsFromGMT: 0)!)

    static func date(_ key: String) -> Date? { here.date(from: key) }
    static func utc(_ date: Date) -> String { gmt.string(from: date) }
    static func weekday(_ key: String, _ style: Date.FormatStyle.Symbol.Weekday = .abbreviated) -> String { date(key).map { Say.weekday($0, style) } ?? "" }
}
