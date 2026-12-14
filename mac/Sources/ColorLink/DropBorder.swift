import SwiftUI

/// 只画从顶边中点到右边中点的四分之一圈，再镜像。两个中点都落在间隙中央，接缝不会多出半截虚线。
struct DropBorder: Shape {
    let radius: CGFloat

    func path(in rect: CGRect) -> Path {
        let width: CGFloat = 1.5
        let box = rect.insetBy(dx: width / 2, dy: width / 2)
        guard box.width > 0, box.height > 0 else { return Path() }
        let r = min(radius - width / 2, box.width / 2, box.height / 2)
        let length = (box.width + box.height) / 2 - 2 * r + .pi * r / 2
        let period = length / max(1, (length / 10).rounded())
        var quarter = Path()
        quarter.move(to: CGPoint(x: box.midX, y: box.minY))
        quarter.addArc(center: CGPoint(x: box.maxX - r, y: box.minY + r), radius: r,
                       startAngle: .degrees(-90), endAngle: .zero, clockwise: false)
        quarter.addLine(to: CGPoint(x: box.maxX, y: box.midY))
        let stroke = quarter.strokedPath(StrokeStyle(lineWidth: width, dash: [period * 0.6, period * 0.4],
                                                   dashPhase: period * 0.8))
        var result = Path()
        for x: CGFloat in [1, -1] {
            for y: CGFloat in [1, -1] {
                let mirror = CGAffineTransform(a: x, b: 0, c: 0, d: y,
                                               tx: box.midX * (1 - x), ty: box.midY * (1 - y))
                result.addPath(stroke, transform: mirror)
            }
        }
        return result
    }
}
