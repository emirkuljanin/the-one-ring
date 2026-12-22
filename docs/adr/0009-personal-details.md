# 0009. The user's details stay in settings and go to Rust with each query

- Status: Accepted
- Date: 2026-12-22

## Context
Calories depend on weight, age and sex. Upstream's `build_summary` reads them from a `profile.json` next to the database, and assumes a 30-year-old man of 75 kg when there is none. Until now the app never wrote that file.

## Decision
- **The app owns the details.** `UserDetailsStore` (`core/settings`, a DataStore file) holds weight, birth year and sex. A birth year doesn't go out of date the way an age does.
- **Each `summary_json` call says who it is for** (`person`, or null). The bridge writes or removes `profile.json` just before the query, so the file is only a hand-over to upstream and Kotlin never touches it.
- **The answer says who was used.** Upstream returns its `profile`. The app only calls the calories the user's when that matches what it asked for.
- **We ask only for what is used.** Upstream also knows height and ring size, but nothing we show depends on them.
- **Nothing goes to the ring.** Writing a profile to the ring is a tier 2 command and isn't part of this.

## Consequences
- A query now also writes a small local file. One summary loads at a time, so two can't mix.
- `profile.json` holds personal data in the app's private folder, like `ring.db`. The data export copies only the database, so it isn't included.
- The current weight counts for every day, past ones too: upstream takes a single person.
- Both classes print redacted, so the details can't reach a log.
