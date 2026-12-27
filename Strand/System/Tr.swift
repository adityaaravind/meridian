import Foundation

/// A sentence shared with the Android app, by its name there. Tools/iphone-strings.py copies the ones that are
/// used from Android's nine languages into Meridian.xcstrings, so both apps say the same thing.
func tr(_ key: String, _ args: CVarArg...) -> String {
    let text = Bundle.main.localizedString(forKey: key, value: nil, table: "Meridian")
    return args.isEmpty ? text : String(format: text, locale: .current, arguments: args)
}
