import XCTest
@testable import Strand

/// The sums behind Meridian's Now and Night pages, with the same cases as on Android.
final class DayPlanTests: XCTestCase {
    private var utc: Calendar = {
        var c = Calendar(identifier: .gregorian)
        c.timeZone = TimeZone(identifier: "UTC")!
        return c
    }()

    private func at(_ s: String) -> Date { ISO8601DateFormatter().date(from: s)! }

    func testStepGoal() {
        XCTAssertEqual(stepGoal([12_000, 12_000]), 7_000)
        XCTAssertEqual(stepGoal(Array(repeating: 8_100, count: 7)), 8_500)
        XCTAssertEqual(stepGoal(Array(repeating: 500, count: 20)), 3_000)
        XCTAssertEqual(stepGoal(Array(repeating: 40_000, count: 20)), 15_000)
    }

    func testBedtimeCountsBack() {
        let plan = BedtimePlan(wake: at("2026-12-28T07:02:00Z"), needMin: 480, debtMin: 200)
        XCTAssertEqual(plan.paybackMin, 60)
        XCTAssertEqual(plan.sleepMin, 540)
        XCTAssertEqual(plan.bed, at("2026-12-27T21:45:00Z"))
    }

    func testWakeTime() {
        let evening = at("2026-12-27T21:00:00Z")
        let alarm = at("2026-12-28T06:30:00Z")
        XCTAssertEqual(BedtimePlan.nextWake(alarm: alarm, usual: 420, now: evening, calendar: utc), alarm)
        XCTAssertEqual(BedtimePlan.nextWake(alarm: at("2026-12-29T06:30:00Z"), usual: 420, now: evening, calendar: utc), at("2026-12-28T07:00:00Z"))
        XCTAssertEqual(BedtimePlan.nextWake(alarm: nil, usual: 420, now: at("2026-12-28T01:00:00Z"), calendar: utc), at("2026-12-28T07:00:00Z"))
        XCTAssertNil(BedtimePlan.nextWake(alarm: nil, usual: nil, now: evening, calendar: utc))
    }

    func testWeekGoal() {
        // 2026-12-27 is a Sunday: its week starts on the 21st.
        let values = ["2026-12-21": 430.0, "2026-12-22": 300, "2026-12-27": 420, "2026-12-15": 500]
        let goal = WeekGoal(today: "2026-12-27", goal: 420) { values[$0] }
        XCTAssertEqual(goal.days, [true, false, nil, nil, nil, nil, true])
        XCTAssertEqual(goal.reached, 2)
        XCTAssertEqual(goal.lastWeek, 1)
    }

    func testMarks() {
        let now = at("2026-12-27T12:07:00Z")
        let sleep = Int(at("2026-12-26T23:00:00Z").timeIntervalSince1970)...Int(at("2026-12-27T06:59:00Z").timeIntervalSince1970)
        let run = Int(at("2026-12-27T09:00:00Z").timeIntervalSince1970)...Int(at("2026-12-27T09:20:00Z").timeIntervalSince1970)
        let marks = DayMarks(now: now, sleep: sleep, workouts: [run], heart: [(sleep.upperBound, 50), (run.lowerBound, 150)], calendar: utc)
        XCTAssertEqual(marks.slots[0], .asleep)
        XCTAssertEqual(marks.slots[27], .asleep)
        XCTAssertEqual(marks.slots[28], .awake)
        XCTAssertEqual(marks.slots[36], .workout)
        XCTAssertEqual(marks.slots[60], .ahead)
        XCTAssertEqual(marks.slots[92], .before)
        XCTAssertEqual(marks.pulse[27], 0)
        XCTAssertEqual(marks.pulse[36], 1)
        XCTAssertNil(marks.pulse[10])
        XCTAssertEqual(marks.now, 48.467, accuracy: 0.01)
    }

    func testStoryNeedsTwoReadings() {
        XCTAssertTrue(StoryDay.pick(monday: "2026-12-21", rest: ["2026-12-21": 90], effort: [:], stress: [:]).isEmpty)
        let week = StoryDay.pick(monday: "2026-12-21", rest: ["2026-12-21": 80, "2026-12-23": 92], effort: [:], stress: ["2026-12-22": 2, "2026-12-24": 0.5])
        XCTAssertEqual(week.map(\.kind), [.night, .calmest])
        XCTAssertEqual(week.map(\.index), [2, 3])
    }
}
