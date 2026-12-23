import SwiftUI

@main
struct SwetSandhyaApp: App {
    @StateObject private var scanner = ScannerModel(api: MedicineAPI(baseURL: Self.baseURL))

    var body: some Scene {
        WindowGroup {
            ScannerView(scanner: scanner)
        }
    }

    /// The backend address, from the `MRS_BASE_URL` build setting.
    private static var baseURL: URL {
        guard
            let value = Bundle.main.object(forInfoDictionaryKey: "MRSBaseURL") as? String,
            let url = URL(string: value),
            url.host != nil
        else {
            preconditionFailure("MRS_BASE_URL must be a full URL, such as http://localhost:8000")
        }
        return url
    }
}
