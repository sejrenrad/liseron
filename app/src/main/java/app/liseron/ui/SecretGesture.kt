package app.liseron.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.pointerInput

/**
 * Fires [onTrigger] only after the finger has stayed down for [durationMs], with no visual
 * feedback — longer than a regular long press so it never happens by accident.
 */
fun Modifier.secretLongPress(durationMs: Long, onTrigger: () -> Unit): Modifier = composed {
    val trigger by rememberUpdatedState(onTrigger)
    pointerInput(durationMs) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            val released = withTimeoutOrNull(durationMs) { waitForUpOrCancellation() }
            if (released == null) {
                trigger()
                waitForUpOrCancellation()
            }
        }
    }
}
