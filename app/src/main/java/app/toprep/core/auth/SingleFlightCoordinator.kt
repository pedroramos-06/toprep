package app.toprep.core.auth

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal enum class SingleFlightOutcome {
    Success,
    Failure,
}

/**
 * Runs one operation at a time in [scope] and exposes its idle, in-progress, and failed states.
 *
 * Repeated calls while an operation is in progress are ignored. A [SingleFlightOutcome.Failure]
 * or any non-cancellation exception marks the operation failed; cancellation is rethrown so the
 * caller's structured concurrency is preserved.
 */
internal class SingleFlightCoordinator<S : Any>(
    private val scope: CoroutineScope,
    private val idle: S,
    private val inProgress: S,
    private val failed: S,
) {
    private val lock = Any()
    private val _state = MutableStateFlow(idle)
    val state: StateFlow<S> = _state.asStateFlow()

    fun run(action: suspend () -> SingleFlightOutcome) {
        synchronized(lock) {
            if (_state.value == inProgress) return
            _state.value = inProgress
        }
        scope.launch {
            try {
                _state.value =
                    when (action()) {
                        SingleFlightOutcome.Success -> idle
                        SingleFlightOutcome.Failure -> failed
                    }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                _state.value = failed
            }
        }
    }
}
