package com.github.nanaki_93.components.widgets

import androidx.compose.runtime.*
import com.github.nanaki_93.storage.CompanionSite
import com.github.nanaki_93.storage.companionOrigin
import org.jetbrains.compose.web.attributes.InputType
import org.jetbrains.compose.web.dom.*
import org.w3c.dom.HTMLElement

@Composable
internal fun StudyCompanionLink(site: String? = remember { CompanionSite().read() }) {
    if (site == null) return
    A(href = site, attrs = {
        classes("text-link")
        attr("rel", "noopener noreferrer")
        attr("target", "_blank")
        attr("referrerpolicy", "no-referrer")
    }) { Text("Open Kontrol Learning ↗") }
    P(attrs = { classes("muted") }) { Text(site.removePrefix("https://").trimEnd('/')) }
}

@Composable
internal fun StudyCompanionSettings() {
    val store = remember { CompanionSite() }
    var saved by remember { mutableStateOf(store.read()) }
    var draft by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    TagElement<HTMLElement>("details", applyAttrs = { classes("companion-settings") }) {
        TagElement<HTMLElement>("summary", applyAttrs = {}) { Text("Kontrol Learning shortcut") }
        P { Text("Use only the site you verified in Firebase. The shortcut stays in this browser. Each app keeps its own progress.") }
        if (saved == null) {
            Label(attrs = { attr("for", "companion-url") }) { Text("Kontrol site address") }
            Input(type = InputType.Url, attrs = {
                id("companion-url")
                attr("placeholder", "https://your-site.web.app")
                attr("autocomplete", "off")
                attr("autocapitalize", "none")
                attr("spellcheck", "false")
                attr("maxlength", "100")
                value(draft)
                onInput { draft = it.value }
            })
            SecondaryButton("Save shortcut", onClick = {
                val origin = companionOrigin(draft)
                message = when {
                    origin == null -> "Enter the HTTPS address of your separate .web.app site, without a path, query or sign-in details."
                    !store.save(origin) -> "Couldn’t save this link. Check browser storage permissions."
                    else -> {
                        saved = origin
                        draft = ""
                        "Shortcut added to your study desk."
                    }
                }
            })
        } else {
            StudyCompanionLink(saved)
            SecondaryButton("Remove shortcut", onClick = {
                message = if (store.save(null)) {
                    saved = null
                    "Shortcut removed."
                } else "Couldn’t remove the shortcut. Check browser storage permissions."
            })
        }
        if (message.isNotEmpty()) P(attrs = { attr("role", "status") }) { Text(message) }
    }
}
