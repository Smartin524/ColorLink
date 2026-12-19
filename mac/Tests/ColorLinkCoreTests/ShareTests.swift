import XCTest
@testable import ColorLinkCore

final class ShareTests: XCTestCase {
    func testWeChatNotificationChecksCurrentStateOnlyForWeChat() {
        func notification(_ pkg: String) -> PhoneNotification {
            PhoneNotification(key: "1", pkg: pkg, app: "微信", sms: false, title: "", text: "", time: 1)
        }
        let message = notification("com.tencent.mm")
        XCTAssertTrue(message.shouldMirror(wechatRunning: false))
        XCTAssertFalse(message.shouldMirror(wechatRunning: true))
        XCTAssertTrue(message.shouldMirror(wechatRunning: false))
        func unexpectedCheck() -> Bool { XCTFail("Unexpected process lookup"); return true }
        XCTAssertTrue(notification("com.android.mms").shouldMirror(wechatRunning: unexpectedCheck()))
    }

    func testClipboardWithAndWithoutReceipt() {
        for id in [nil, "r1"] {
            let extra = id.map { ",\"receipt\":\"\($0)\"" } ?? ""
            let data = Data("{\"text\":\"中文\"\(extra)}".utf8)
            guard case .clipboard(let text, let receipt) = PhoneClient.decode("clipboard", data) else {
                return XCTFail("Expected clipboard event")
            }
            XCTAssertEqual(text, "中文")
            XCTAssertEqual(receipt, id)
        }
    }

    func testSharedFileReceipt() {
        let data = Data(#"{"items":[{"id":"1","name":"a","mime":"b","size":2}],"receipt":"r2"}"#.utf8)
        guard case .shared(let items, let receipt) = PhoneClient.decode("shared", data) else {
            return XCTFail("Expected shared event")
        }
        XCTAssertEqual(items.first?.id, "1")
        XCTAssertEqual(receipt, "r2")
    }
}
