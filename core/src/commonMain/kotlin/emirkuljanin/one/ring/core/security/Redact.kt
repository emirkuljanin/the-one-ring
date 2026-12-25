package emirkuljanin.one.ring.core.security

/**
 * Redaction for anything that might reach a log, an error or a screenshot (secrets-and-privacy
 * skill → Logging). The auth key never appears; IDs and serials keep only a short tail.
 */
const val REDACTED_KEY = "<key>"

private const val ID_TAIL_CHARS = 5 // "AA:BB": the last 2 bytes of a MAC
private const val SERIAL_TAIL_CHARS = 4
private const val MAX_TEXT_CHARS = 200
private val WORD_WITH_A_DIGIT = Regex("[A-Za-z0-9_]*[0-9][A-Za-z0-9_]*")

/** The auth key, always fully hidden. */
fun redactKey(@Suppress("UNUSED_PARAMETER") keyHex: String?): String = REDACTED_KEY

/** A peripheral ID (MAC or UUID), keeping the last 2 bytes: "…AA:BB". */
fun redactId(id: String): String = if (id.length <= ID_TAIL_CHARS) "…" else "…" + id.takeLast(ID_TAIL_CHARS)

/** A ring serial, keeping the last 4 characters: "…1234". */
fun redactSerial(serial: String): String =
    if (serial.length <= SERIAL_TAIL_CHARS) "…" else "…" + serial.takeLast(SERIAL_TAIL_CHARS)

/**
 * A text that could say anything, such as an error from the ring: every word with a digit in it becomes "#".
 * That hides keys, serials, IDs, bytes and readings, and keeps the sentence.
 */
fun redactText(text: String): String = text.take(MAX_TEXT_CHARS).replace(WORD_WITH_A_DIGIT, "#")
