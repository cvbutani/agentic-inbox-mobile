import Foundation
import UniformTypeIdentifiers

/// How a shared item is delivered to the composer.
enum ShareItemKind: Equatable {
    /// A file the user expects as an attachment (even a ".txt" - it conforms to plain text too).
    case file
    /// Text that belongs in the message body.
    case text
    /// A URL that belongs in the message body.
    case url
}

/// The classification the Share Extension uses, kept separate from the UIKit plumbing so it can
/// be tested on its own.
///
/// Order matters: real file evidence (a suggested name or a file URL) wins, then text and URLs -
/// which also conform to .data, so checking data first would send a plain-text share to the file
/// folder - and anything else is treated as a file so it is attached rather than dropped.
enum ShareProviderClassifier {
    static func kind(
        suggestedName: String?,
        conformsToFileURL: Bool,
        conformsToPlainText: Bool,
        conformsToURL: Bool,
        registeredTypes: [String]
    ) -> ShareItemKind {
        // Real file evidence first: a named or file-URL-backed provider is an attachment.
        if suggestedName != nil || conformsToFileURL {
            return .file
        }
        // Then text and URLs, before the generic data fallback: text and URL types also conform
        // to .data, so checking data first would send a plain-text share to the file folder.
        if conformsToPlainText {
            return .text
        }
        if conformsToURL {
            return .url
        }
        // Nothing said it is text or a URL, and it carries no file evidence either: treat it as a
        // file so it is attached rather than dropped.
        _ = registeredTypes
        return .file
    }
}
