package app.ledger.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Ready<T>(val value: T) : Load<T>
    data class Failed(val message: String) : Load<Nothing>
}

/** A screen's data: loads once, reloads on pull-to-refresh, keeps old data while refreshing. */
class Resource<T>(private val scope: CoroutineScope, private val fetch: suspend () -> T) {
    var state by mutableStateOf<Load<T>>(Load.Loading)
        private set
    var refreshing by mutableStateOf(false)
        private set
    private var job: Job? = null

    val value: T? get() = (state as? Load.Ready<T>)?.value

    /** Set when a refresh failed but older data is still on screen. */
    var refreshError by mutableStateOf<String?>(null)

    fun reload() {
        job?.cancel()
        job = scope.launch {
            val hadData = state is Load.Ready
            if (hadData) refreshing = true else state = Load.Loading
            refreshError = null
            try {
                state = Load.Ready(fetch())
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                val message = error.message ?: "Something went wrong."
                if (hadData) refreshError = message else state = Load.Failed(message)
            } finally {
                refreshing = false
            }
        }
    }

    /** Replace the data locally after a successful edit, without a round trip. */
    fun update(transform: (T) -> T) {
        val current = value ?: return
        state = Load.Ready(transform(current))
    }
}

@Composable
fun <T> rememberResource(vararg keys: Any?, fetch: suspend () -> T): Resource<T> {
    val scope = rememberCoroutineScope()
    val resource = remember(*keys) { Resource(scope, fetch) }
    LaunchedEffect(resource) { resource.reload() }
    return resource
}

/** Short messages at the bottom of the screen, like the web app's toasts. */
class Messenger(val host: SnackbarHostState, private val scope: CoroutineScope) {
    fun show(text: String) {
        scope.launch {
            host.currentSnackbarData?.dismiss()
            host.showSnackbar(text, duration = SnackbarDuration.Short, withDismissAction = text.length > 60)
        }
    }

    /** Run [block], showing its error message if it fails. Returns true on success. */
    suspend fun attempt(block: suspend () -> Unit): Boolean = try {
        block(); true
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (error: Exception) {
        show(error.message ?: "Something went wrong."); false
    }
}

val LocalMessenger = staticCompositionLocalOf<Messenger> { error("No Messenger") }
