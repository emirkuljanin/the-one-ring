package emirkuljanin.one.ring.ui.components

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.error_read_data
import emirkuljanin.one.ring.ui.text.UiText
import emirkuljanin.one.ring.ui.text.uiText

// The core's own messages are technical and only in English: they are shown as a detail after a sentence of ours.

/** For screens that couldn't read what they show. */
internal fun RingError.whileReading(): UiText = uiText(Res.string.error_read_data, message.orEmpty())
