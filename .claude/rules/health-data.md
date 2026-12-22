---
paths:
  - "core/src/**/{dto,domain,demo}/**/*.kt"
  - "core/src/**/data/Summary*.kt"
  - "composeApp/src/**/PreviewData.kt"
  - "core-testing/src/**/*.kt"
---
# Health data and scores

Follow the `health-data-and-scoring` skill:
- Fixtures and demo data are synthetic. Never real nights, serials or keys.
- A new JSON field goes into `docs/data-model.md`, and a new metric or score into `docs/scores.md`.
- Never use Oura's score names.
