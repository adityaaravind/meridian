import Foundation
import WhoopStore

/// Minutes of breathing a day, under the same source and key names as on Android, so a backup reads alike.
enum Practice {
    static let source = "noop-practice"
    static let breathe = "breathe_min"
    static let meditate = "meditate_min"
    /// Shorter than this is a false start and does not count.
    static let minSeconds = 30
}

extension Repository {
    func logPractice(_ key: String = Practice.breathe, seconds: Int) async {
        guard seconds >= Practice.minSeconds, let store = await storeHandle() else { return }
        let day = Self.localDayKey(Date())
        let before = (try? await store.metricSeries(deviceId: Practice.source, key: key, from: day, to: day))?.last?.value ?? 0
        _ = try? await store.upsertMetricSeries([MetricPoint(day: day, key: key, value: before + Double(seconds) / 60)], deviceId: Practice.source)
    }

    /// Every day with practice on it, as minutes.
    func practiceMinutes() async -> [String: Double] {
        var out: [String: Double] = [:]
        for key in [Practice.breathe, Practice.meditate] {
            for p in await series(key: key, source: Practice.source) { out[p.day, default: 0] += p.value }
        }
        return out
    }
}
