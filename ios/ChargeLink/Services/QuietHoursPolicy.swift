import Foundation

/// Determines whether night quiet hours are active.
/// During quiet hours, visual notifications still display normally while alert sounds are muted.
/// Thermal overheat warnings always bypass quiet hours.
enum QuietHoursPolicy {
    static func isQuietHour(
        enabled: Bool,
        startHour: Int,
        endHour: Int,
        currentHour: Int
    ) -> Bool {
        guard enabled else { return false }
        let start = min(max(startHour, 0), 23)
        let end = min(max(endHour, 0), 23)
        let now = min(max(currentHour, 0), 23)
        if start == end { return false }
        if start < end {
            return now >= start && now < end
        }
        return now >= start || now < end
    }

    static func isQuietNow(
        enabled: Bool,
        startHour: Int,
        endHour: Int,
        date: Date = Date()
    ) -> Bool {
        guard enabled else { return false }
        let hour = Calendar.current.component(.hour, from: date)
        return isQuietHour(enabled: enabled, startHour: startHour, endHour: endHour, currentHour: hour)
    }
}
