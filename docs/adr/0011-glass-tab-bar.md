# 0011. The iPhone's own glass tab bar over the shared UI

- Status: Accepted
- Date: 2026-12-25

## Context
From iOS 26 Apple's bars are made of "liquid glass": the page shows through them, bent and blurred. iOS draws that only for its own controls, and our UI is drawn by Compose. The owner wanted it for the bottom bar, saw a trial on CI's simulator and kept it. What we compared: [the investigation](../research/2026-12-25-liquid-glass.md).

## Decision
- **Only the tab bar, and only from iOS 26.** `GlassTabBar` (`composeApp/src/iosMain/…/ui/shell`) puts a bare `UITabBar` over the Compose canvas. Android and older iPhones keep Material's bar.
- **A slot, not `expect`/`actual`:** `App(container, floatingTabBar)` takes a composable or null, and only `MainViewController` passes one. A test can pass a plain row instead.
- **The bar only shows the tabs.** Which one is open stays with the shared navigation, so both phones behave the same.
- **The pages run on under the bar**, because glass needs something behind it. Every scrolling screen calls `clearOfTabBar()` right after `verticalScroll(…)`: room at its end, nothing with Material's bar. A build rule (`ConventionsTest`) checks that none forgets it.
- **CI takes its pictures on iOS 26 or newer**, and fails without such a simulator: on an older one the bar wouldn't be there.

## Consequences
- Roborazzi can't see the bar. `FloatingTabBarTest` checks the shell with a stand-in, and CI's screenshots (both languages, light and dark, and one in landscape) show the real one.
- The tab icons are drawn once more as images for UIKit.
- `placedAsOverlay` is experimental in Compose Multiplatform 1.11: look at the bar after an upgrade.
- Apple's guideline is at most five tabs. Our six fit on the simulator's iPhone in both languages; a seventh needs another look.

## Alternatives considered
- **A SwiftUI shell with Compose pages:** splits the navigation between Swift and Kotlin, and Apple's tab controller hides two of our six tabs behind "More".
- **Glass drawn by a Compose library:** an imitation, a new dependency, and the newest versions need a newer Compose than the pinned one.
