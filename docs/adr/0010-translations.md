# 0010. Every text comes from translation files

- Status: Accepted
- Date: 2026-12-23

## Context
Every text was written in the Kotlin code, in English: in composables, in mappers and ViewModels, and some in `:core`. The owner asked for translations and for no hardcoded texts, starting with English (default) and Norwegian bokmål (`nb`).

## Decision
- **Compose Multiplatform's own resources** hold the texts of the shared app: `composeApp/src/commonMain/composeResources/values/strings.xml` (English) and `values-nb/strings.xml`. It's part of the pinned Compose version and covers both phones, so nothing outside the toolchain is added.
- **Mappers and ViewModels return a `UiText`** (`ui/text/UiText.kt`): which text, with which values. Composables turn it into words with `asString()`. So mappers need no Compose or platform context, tests compare texts as values, and a new phone language shows without reloading.
- **`:core` has no texts for users.** It returns kinds (`SyncRunResult.Kind`, `ExportOutcome.Failed.Reason`, `SaveResult`), and the UI has the words. The last sync run is stored as a kind too, so it changes language with the phone.
- **Technical details stay in English**, after a translated sentence that says what went wrong ("Sync failed. Details: …"). They come from Rust, the system or our own exceptions, and are for finding the cause.
- **Formats are texts as well:** the decimal and thousands separators, units, date order, and the names of days and months. A date or number can't be in another language than the sentence around it.
- **The phone picks the language.** Every language is also listed in `androidApp/src/main/res/xml/locales_config.xml` and in `CFBundleLocalizations` (`iosApp/project.yml`), so Android 13+ and iOS can offer it for this app alone. The app has no language setting of its own.
- **Texts that the system shows** can't come from Compose resources: iOS's Bluetooth question is in `project.yml` and `iosApp/iosApp/<language>.lproj/InfoPlist.strings`. Android writes its permission questions itself.
- **The build checks it** (`TranslationsTest` in `:architecture-tests`): no texts in shared UI code, every language complete with the same placeholders, nothing left in English except the names and units on a short list, and both apps listing every language. The "no Oura score names" rule reads the translation files too.

## Consequences
- A new text needs a key in both files, and an import of that key.
- Whole sentences are translated, never parts glued together, because word order differs. `joined()` is only for lists.
- There are no plural forms: a number stands after its noun ("Events synced: 1"), or is one that isn't 1 in practice ("6,900 steps"). A language that needs `<plurals>` needs `TranslationsTest` to check them first.
- Names: The One Ring is the same in both languages. SpO2 is "Blood oxygen" and "Oksygen i blodet". Our scores are translated: Recharge is "Restitusjon", Rest is "Hvile" and Motion is "Bevegelse".
- On Android, Compose only looks at the phone's first language. A phone set to nynorsk gets English, also with bokmål as its second language, unless bokmål is picked for this app. The iPhone's behaviour hasn't been checked.
- Tests read the English texts through `english()` (`commonTest/…/ui/text/English.kt`), so an assertion still says what a user reads.
- `"The One Ring key"` in `AndroidSecureScreen` stays in the code: it's the label by which the app recognises its own clipboard entry.
- The build rule covers shared UI code. `:core`, `:androidApp` and `iosMain` hold technical English messages, which it can't tell from texts for users, so reviews have to.
