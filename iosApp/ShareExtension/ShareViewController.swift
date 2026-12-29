import Foundation
import UIKit
import UniformTypeIdentifiers

/// Share Extension entry point for "Share to Agentic Inbox".
///
/// Text is forwarded in the `agenticinbox://compose?body=...&subject=...` URL; files are copied
/// into a unique per-share session folder under the App Group's `share-inbox`, and each copied
/// path is added to the URL as a `file=` parameter. The app reads only those exact paths, so
/// stale files from an earlier share can never be attached to a later text-only share.
///
/// This target is NOT yet part of `iosApp.xcodeproj` — see README.md in this folder for the
/// Xcode steps to add it (new Share Extension target, App Group, Info.plist changes).
final class ShareViewController: UIViewController {
    private let appGroup = "group.com.sonicstarsolutions.agentic.inbox"
    private let inboxFolder = "share-inbox"

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .clear
        collectAndOpen()
    }

    private func collectAndOpen() {
        let items = (extensionContext?.inputItems as? [NSExtensionItem]) ?? []
        let providers = items.flatMap { $0.attachments ?? [] }
        let subject = (items.first?.attributedContentText?.string ?? "").trimmingCharacters(in: .whitespacesAndNewlines)

        // Files first: a shared ".txt" conforms to plain text too, but it is a file the user
        // expects to be attached, not text pasted into the body. Only a provider that is not
        // file-backed counts as text.
        let kinds = providers.map { provider in
            (
                provider,
                ShareProviderClassifier.kind(
                    suggestedName: provider.suggestedName,
                    conformsToFileURL: provider.hasItemConformingToTypeIdentifier(UTType.fileURL.identifier),
                    conformsToPlainText: provider.hasItemConformingToTypeIdentifier(UTType.plainText.identifier),
                    conformsToURL: provider.hasItemConformingToTypeIdentifier(UTType.url.identifier),
                    registeredTypes: provider.registeredTypeIdentifiers
                )
            )
        }
        let fileProviders = kinds.filter { $0.1 == .file }.map { $0.0 }
        let textProviders = kinds.filter { $0.1 == .text }.map { $0.0 }
        let urlProviders = kinds.filter { $0.1 == .url }.map { $0.0 }

        let group = DispatchGroup()
        let lock = NSLock()
        let shareId = UUID().uuidString
        var texts: [String] = []
        var copiedFiles: [String] = []
        var failedFiles: [String] = []

        for provider in urlProviders {
            group.enter()
            provider.loadItem(forTypeIdentifier: UTType.url.identifier, options: nil) { item, _ in
                defer { group.leave() }
                let value: String?
                if let url = item as? URL {
                    value = url.absoluteString
                } else if let url = item as? NSURL {
                    value = url.absoluteString
                } else {
                    value = nil
                }
                if let value = value {
                    lock.lock()
                    texts.append(value)
                    lock.unlock()
                }
            }
        }

        for provider in textProviders {
            group.enter()
            provider.loadItem(forTypeIdentifier: UTType.plainText.identifier, options: nil) { item, _ in
                defer { group.leave() }
                let value: String?
                if let text = item as? String {
                    value = text
                } else if let text = item as? NSAttributedString {
                    value = text.string
                } else {
                    value = nil
                }
                if let value = value {
                    lock.lock()
                    texts.append(value)
                    lock.unlock()
                }
            }
        }

        for provider in fileProviders {
            // A file-backed provider may also conform to plain text, so prefer its own type.
            let typeIdentifier = provider.registeredTypeIdentifiers.first {
                UTType($0)?.conforms(to: .data) == true
            } ?? UTType.data.identifier
            group.enter()
            provider.loadFileRepresentation(forTypeIdentifier: typeIdentifier) { url, _ in
                defer { group.leave() }
                let filename: String
                if let url = url, !url.lastPathComponent.isEmpty {
                    filename = url.lastPathComponent
                } else {
                    filename = provider.suggestedName ?? "attachment"
                }
                guard let url = url,
                      let container = FileManager.default.containerURL(
                        forSecurityApplicationGroupIdentifier: self.appGroup
                      ) else {
                    lock.lock()
                    failedFiles.append(filename)
                    lock.unlock()
                    return
                }
                let directory = container
                    .appendingPathComponent(self.inboxFolder, isDirectory: true)
                    .appendingPathComponent(shareId, isDirectory: true)
                do {
                    try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
                    var destination = directory.appendingPathComponent(url.lastPathComponent)
                    if FileManager.default.fileExists(atPath: destination.path) {
                        destination = directory.appendingPathComponent("\(UUID().uuidString)-\(url.lastPathComponent)")
                    }
                    try FileManager.default.copyItem(at: url, to: destination)
                    lock.lock()
                    copiedFiles.append(destination.path)
                    lock.unlock()
                } catch {
                    // Surface the failure to the app instead of silently dropping the attachment.
                    lock.lock()
                    failedFiles.append(filename)
                    lock.unlock()
                }
            }
        }

        group.notify(queue: .main) { [weak self] in
            guard let self = self else { return }
            let text = texts.joined(separator: "\n").trimmingCharacters(in: .whitespacesAndNewlines)
            var components = URLComponents()
            components.scheme = "agenticinbox"
            components.host = "compose"
            var query: [URLQueryItem] = []
            if !text.isEmpty {
                query.append(URLQueryItem(name: "body", value: text))
            }
            if !subject.isEmpty {
                query.append(URLQueryItem(name: "subject", value: subject))
            }
            for path in copiedFiles.sorted() {
                query.append(URLQueryItem(name: "file", value: path))
            }
            for name in failedFiles.sorted() {
                query.append(URLQueryItem(name: "failed", value: name))
            }
            components.queryItems = query
            self.openMainApp(components.url)
        }
    }

    private var shareInboxURL: URL? {
        FileManager.default
            .containerURL(forSecurityApplicationGroupIdentifier: appGroup)?
            .appendingPathComponent(inboxFolder, isDirectory: true)
    }

    /// Fallback handoff for hosts where `extensionContext.open` is unavailable for share
    /// extensions: the app checks this file whenever it becomes active (see `IosShareIntents`).
    private func savePendingShare(_ url: URL) {
        guard let inbox = shareInboxURL else { return }
        let pending = inbox.appendingPathComponent("pending-share.txt")
        do {
            try FileManager.default.createDirectory(at: inbox, withIntermediateDirectories: true)
            try url.absoluteString.write(to: pending, atomically: true, encoding: .utf8)
        } catch {
            // Best effort: opening the app directly is still the primary handoff.
        }
    }

    private func clearPendingShare() {
        guard let inbox = shareInboxURL else { return }
        try? FileManager.default.removeItem(at: inbox.appendingPathComponent("pending-share.txt"))
    }

    private func openMainApp(_ url: URL?) {
        guard let url = url else {
            extensionContext?.completeRequest(returningItems: nil)
            return
        }
        var completed = false
        let finish: () -> Void = { [weak self] in
            DispatchQueue.main.async {
                guard !completed else { return }
                completed = true
                self?.extensionContext?.completeRequest(returningItems: nil)
            }
        }
        savePendingShare(url)
        extensionContext?.open(url) { [weak self] success in
            if success {
                self?.clearPendingShare()
            }
            finish()
        }
        // The open completion handler isn't guaranteed to be called for Share Extensions;
        // dismiss the share sheet regardless so the extension never stays stuck on screen.
        // The pending file stays behind until the app consumes it if the open never landed.
        DispatchQueue.main.asyncAfter(deadline: .now() + 1, execute: finish)
    }
}
