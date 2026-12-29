import XCTest
@testable import ShareExtension

/// The classification decides whether a shared item becomes an attachment or body text.
final class ShareProviderClassifierTests: XCTestCase {

    func testPlainTextIsText() {
        let kind = ShareProviderClassifier.kind(
            suggestedName: nil,
            conformsToFileURL: false,
            conformsToPlainText: true,
            conformsToURL: false,
            registeredTypes: []
        )

        XCTAssertEqual(kind, .text)
    }

    func testUrlIsUrl() {
        let kind = ShareProviderClassifier.kind(
            suggestedName: nil,
            conformsToFileURL: false,
            conformsToPlainText: false,
            conformsToURL: true,
            registeredTypes: []
        )

        XCTAssertEqual(kind, .url)
    }

    func testASuggestedNameMakesItAFileEvenWhenItConformsToPlainText() {
        let kind = ShareProviderClassifier.kind(
            suggestedName: "notes.txt",
            conformsToFileURL: false,
            conformsToPlainText: true,
            conformsToURL: false,
            registeredTypes: []
        )

        XCTAssertEqual(kind, .file)
    }

    func testAFileURLMakesItAFileEvenWhenItConformsToPlainText() {
        let kind = ShareProviderClassifier.kind(
            suggestedName: nil,
            conformsToFileURL: true,
            conformsToPlainText: true,
            conformsToURL: false,
            registeredTypes: []
        )

        XCTAssertEqual(kind, .file)
    }

    func testADataTypeMakesItAFile() {
        let kind = ShareProviderClassifier.kind(
            suggestedName: nil,
            conformsToFileURL: false,
            conformsToPlainText: false,
            conformsToURL: false,
            registeredTypes: ["public.data"]
        )

        XCTAssertEqual(kind, .file)
    }

    /// A plain-text provider advertises UTType.plainText, which conforms to .data - it must still
    /// be body text, not an attachment.
    func testPlainTextRegisteredTypeStaysText() {
        let kind = ShareProviderClassifier.kind(
            suggestedName: nil,
            conformsToFileURL: false,
            conformsToPlainText: true,
            conformsToURL: false,
            registeredTypes: [UTType.plainText.identifier]
        )

        XCTAssertEqual(kind, .text)
    }

    func testURLRegisteredTypeStaysURL() {
        let kind = ShareProviderClassifier.kind(
            suggestedName: nil,
            conformsToFileURL: false,
            conformsToPlainText: false,
            conformsToURL: true,
            registeredTypes: [UTType.url.identifier]
        )

        XCTAssertEqual(kind, .url)
    }
}
