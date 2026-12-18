package com.github.nanaki_93.offline

import androidx.compose.runtime.*
import com.github.nanaki_93.LocalProgress
import com.github.nanaki_93.storage.PersistenceStatus
import com.github.nanaki_93.components.widgets.*
import org.jetbrains.compose.web.dom.*
import kotlinx.browser.window
import com.varabyte.kobweb.silk.components.navigation.Link
import kotlinx.browser.document
import org.w3c.dom.events.Event

/** Activity state is runtime-only and starts conservatively until the owner is hydrated. */
@Composable
fun SessionActivity(active: Boolean) {
    SideEffect { window.asDynamic().hiragameSessionActive = active }
    DisposableEffect(Unit) { onDispose { window.asDynamic().hiragameSessionActive = false } }
    if (active) DisposableEffect(Unit) {
        // Preserve the live composition (including any draft). Never put answers into storage.
        var position: Double? = null
        var frame = 0
        val visibility: (Event) -> Unit = {
            window.cancelAnimationFrame(frame)
            if (document.asDynamic().hidden == true) position = window.scrollY
            else position?.let { y ->
                frame = window.requestAnimationFrame {
                    if (window.scrollY != y) window.scrollTo(0.0, y)
                    position = null
                }
            }
        }
        document.addEventListener("visibilitychange", visibility)
        window.addEventListener("pageshow", visibility)
        onDispose {
            window.cancelAnimationFrame(frame)
            document.removeEventListener("visibilitychange", visibility)
            window.removeEventListener("pageshow", visibility)
        }
    }
}

@Composable
private fun ObserveOffline(onChange: (String, String) -> Unit) {
    val update by rememberUpdatedState(onChange)
    DisposableEffect(Unit) {
        var unsubscribe: dynamic = null
        fun connect() {
            val api = window.asDynamic().hiragameOffline
            if (api != null && unsubscribe == null) unsubscribe = api.subscribe { value: String, access: String -> update(value, access) }
        }
        connect()
        val listener: (org.w3c.dom.events.Event) -> Unit = { connect() }
        window.addEventListener("hiragame-offline-ready", listener)
        onDispose { if (unsubscribe != null) unsubscribe(); window.removeEventListener("hiragame-offline-ready", listener) }
    }
}

@Composable
internal fun PlanOfflineNotice() {
    var availability by remember { mutableStateOf("unknown") }
    var online by remember { mutableStateOf(window.navigator.onLine) }
    ObserveOffline { _, access -> availability = access }
    DisposableEffect(Unit) {
        val connection: (Event) -> Unit = { online = window.navigator.onLine }
        window.addEventListener("online", connection)
        window.addEventListener("offline", connection)
        onDispose {
            window.removeEventListener("online", connection)
            window.removeEventListener("offline", connection)
        }
    }
    val notice = when {
        !online && availability == "ready" -> "Offline · Lessons downloaded on this device."
        !online -> "Offline · Some lessons may need a connection."
        availability == "repair" -> "Offline download needs attention."
        availability == "downloading" -> "Checking the offline download…"
        else -> return
    }
    Div(attrs = { classes("plan-offline"); attr("role", "status") }) {
        Span { Text(notice) }
        Link("/settings#offline") { Text("Offline settings") }
    }
}

@Composable
fun OfflineStatus(controls: Boolean = false) {
    val saved by LocalProgress.current.state.collectAsState()
    SideEffect {
        window.asDynamic().hiragameProgressSaved = (saved.status == PersistenceStatus.Saved || saved.status == PersistenceStatus.Fresh) && saved.rejectedUpdate == null
    }
    var status by remember { mutableStateOf("Offline caching is disabled in development, or is still initializing.") }
    ObserveOffline { value, _ -> status = value }
    P(attrs = { classes("local-save-status"); attr("role", "status") }) { Text(status) }
    if (controls) Section(attrs = { id("offline") }) {
        H2 { Text("Offline app assets") }
        P { Text("A first visit needs a connection. After a complete download, this release can use cached text and any bundled recordings. Installation depends on your browser; use its install or Add to Home Screen action. Device voices may still need a connection.") }
        P { Text("Updates wait until all Hiragame tabs are saved and idle. Cache removal is separate from resetting learner progress. Clearing downloads means you need a connection to reload.") }
        fun invoke(method: String) {
            val api = window.asDynamic().hiragameOffline
            if (api == null) status = "Offline controls are available only in the production distribution."
            else api[method]()
        }
        SecondaryButton("Download app for offline use / retry", onClick = { invoke("download") })
        SecondaryButton("Check for update", onClick = { invoke("check") })
        SecondaryButton("Apply downloaded update", onClick = { invoke("apply") })
        SecondaryButton("Remove downloaded app assets", onClick = { invoke("clear") })
    }
}
