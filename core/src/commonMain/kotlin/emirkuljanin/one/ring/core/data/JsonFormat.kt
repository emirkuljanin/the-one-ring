package emirkuljanin.one.ring.core.data

import kotlinx.serialization.json.Json

/**
 * The one `Json` instance used to decode every `ring-bridge` query (docs/data-model.md).
 * Upstream may add fields, so unknown keys are ignored, and DTO fields are all nullable.
 */
val JsonFormat: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    coerceInputValues = true
}
