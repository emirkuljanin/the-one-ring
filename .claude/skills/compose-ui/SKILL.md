---
name: compose-ui
description: Building screens in The One Ring with Compose Multiplatform 1.11, covering the screen specs in docs/product.md, the bottom-nav app shell (navigation-compose), the UiState/ViewModel/Screen pattern, the four UI states, Canvas charts (hypnogram, line + baseline band, bars), sync UI via SyncCoordinator and pull-to-refresh, demo mode and previews, theme and accessibility. Use for any UI work in composeApp.
---

# Compose UI

**What to show** comes from `docs/product.md` → Screen specs. Don't ask the owner about layout or metrics; follow the spec and list your choices in the reply.

## App shell (built by the first feature that adds a second screen)
- `ui/shell/AppShell.kt`: Material3 `Scaffold` plus a `NavigationBar` with **Today · Sleep · Heart · Oxygen · Activity · Device**. It uses `org.jetbrains.androidx.navigation:navigation-compose` (catalog alias `androidx-navigation-compose`, 2.9.2) with type-safe `@Serializable` routes.
- `CoreStatusScreen` becomes Device → Diagnostics.
- `App(container, floatingTabBar)` hosts `AppShell`. The second one is the iPhone's glass bar (`iosMain/…/ui/shell/GlassTabBar.kt`, ADR 0011); null means Material's bar.
- **Every scrolling screen calls `.clearOfTabBar()` right after `.verticalScroll(…)`**, or its last card stays under the glass bar. A build rule checks it. For a form, `imePadding()` comes before both. The rule refuses a `LazyColumn` for now: it needs the room in its `contentPadding`, and nothing offers that yet.
- **The app turns to landscape.** `AppShell` keeps pages clear of the notch. A dialog's text goes in `DialogText`, which scrolls on a low screen.

## Screen pattern (copy `ui/status/` as the template)
```
ui/<feature>/
├─ <Feature>UiState.kt     sealed interface: Loading | Empty(reason) | Error(message) | Content(…UI-ready values)
├─ <Feature>ViewModel.kt   ViewModel(repo interfaces). Exposes StateFlow<UiState>; event functions
├─ <Feature>Screen.kt      @Composable <Feature>Screen(vm): collectAsStateWithLifecycle()
│                          @Composable <Feature>Content(state, onEvent…): stateless, previewable
└─ PreviewData.kt          sample UiStates built from :core demo data (synthetic)
```
- Create ViewModels with `viewModel { FooViewModel(container.fooRepository) }`. Never construct repositories inside composables.
- A day or night the user picks lives in `PickedDate` (`ui/components`), over the `SavedStateHandle` from `createSavedStateHandle()`, so it survives Android ending the app. Never the key: see `ring-safety`.
- Formatting (units, dates, "—" for null, the serial redacted to its last 4) happens in the ViewModel or a mapper.
- **Empty reasons are specific:**
  - "Not paired yet: pair your ring on the Device tab"
  - "Your ring hasn't measured blood oxygen lately. The measurement may be switched off."
  - "Not enough nights yet (3/5)"
  - "No data for this night"

## Texts (ADR 0010)
- **No text in the code.** Add a key to `composeResources/values/strings.xml` **and** `values-nb/strings.xml`, for what a screen reader says too. A build rule fails on a literal, a missing key or different placeholders.
- A mapper or ViewModel returns `uiText(Res.string.key, values…)`. A composable shows it with `asString()`, or uses `stringResource` directly. Both are composable, so call them before a `semantics { }` or Canvas block, not inside.
- Translate whole sentences with placeholders (`%1$s`). `joined()` is only for lists.
- Numbers, dates and units go through the helpers in `ui/components`, which take their format from the translation files.
- An error starts with a translated sentence. A technical message comes after "Details:", in English.
- `NorwegianTest` runs every tab in Norwegian, and `NorwegianCardsTest` what demo mode never shows (measurements, key texts): look at its screenshots after a text change, because Norwegian words are often longer.

## Sync UI
- `SyncCoordinator` (app-scoped, in `:core`) owns syncing. ViewModels expose `container.syncCoordinator.state` and call `syncNow(Manual)`. They never run a sync in `viewModelScope` themselves.
- Pull-to-refresh: Material3 `PullToRefreshBox` on **Today** and **Device**. `isRefreshing` comes from `SyncState`.
- Show the stage label (auth → setup → time → sync), the event count, the last sync time, and errors with Retry. When there's no paired ring, show the "Pair your ring" call to action instead.

Views that several features share (`WorkingRow`, `ProblemText`) live in `ui/components/`, so features don't import from each other for them.

## Charts (`ui/charts/`, Canvas only, no chart library)
Read the `dataviz` skill before choosing colours or building stat tiles. Apply its palette, form and labelling rules to Compose Canvas. Ignore the HTML-only parts (hover tooltips, table views), and don't run its Node validator: that would be a new tool. The primitives:
- **`Hypnogram`:** a step chart. Rows from top to bottom are Awake, REM, Light, Deep. X is time from `start_unix`, with 30 s epochs (`stages_full`) or display cells (`stages`). It uses one ordinal colour ramp, with Awake as a neutral accent.
  **Stage colours** (`StageColors` in `Palette.kt`): one blue ramp, with Deep furthest from the background, then Light, then REM, and Awake as a neutral gray. On dark the ramp runs the other way, so Deep is the palest blue there.
- **`LineWithBand`:** a nightly series with gaps over the band of usual values (± MAD, `docs/scores.md`). It's used for RHR, HRV, SpO2 and temperature trends.
- **`Bars`:** daily bars, optionally stacked (asleep time by stage, steps).
- **`TimeCurveChart`:** points on a true time axis, with gaps (SpO2 overnight, two weeks of battery).

Charts take plain models (`List<ChartPoint?>`, ranges, labels), never DTOs. Label the axes with units, and add a `semantics { contentDescription = "<one-sentence summary>" }`.

## Demo mode and previews
- Previews use `PreviewData.kt`, which builds UiStates from `SyntheticSummary` (synthetic). Don't call Rust in previews.
- Emulator checks: run debug builds in demo mode (`docs/product.md`) and screenshot each state you can reach. Loading, Error and Empty are covered by previews.

## Theme
- **Gold is for what can be tapped or is selected, blue is for data**, and everything else is a warm neutral (`docs/product.md` → Colours, with its one exception).
- `ui/theme/Palette.kt` holds every colour, for light and dark. Screens take them from `MaterialTheme.colorScheme` and charts from `LocalChartColors.current` (`series`, `selection`, `stages`). A build rule rejects a colour written anywhere else, named ones such as `Color.Red` included. The picked day in a chart gets a `primary` frame and label: the pale `selection` fill alone is too faint to show it.
- `PaletteTest` calculates the contrast and how far apart the stages are, also when colour-blind. After changing a colour, run it, re-record the screenshots and look at them in light and dark.
- The Android launch window repeats the theme's background in `androidApp/src/main/res/values*/colors.xml`. A build rule keeps them equal.
- Buttons: `Button` for a screen's main action and our `SecondaryButton` (`ui/components`) for the others, not Material's `OutlinedButton`: its label is gray and its border hardly visible.
- Type, spacing and shapes are Material's defaults.

## Accessibility and polish
- An animation that doesn't stop by itself checks `prefersNoMotion()` (`ui/theme/Motion.kt`) and has a still version. Read the time only while drawing, so a frame doesn't recompose (`ui/heart/live/RipplePicture.kt`).
- Touch targets of at least 48 dp, contrast-checked colours, content descriptions on icons and charts.
- The layout must survive the largest font scale.
- Edge-to-edge: use Scaffold insets or `safeContentPadding()`.
