# Liquid glass on the iPhone

Trello #22, 2026-12-25. Written before anything was tried in our app. The trial worked and the owner kept the bar: see [Result](#result) and [ADR 0011](../adr/0011-glass-tab-bar.md).

**Recommendation:** use Apple's real glass for the tab bar only, on iOS 26 and newer, as a native `UITabBar` on top of our shared Compose UI. Try it on the simulator first, because one question can't be answered on paper: whether our **six** tabs fit. Android and older iPhones keep today's bar.

## What it is
Liquid Glass is the look Apple introduced with iOS 26. Bars and controls are a see-through layer that bends what scrolls behind them. Apple describes it as a layer for **navigation and controls**, above the content, and asks apps to use it sparingly on anything of their own ([Apple][apple]). So our cards and charts should stay as they are.

iOS draws the effect itself, and only for its own controls. Our UI is drawn by Compose, so it doesn't get the look by itself ([JetBrains][jetbrains]).

## What we have
- CI builds with Xcode 26.6, so Apple's own controls in our app would get the glass look on iOS 26. No new tool is needed.
- Compose Multiplatform 1.11.1 is new enough for `placedAsOverlay` (experimental, added in 1.10): it puts a native view above the Compose UI, so that it can be see-through ([release notes][cmp110]).
- The app supports iOS 16 and newer, so today's bar has to stay for older versions.
- The bottom bar has six tabs, and all navigation is shared Kotlin (`AppShell.kt`).

## Options

| | A. Native bar over Compose | B. SwiftUI shell | C. Glass drawn in Compose |
|---|---|---|---|
| What | A `UITabBar` above the shared UI | SwiftUI owns the tabs and the navigation, and Compose draws each screen | A library imitates the effect |
| Real Apple glass | Yes, the bar only | Yes, bar and top bars | No |
| Shared navigation | Stays | Split: iOS gets its own in Swift | Stays |
| Android | Unchanged | Unchanged, but shared screens need switches | Could get it too |
| Six tabs | **Unknown, to be tried** | No: four tabs plus "More" | Yes |
| Accessibility settings | iOS handles them | iOS handles them | Ours to handle |
| New library | No | No | Yes |
| Effort | Medium | Large | Small to medium |

**A** is what one developer ended up with, after building B and removing it again ([report][devto]). They say the glass does show the Compose content behind it. That is a single report, so we have to see it for ourselves. What it cost them was mostly the height of the bar: empty strips, and trouble with the keyboard.

**B** is JetBrains' documented way ([guide][jetbrains]). It moves part of the navigation out of shared Kotlin into Swift, and the app has to keep the old path for older iPhones as well. Apple's tab controller shows only the first four of six tabs, plus "More" ([Apple][tabs]).

**C** always stays an imitation, and doesn't follow Apple's changes. The newest versions of two libraries ([Haze][haze], [Backdrop][backdrop]) need Compose Multiplatform 1.13, and we are pinned to 1.11.1. [Liquid][liquid] 1.1.1 was built for 1.10. Its full effect needs Android 13. Backdrop has an open report of flickering on real iPhones.

## What option A needs
1. **The bar:** a `UITabBar` in `iosMain`, shown only on iOS 26 and newer. It takes our tab names, our icons turned into `UIImage`s, and the accent colour from the theme. Only CI can compile `iosMain` (Swift too, for option B), so every attempt is a CI run.
2. **A seam in `AppShell`:** the shell asks for "the bottom bar" and gets Material's or the native one. Which tab is selected stays in the shared navigation.
3. **Content behind the bar:** glass needs something behind it. Today every screen stops above the bar. Each scrolling screen would run underneath it, with space at the end so that the last card can be reached.
4. **The keyboard:** "Your details" and "Import ring key" use `imePadding()`, so check both.
5. **The key screens:** the cover that hides them is a window above everything else, so it should hide the native bar too. Check it on the iPhone.
6. **Tests:** Roborazzi can't see a native bar. CI's simulator screenshot can.

## Six tabs
Apple's guideline is at most five tabs on an iPhone (quoted by [SAP][sap]; we couldn't open Apple's own page). The "More" tab comes from Apple's tab **controller**. A bare `UITabBar`, as in option A, has no controller, but we found nobody who shows six items on iOS 26. The Norwegian names are slightly longer too ("Aktivitet", "Oksygen").

If six don't fit, the choices are to move one screen (Oxygen could become part of Heart, for example) or to keep today's bar. That would be the owner's decision, because it changes the app on both platforms.

## Next step
A small trial on a branch: the native bar with six tabs over our Today screen with demo data, in English and Norwegian, light and dark, as screenshots from CI's simulator. The branch also has to change `ios.yml`, which takes one screenshot today and doesn't run on branch pushes: start it by hand, without the `.ipa`. The trial answers whether six tabs fit and whether our content shows through. Only then decide about the rest.

The owner's iPhone needs iOS 26 or newer to show any of it.

## Result
Option A, tried on 2026-12-25 on CI's simulator (iPhone 17, iOS 26.5): all six tabs fit, in English and Norwegian, light and dark, and the page shows blurred through the bar. The owner kept it.

Still to be seen on a real iPhone: tapping from tab to tab, the keyboard on "Your details" and "Import ring key", dialogs over the bar, the key screens' cover over it, and how smoothly it scrolls.

## Not checked
- Two discussions in the Kotlin Slack archive, one Medium article and Apple's guideline pages on tab bars and materials couldn't be opened.
- What iOS 27 changes. Forum posts say that its SDK no longer lets apps opt out of the new look. That doesn't affect us, because we don't opt out.
- How smoothly it runs on a real iPhone.

[apple]: https://developer.apple.com/documentation/technologyoverviews/adopting-liquid-glass.md
[tabs]: https://developer.apple.com/documentation/uikit/uitabbarcontroller.md
[jetbrains]: https://kotlinlang.org/docs/multiplatform/ios-liquid-glass.html
[cmp110]: https://kotlinlang.org/docs/multiplatform/whats-new-compose-110.html
[devto]: https://dev.to/shivathapaa/i-built-jetbrains-official-liquid-glass-setup-then-deleted-it-4hoh
[haze]: https://github.com/chrisbanes/haze
[backdrop]: https://github.com/Kyant0/AndroidLiquidGlass
[liquid]: https://github.com/FletchMcKee/liquid
[sap]: https://www.sap.com/design-system/fiori-design-ios/v25-4/components/navigation-and-search/tab-bar/usage
