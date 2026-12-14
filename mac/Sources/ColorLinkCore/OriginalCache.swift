import Foundation

/// 不同手机可以有完全相同的媒体 ID、时间和文件名。原图与缩略图一样，按手机隔离。
public actor OriginalCache {
    private var pending: [URL: Task<URL, Error>] = [:]

    public init() {}

    static func location(_ item: MediaItem, deviceID: String) -> URL {
        let folder = PhoneClient.safeName(deviceID)
        return AppDirs.caches.appendingPathComponent("originals/\(folder)/\(item.cacheKey)")
            .appendingPathComponent(PhoneClient.safeName(item.name))
    }

    public static func stored(_ item: MediaItem, deviceID: String) -> URL? {
        let url = location(item, deviceID: deviceID)
        return FileManager.default.fileExists(atPath: url.path) ? url : nil
    }

    public func fetch(_ item: MediaItem, deviceID: String, client: PhoneClient) async throws -> URL {
        let url = Self.location(item, deviceID: deviceID)
        if let task = pending[url] { return try await task.value }
        if FileManager.default.fileExists(atPath: url.path) { return url }
        let task = Task { try await client.download(item, to: url.deletingLastPathComponent()) }
        pending[url] = task
        defer { pending[url] = nil }
        return try await task.value
    }
}
