---
name: compose-ui
description: Building screens in The One Ring with Compose Multiplatform 1.11, covering the screen specs in docs/product.md, the bottom-nav app shell (navigation-compose), the UiState/ViewModel/Screen pattern, the four UI states, Canvas charts (hypnogram, line + baseline band, bars), sync UI via SyncCoordinator and pull-to-refresh, demo mode and previews, theme and accessibility. Use for any UI work in composeApp.
---

# Compose UI

**What to show** comes from `docs/product.md` → Screen specs. Don't ask the owner about layout or metrics; follow the spec and list your choices in the reply.

## App shell (built by the first feature that adds a second screen)
- `ui/shell/AppShell.kt`: Material3 `Scaffold` plus a `NavigationBar` with **Today · Sleep · Heart · SpO2 · Activity · Device**. It uses `org.jetbrains.androidx.navigation:navigation-compose` (catalog alias `androidx-navigation-compose`, 2.9.2) with type-safe `@Serializable` routes.
- Unbuilt destinations show a `ComingSoon` placeholder.
- `CoreStatusScreen` becomes Device → Diagnostics.
- `App(container)` hosts `AppShell`.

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
- Formatting (units, dates, "—" for null, the serial redacted to its last 4) happens in the ViewModel or a mapper.
- **Empty reasons are specific:**
  - "Not paired yet: pair your ring on the Device tab"
  - "Your ring hasn't measured SpO2 lately. It may be switched off."
  - "Not enough nights yet (3/5)"
  - "No data for this night"

## Sync UI
- `SyncCoordinator` (app-scoped, in `:core`) owns syncing. ViewModels expose `container.syncCoordinator.state` and call `syncNow(Manual)`. They never run a sync in `viewModelScope` themselves.
- Pull-to-refresh: Material3 `PullToRefreshBox` on **Today** and **Device**. `isRefreshing` comes from `SyncState`.
- Show the stage label (auth → setup → time → sync), the event count, the last sync time, and errors with Retry. When there's no paired ring, show the "Pair your ring" call to action instead.

Views that several features share (`WorkingRow`, `ProblemText`) live in `ui/components/`, so features don't import from each other for them.

## Charts (`ui/charts/`, Canvas only, no chart library)
Read the `dataviz` skill before choosing colours or building stat tiles. Apply its palette, form and labelling rules to Compose Canvas. Ignore the HTML-only parts (hover tooltips, table views), and don't run its Node validator: that would be a new tool. The primitives:
- **`Hypnogram`:** a step chart. Rows from top to bottom are Awake, REM, Light, Deep. X is time from `start_unix`, with 30 s epochs (`stages_full`) or display cells (`stages`). It uses one ordinal colour ramp, with Awake as a neutral accent.
  **Stage colour tokens** (define once in `Theme.kt`): Deep = the darkest step of one blue ordinal ramp, then Light and REM as lighter steps, with Awake as a neutral gray. The light theme uses ramp steps 600/450/300 and the dark theme 300/450/600. This is pre-approved, so it doesn't need the dataviz validator.
- **`LineWithBand`:** a nightly series with gaps over the band of usual values (± MAD, `docs/scores.md`). It's used for RHR, HRV, SpO2 and temperature trends.
- **`Bars`:** daily bars, optionally stacked (asleep time by stage, steps).
- **`OvernightCurveChart`:** `series_t` points on a true time axis (SpO2 and HR overnight).

Charts take plain models (`List<ChartPoint?>`, ranges, labels), never DTOs. Label the axes with units, and add a `semantics { contentDescription = "<one-sentence summary>" }`.

## Demo mode and previews
- Previews use `PreviewData.kt`, which builds UiStates from `SyntheticSummary` (synthetic). Don't call Rust in previews.
- Emulator checks: run debug builds in demo mode (`docs/product.md`) and screenshot each state you can reach. Loading, Error and Empty are covered by previews.

## Theme
`ui/theme/Theme.kt` (`OneRingTheme`) holds the gold placeholder palette. Phase 3 adds tokens (colours, type, spacing, shapes) there. Support dark mode, and take stage and chart colours from the theme.

## Accessibility and polish
- Touch targets of at least 48 dp, contrast-checked colours, content descriptions on icons and charts.
- The layout must survive the largest font scale.
- Edge-to-edge: use Scaffold insets or `safeContentPadding()`.
