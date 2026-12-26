import Shared
import UIKit

/// The app itself is written in Kotlin (`shared/`). This only makes it, and hands on what the phone tells an app.
@main
final class AppDelegate: UIResponder, UIApplicationDelegate {
    let core = IosApp(crypto: CryptoKitGcm())

    func application(_ application: UIApplication, didFinishLaunchingWithOptions options: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {
        core.start()
        return true
    }
}

final class SceneDelegate: UIResponder, UIWindowSceneDelegate {
    var window: UIWindow?
    private var core: IosApp? { (UIApplication.shared.delegate as? AppDelegate)?.core }

    func scene(_ scene: UIScene, willConnectTo session: UISceneSession, options: UIScene.ConnectionOptions) {
        guard let scene = scene as? UIWindowScene, let core else { return }
        let window = UIWindow(windowScene: scene)
        window.rootViewController = core.page(window: window)
        window.makeKeyAndVisible()
        self.window = window
        receive(options.urlContexts)
        if let item = options.shortcutItem { core.order(name: item.type, id: 0) }
    }

    /// Pictures and PDFs from another app.
    func scene(_ scene: UIScene, openURLContexts contexts: Set<UIOpenURLContext>) {
        receive(contexts)
    }

    private func receive(_ contexts: Set<UIOpenURLContext>) {
        let files = contexts.map(\.url).filter(\.isFileURL)
        if !files.isEmpty { core?.receive(urls: files) }
    }

    /// A shortcut on the app's icon. Its type is the name of an `Order` in Kotlin.
    func windowScene(_ scene: UIWindowScene, performActionFor item: UIApplicationShortcutItem, completionHandler: @escaping (Bool) -> Void) {
        core?.order(name: item.type, id: 0)
        completionHandler(true)
    }
}
