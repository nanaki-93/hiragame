package com.github.nanaki_93.pages

import androidx.compose.runtime.Composable
import com.github.nanaki_93.LocalProgress
import com.varabyte.kobweb.core.Page
import org.jetbrains.compose.web.dom.*

@Page("/settings")
@Composable
fun SettingsPage() {
    Main(attrs = { classes("learning-page", "settings-page") }) {
        Span(attrs = { classes("eyebrow") }) { Text("MAKE YOURSELF COMFORTABLE") }
        H1 { Text("Your study space.") }
        P { Text("Adjust your reading support, appearance, and backups.") }
        P { Text("Progress stays in this browser. Studying on your phone won’t update your Mac. Export a backup here and import it on your other device.") }
        SavePreferencesSection(LocalProgress.current)
        com.github.nanaki_93.components.widgets.PersonalGlossary(LocalProgress.current)
        com.github.nanaki_93.offline.OfflineStatus(controls = true)
        com.github.nanaki_93.components.widgets.StudyCompanionSettings()
    }
}
