import SwiftUI

/// The system font, on the system's text styles, so every size follows the
/// reader's Dynamic Type setting. Names and actions use the rounded design;
/// anything to be read uses the standard one.
extension Font {
    /// The medicine: the one loud line on the screen.
    static let medicineName = Font.system(.largeTitle, design: .rounded, weight: .bold)
    static let screenTitle = Font.system(.title2, design: .rounded, weight: .semibold)
    static let action = Font.system(.headline, design: .rounded, weight: .semibold)
    static let sectionTitle = Font.system(.headline, design: .rounded, weight: .bold)
    static let message = Font.system(.subheadline, design: .rounded, weight: .semibold)
}
