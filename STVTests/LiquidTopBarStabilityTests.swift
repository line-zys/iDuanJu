import SwiftUI
import UIKit
import XCTest
@testable import STV

/// 回归测试：切换 `liquidTopBar(collapsible:)` 时必须保持视图结构稳定，不能重建内容或顶栏子树（避免搜索框失焦）。
@MainActor
final class LiquidTopBarStabilityTests: XCTestCase {
    private final class ProbeCounters {
        var barMakeCount = 0
        var barDismantleCount = 0
        var contentMakeCount = 0
        var contentDismantleCount = 0
    }

    private struct LifecycleProbe: UIViewRepresentable {
        let onMake: () -> Void
        let onDismantle: () -> Void

        func makeUIView(context: Context) -> UIView {
            onMake()
            return UIView(frame: .zero)
        }

        func updateUIView(_ uiView: UIView, context: Context) {}

        static func dismantleUIView(_ uiView: UIView, coordinator: Coordinator) {
            coordinator.onDismantle()
        }

        final class Coordinator {
            let onDismantle: () -> Void
            init(onDismantle: @escaping () -> Void) { self.onDismantle = onDismantle }
        }

        func makeCoordinator() -> Coordinator {
            Coordinator(onDismantle: onDismantle)
        }
    }

    private struct HostView: View {
        @Binding var collapsible: Bool
        let counters: ProbeCounters

        var body: some View {
            ScrollView {
                VStack {
                    LifecycleProbe(
                        onMake: { counters.contentMakeCount += 1 },
                        onDismantle: { counters.contentDismantleCount += 1 }
                    )
                    .frame(height: 100)
                }
            }
            .liquidTopBar(collapsible: collapsible) {
                HStack {
                    Text("搜索")
                    LifecycleProbe(
                        onMake: { counters.barMakeCount += 1 },
                        onDismantle: { counters.barDismantleCount += 1 }
                    )
                    .frame(width: 20, height: 44)
                }
            }
        }
    }

    func testLiquidTopBarDoesNotUseConditionalContentType() {
        let fixed = Text("content").liquidTopBar(collapsible: false) { Text("bar") }
        let collapsible = Text("content").liquidTopBar(collapsible: true) { Text("bar") }
        let fixedType = String(describing: type(of: fixed))
        let collapsibleType = String(describing: type(of: collapsible))

        XCTAssertEqual(fixedType, collapsibleType)
        XCTAssertFalse(fixedType.contains("_ConditionalContent"), "liquidTopBar 不应按 collapsible 分支切换不同视图结构: \(fixedType)")
    }

    func testTogglingCollapsibleKeepsBarAndContentSubtreeIdentity() {
        let counters = ProbeCounters()
        var collapsible = true
        let binding = Binding(get: { collapsible }, set: { collapsible = $0 })

        let window = UIWindow(frame: CGRect(x: 0, y: 0, width: 390, height: 844))
        let host = UIHostingController(rootView: HostView(collapsible: binding, counters: counters))
        window.rootViewController = host
        window.makeKeyAndVisible()
        host.view.layoutIfNeeded()
        RunLoop.main.run(until: Date().addingTimeInterval(0.05))

        XCTAssertEqual(counters.barMakeCount, 1)
        XCTAssertEqual(counters.contentMakeCount, 1)

        collapsible = false
        host.rootView = HostView(collapsible: binding, counters: counters)
        host.view.layoutIfNeeded()
        RunLoop.main.run(until: Date().addingTimeInterval(0.05))

        collapsible = true
        host.rootView = HostView(collapsible: binding, counters: counters)
        host.view.layoutIfNeeded()
        RunLoop.main.run(until: Date().addingTimeInterval(0.05))

        XCTAssertEqual(counters.barMakeCount, 1, "切换 collapsible 时顶栏子树不得重建")
        XCTAssertEqual(counters.barDismantleCount, 0, "切换 collapsible 时顶栏子树不得销毁")
        XCTAssertEqual(counters.contentMakeCount, 1, "切换 collapsible 时内容子树不得重建")
        XCTAssertEqual(counters.contentDismantleCount, 0, "切换 collapsible 时内容子树不得销毁")
    }
}
