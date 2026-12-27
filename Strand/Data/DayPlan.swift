import Foundation
import StrandAnalytics

// The sums behind the Now and Night pages. No screen and no store in here: the iPhone twin of Android's
// HomeCards.kt, WeekGoals.kt and DayDial.kt.

/// The steps to aim for: a little more than the wearer's own average, or 7,000 until a week is known.
func stepGoal(_ recent: [Int]) -> Int {
    guard recent.count >= 7 else { return 7_000 }
    let last = recent.suffix(14)
    let up = (Double(last.reduce(0, +)) / Double(last.count) / 500).rounded(.up) * 500
    return min(max(Int(up), 3_000), 15_000)
}

/// Minutes of breathing that count as a pause for the day.
let calmMinutes = 5

/// When to put the light out tonight, and the sum behind it, in minutes.
struct BedtimePlan: Equatable {
    static let fallAsleep = 15
    static let maxPayback = 60.0
    /// One short night says little: only from the third night on is lost sleep added to tonight.
    static let paybackNights = 3

    let bed: Date
    let wake: Date
    let sleepMin: Int
    let paybackMin: Int
    /// How many mornings the wake time comes from; 0 when an alarm sets it.
    var mornings = 0
    /// How many nights the sleep need comes from; 0 while it is the usual figure for an adult.
    var needNights = 0

    /// Counts back from [wake]: the sleep you need, up to an hour of recent debt, and time to fall asleep. Rounded to five minutes, earlier.
    init(wake: Date, needMin: Double, debtMin: Double, mornings: Int = 0, needNights: Int = 0) {
        paybackMin = Int(min(max(debtMin, 0), Self.maxPayback).rounded())
        sleepMin = Int(needMin.rounded()) + paybackMin
        let raw = wake.timeIntervalSince1970 - Double((sleepMin + Self.fallAsleep) * 60)
        bed = Date(timeIntervalSince1970: (raw / 300).rounded(.down) * 300)
        self.wake = wake
        self.mornings = mornings
        self.needNights = needNights
    }

    /// The next morning's wake time: the alarm if it rings then, or else [usual], the usual time in minutes after midnight.
    static func nextWake(alarm: Date?, usual: Int?, now: Date, calendar: Calendar = .current) -> Date? {
        // Until four in the morning, the night under way still ends today.
        let hour = calendar.component(.hour, from: now)
        guard let morning = calendar.date(byAdding: .day, value: hour < 4 ? 0 : 1, to: calendar.startOfDay(for: now)),
              let from = calendar.date(bySettingHour: 2, minute: 0, second: 0, of: morning),
              let to = calendar.date(bySettingHour: 14, minute: 0, second: 0, of: morning) else { return nil }
        if let alarm, alarm > now, alarm >= from, alarm <= to { return alarm }
        return usual.flatMap { calendar.date(bySettingHour: $0 / 60, minute: $0 % 60, second: 0, of: morning) }
    }

    /// The middle of the recent wake times, as minutes after midnight.
    static func usualWake(_ ends: [Date], calendar: Calendar = .current) -> Int? {
        let minutes = ends.map { calendar.component(.hour, from: $0) * 60 + calendar.component(.minute, from: $0) }.filter { (120...840).contains($0) }.sorted()
        return minutes.isEmpty ? nil : minutes[minutes.count / 2]
    }
}

/// One habit over a week, Monday to Sunday: reached, not reached, or nil when nothing was measured or the day is to come.
struct WeekGoal {
    static let goodDays = 5
    static let goodNight = 420.0

    let days: [Bool?]
    let lastWeek: Int?
    var reached: Int { days.filter { $0 == true }.count }

    init(today: String, goal: Double, value: (String) -> Double?) {
        let monday = WeeklyDigestEngine.mondayOfWeek(containing: today) ?? today
        func week(_ from: String) -> [Bool?] {
            (0..<7).map { i in
                let day = WeeklyDigestEngine.addDays(from, i)
                return day <= today ? value(day).map { $0 >= goal } : nil
            }
        }
        let before = week(WeeklyDigestEngine.addDays(monday, -7))
        days = week(monday)
        lastWeek = before.allSatisfy { $0 == nil } ? nil : before.filter { $0 == true }.count
    }
}

/// One day around the clock in quarters of an hour, from midnight at the top.
struct DayMarks {
    /// What one quarter of an hour was. [before] is sleep from the evening before, shown where the clock puts it.
    enum Slot { case ahead, awake, asleep, before, workout }
    static let count = 96
    static let seconds = 900

    let slots: [Slot]
    /// Heart rate per slot, from 0 at the day's lowest to 1 at its highest. Nil where nothing was measured.
    let pulse: [Double?]
    /// Where the hand stands, in slots.
    let now: Double
    let hasSleep: Bool
    let hasWorkout: Bool

    static let empty = DayMarks(now: Date(), sleep: nil, workouts: [], heart: [])

    /// [heart] is the mean pulse by the start of each quarter, in seconds since 1970.
    init(now date: Date, sleep: ClosedRange<Int>?, workouts: [ClosedRange<Int>], heart: [(ts: Int, bpm: Double)], calendar: Calendar = .current) {
        let start = calendar.startOfDay(for: date)
        let nowTs = Int(date.timeIntervalSince1970)
        // By the clock on the wall, as the hand goes: a day that changes to summer time has 23 hours.
        slots = (0..<Self.count).map { i in
            let at = calendar.date(bySettingHour: i / 4, minute: i % 4 * 15, second: 0, of: start) ?? start.addingTimeInterval(Double(i * Self.seconds))
            let from = Int(at.timeIntervalSince1970)
            let slot = from...(from + Self.seconds - 1)
            if workouts.contains(where: { $0.overlaps(slot) }) { return .workout }
            if sleep?.overlaps(slot) == true { return .asleep }
            if sleep?.overlaps((slot.lowerBound - 86_400)...(slot.upperBound - 86_400)) == true { return .before }
            return from > nowTs ? .ahead : .awake
        }
        let low = heart.map(\.bpm).min() ?? 0
        let span = max((heart.map(\.bpm).max() ?? 0) - low, 1)
        var by: [Int: Double] = [:]
        for h in heart { by[Int(Self.slot(Date(timeIntervalSince1970: Double(h.ts)), calendar))] = (h.bpm - low) / span }
        pulse = (0..<Self.count).map { by[$0] }
        self.now = Self.slot(date, calendar)
        hasSleep = sleep != nil
        hasWorkout = !workouts.isEmpty
    }

    static func slot(_ date: Date, _ calendar: Calendar = .current) -> Double {
        let c = calendar.dateComponents([.hour, .minute], from: date)
        return Double((c.hour ?? 0) * 60 + (c.minute ?? 0)) / 15
    }
}

/// The day that stood out in a week. [week] holds Monday to Sunday, nil where nothing was measured.
struct StoryDay: Identifiable {
    enum Kind: Int { case night, hardest, calmest }

    let kind: Kind
    let index: Int
    let week: [Double?]
    var id: Int { kind.rawValue }
    var value: Double { week[index] ?? 0 }
    var average: Double {
        let v = week.compactMap { $0 }
        return v.isEmpty ? 0 : v.reduce(0, +) / Double(v.count)
    }

    /// The best night, the hardest day and the calmest day. A week needs two readings before one can stand out.
    static func pick(monday: String, rest: [String: Double], effort: [String: Double], stress: [String: Double]) -> [StoryDay] {
        let keys = (0..<7).map { WeeklyDigestEngine.addDays(monday, $0) }
        func pick(_ kind: Kind, _ from: [String: Double], lowest: Bool = false) -> StoryDay? {
            let week = keys.map { from[$0] }
            let measured = week.indices.filter { week[$0] != nil }
            guard measured.count >= 2 else { return nil }
            let best = lowest ? measured.min { week[$0]! < week[$1]! } : measured.max { week[$0]! < week[$1]! }
            return best.map { StoryDay(kind: kind, index: $0, week: week) }
        }
        return [pick(.night, rest), pick(.hardest, effort), pick(.calmest, stress, lowest: true)].compactMap { $0 }
    }
}
