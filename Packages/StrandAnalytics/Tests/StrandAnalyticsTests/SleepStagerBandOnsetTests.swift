import XCTest
@testable import StrandAnalytics

/// Twin of the Kotlin `SleepStagerBandOnsetTest`, with the same cases and the same expected numbers.
final class SleepStagerBandOnsetTests: XCTestCase {
    private let t0 = 1_749_513_600 + 22 * 3600

    private func run(_ min: Int) -> SleepStager.Period { .init(stage: "sleep", start: t0, end: t0 + min * 60) }

    /// One reading a second: pairs of minutes and state, one after the other.
    private func band(_ parts: (Int, Int)...) -> [(ts: Int, state: Int)] {
        var out: [(ts: Int, state: Int)] = []
        for (min, state) in parts { for _ in 0..<(min * 60) { out.append((ts: t0 + out.count, state: state)) } }
        return out
    }

    private func start(_ min: Int, _ states: [(ts: Int, state: Int)]) -> Int? {
        SleepStager.bandCorrectedRun(run(min), bandSleepState: states).map { ($0.start - t0) / 60 }
    }

    func testTheStartMovesToWhereTheStrapStaysAsleep() {
        XCTAssertEqual(start(467, band((60, 0), (20, 1), (10, 0), (17, 1), (360, 2))), 90)
        XCTAssertEqual(start(360, band((60, 1), (300, 2))), 40)
        XCTAssertEqual(start(335, band((20, 0), (5, 2), (10, 0), (300, 2))), 35)
    }

    func testAnEveningOnTheSofaIsNoNight() {
        XCTAssertNil(start(90, band((70, 0), (20, 1))))
        XCTAssertTrue(SleepStager.bandDeniesSleep(start: t0, end: t0 + 90 * 60, bandSleepState: band((70, 0), (20, 1))))
    }

    func testARunIsLeftAloneWhenTheStrapProvesNothing() {
        XCTAssertEqual(start(300, []), 0)
        XCTAssertEqual(start(300, band((100, 0), (100, 2))), 0)
        XCTAssertEqual(start(300, band((300, 0))), 0)
        XCTAssertEqual(start(300, band((100, 0), (200, 1))), 0)
        XCTAssertEqual(start(300, band((200, 2), (100, 3))), 0)
    }
}
