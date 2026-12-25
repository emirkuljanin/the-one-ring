package emirkuljanin.one.ring.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.MotionDurationScale

/** iOS: "Reduce Motion" in the phone's settings, set by `MainViewController`. Android has it in Compose already. */
val LocalReduceMotion = staticCompositionLocalOf { false }

/** The phone asks for no animations. Then nothing may move that isn't needed to understand the screen. */
@Composable
internal fun prefersNoMotion(): Boolean =
    LocalReduceMotion.current || rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor == 0f
