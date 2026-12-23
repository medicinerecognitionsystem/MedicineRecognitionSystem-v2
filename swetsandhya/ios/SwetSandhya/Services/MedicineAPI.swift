import Foundation

/// A scan that did not produce a result.
///
/// `message` is a few words for the person holding the phone, never what the HTTP
/// layer called it.
struct ScanError: Error, Equatable {
    let message: String
    var statusCode: Int?
    /// Whether sending the same photo again could plausibly work.
    var isRetryable = true
    /// The photo was read, but no medicine was recognised in it.
    var foundNothing = false
    /// The photo was read, but it does not say which medicine it is.
    var isUnresolved: Bool { foundNothing || statusCode == 409 }
}

/// Talks to the Medicine Recognition System FastAPI backend.
struct MedicineAPI {
    let baseURL: URL
    var session: URLSession = .shared

    /// The first scan loads the OCR model, which is slow.
    private static let timeout: TimeInterval = 45
    private static let nothingFound = "No medicine found. Move closer"

    /// Uploads one photo and returns the medicines recognised in it.
    ///
    /// Throws `ScanError` for every failure except cancellation.
    func identify(_ photo: Photo) async throws -> ScanResult {
        let boundary = "mrs-\(UUID().uuidString)"
        var request = URLRequest(
            url: baseURL.appendingPathComponent("api/upload"),
            timeoutInterval: Self.timeout
        )
        request.httpMethod = "POST"
        request.setValue(
            "multipart/form-data; boundary=\(boundary)",
            forHTTPHeaderField: "Content-Type"
        )
        request.setValue("application/json", forHTTPHeaderField: "Accept")

        let data: Data
        let response: URLResponse
        do {
            (data, response) = try await session.upload(
                for: request,
                from: Self.multipartBody(for: photo, boundary: boundary)
            )
        } catch let error as URLError {
            if error.code == .cancelled { throw CancellationError() }
            throw Self.scanError(for: error)
        }

        return try Self.result(
            status: (response as? HTTPURLResponse)?.statusCode ?? 0,
            data: data
        )
    }

    static func multipartBody(for photo: Photo, boundary: String) -> Data {
        var body = Data()
        body.append(Data((
            "--\(boundary)\r\n"
                + "Content-Disposition: form-data; name=\"photo\"; filename=\"\(photo.fileName)\"\r\n"
                + "Content-Type: \(photo.format.mimeType)\r\n\r\n"
        ).utf8))
        body.append(photo.data)
        body.append(Data("\r\n--\(boundary)--\r\n".utf8))
        return body
    }

    static func scanError(for error: URLError) -> ScanError {
        switch error.code {
        case .timedOut:
            return ScanError(message: "The server took too long")
        case .networkConnectionLost:
            return ScanError(message: "The connection dropped")
        default:
            return ScanError(message: "Can't reach the server")
        }
    }

    static func result(status: Int, data: Data) throws -> ScanResult {
        let json = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] ?? [:]

        guard status == 200 else {
            throw ScanError(
                message: message(for: status, json: json),
                statusCode: status,
                // A rejected photo needs a different photo, not a repeat.
                isRetryable: status >= 500,
                foundNothing: status == 422
            )
        }

        let result = ScanResult(json: json)
        guard !result.medicines.isEmpty else {
            throw ScanError(
                message: nothingFound,
                statusCode: status,
                isRetryable: false,
                foundNothing: true
            )
        }
        return result
    }

    private static func message(for status: Int, json: [String: Any]) -> String {
        switch status {
        case 415:
            return "Use a JPEG or PNG photo"
        case 422:
            return nothingFound
        case 406, 500:
            return "Couldn't read the photo. Try again"
        default:
            if let detail = (json["error"] ?? json["detail"]) as? String, !detail.isEmpty {
                return detail
            }
            return "Something went wrong (\(status))"
        }
    }
}
