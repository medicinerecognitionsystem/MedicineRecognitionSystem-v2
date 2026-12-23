import XCTest
@testable import SwetSandhya

final class MedicineAPITests: XCTestCase {
    private let photo = Photo(data: Data([0xFF, 0xD8, 0xFF, 1]), format: .jpeg)
    private let success = """
    {"genericName": "Ibuprofen", "purpose": ["Pain"], "do_not_use": ["Ulcers"]}
    """

    private func api(answering answer: StubProtocol.Answer) -> MedicineAPI {
        StubProtocol.answer = answer
        StubProtocol.lastRequest = nil
        let configuration = URLSessionConfiguration.ephemeral
        configuration.protocolClasses = [StubProtocol.self]
        return MedicineAPI(
            baseURL: URL(string: "http://test.local:8000")!,
            session: URLSession(configuration: configuration)
        )
    }

    private func failure(_ answer: StubProtocol.Answer) async throws -> ScanError {
        do {
            _ = try await api(answering: answer).identify(photo)
        } catch let error as ScanError {
            return error
        }
        throw XCTestError(.failureWhileWaiting)
    }

    func testPostsToTheUploadEndpointAndParsesTheAnswer() async throws {
        let result = try await api(answering: .response(200, success)).identify(photo)

        XCTAssertEqual(
            result.medicines,
            [Medicine(genericName: "Ibuprofen", purpose: "Pain", warning: "Ulcers")]
        )
        let request = try XCTUnwrap(StubProtocol.lastRequest)
        XCTAssertEqual(request.httpMethod, "POST")
        XCTAssertEqual(request.url?.absoluteString, "http://test.local:8000/api/upload")
        XCTAssertEqual(
            request.value(forHTTPHeaderField: "Content-Type")?
                .hasPrefix("multipart/form-data; boundary="),
            true
        )
    }

    func testMultipartBody() {
        var expected = Data((
            "--b\r\n"
                + "Content-Disposition: form-data; name=\"photo\"; filename=\"photo.jpg\"\r\n"
                + "Content-Type: image/jpeg\r\n\r\n"
        ).utf8)
        expected.append(photo.data)
        expected.append(Data("\r\n--b--\r\n".utf8))

        XCTAssertEqual(MedicineAPI.multipartBody(for: photo, boundary: "b"), expected)
    }

    func test422AsksForABetterPhotoAndIsNotRetryable() async throws {
        let error = try await failure(.response(422, #"{"error": "none"}"#))

        XCTAssertEqual(error.statusCode, 422)
        XCTAssertTrue(error.foundNothing)
        XCTAssertTrue(error.message.contains("No medicine found"))
        XCTAssertFalse(error.isRetryable)
    }

    func testStatusMessages() async throws {
        let unsupported = try await failure(.response(415, "{}"))
        XCTAssertTrue(unsupported.message.contains("JPEG"))

        let broken = try await failure(.response(500, "{}"))
        XCTAssertTrue(broken.isRetryable)

        let explained = try await failure(.response(413, #"{"error": "Too large"}"#))
        XCTAssertEqual(explained.message, "Too large")

        let unexplained = try await failure(.response(418, "not json"))
        XCTAssertTrue(unexplained.message.contains("418"))
    }

    func testSuccessWithoutMedicinesIsAFailedScan() async throws {
        let error = try await failure(.response(200, "this is not json"))

        XCTAssertTrue(error.message.contains("No medicine found"))
        XCTAssertFalse(error.isRetryable)
    }

    func testTransportFailures() async throws {
        let refused = try await failure(.error(.cannotConnectToHost))
        XCTAssertTrue(refused.message.contains("Can't reach the server"))

        let slow = try await failure(.error(.timedOut))
        XCTAssertTrue(slow.message.contains("too long"))

        let dropped = try await failure(.error(.networkConnectionLost))
        XCTAssertTrue(dropped.message.contains("dropped"))
    }
}

/// Answers every request with one canned response or error.
final class StubProtocol: URLProtocol {
    enum Answer {
        case response(Int, String)
        case error(URLError.Code)
    }

    static var answer = Answer.response(200, "")
    static var lastRequest: URLRequest?

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }
    override func stopLoading() {}

    override func startLoading() {
        Self.lastRequest = request
        switch Self.answer {
        case .response(let status, let body):
            let response = HTTPURLResponse(
                url: request.url!, statusCode: status, httpVersion: "HTTP/1.1", headerFields: nil
            )!
            client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
            client?.urlProtocol(self, didLoad: Data(body.utf8))
            client?.urlProtocolDidFinishLoading(self)
        case .error(let code):
            client?.urlProtocol(self, didFailWithError: URLError(code))
        }
    }
}
