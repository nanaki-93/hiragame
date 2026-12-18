package com.github.nanaki_93

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.github.nanaki_93.content.BrowserContentTextSource
import com.github.nanaki_93.content.BrowserFetchTransport
import com.github.nanaki_93.content.BundledContentLoader
import com.github.nanaki_93.content.StudyContent
import com.github.nanaki_93.pages.LessonBrowser
import com.github.nanaki_93.pages.LocalLessonBrowser
import com.github.nanaki_93.content.loadStudyPack
import androidx.compose.runtime.staticCompositionLocalOf
import com.varabyte.kobweb.compose.ui.Modifier
import com.varabyte.kobweb.compose.ui.modifiers.fillMaxHeight
import com.varabyte.kobweb.core.App
import com.varabyte.kobweb.silk.SilkApp
import com.varabyte.kobweb.silk.components.layout.Surface
import com.varabyte.kobweb.silk.init.InitSilk
import com.varabyte.kobweb.silk.init.InitSilkContext
import com.varabyte.kobweb.silk.init.registerStyleBase
import com.varabyte.kobweb.silk.theme.colors.ColorMode
import com.varabyte.kobweb.silk.theme.colors.systemPreference
import com.github.nanaki_93.progress.SavedColorMode
import com.github.nanaki_93.storage.BrowserProgressStore
import com.github.nanaki_93.storage.LocalProgressOwner
import com.github.nanaki_93.storage.readLegacyColorMode

/** SilkApp runs the InitSilk hook before composing its content. Transfer its single startup
 * read to that content, where the same owner is provided to every page and disposed with the app.
 */
private var initializingOwner: LocalProgressOwner? = null

internal val LocalStudyContent = staticCompositionLocalOf<StudyContent> {
    error("Study content must be provided by AppEntry")
}

val LocalProgress = staticCompositionLocalOf<LocalProgressOwner> {
    error("Progress owner must be provided by AppEntry")
}

private fun createProgressOwner() = LocalProgressOwner(BrowserProgressStore(), ::readLegacyColorMode)

internal fun initialSilkMode(
    owner: LocalProgressOwner,
    systemMode: () -> ColorMode = { ColorMode.systemPreference },
): ColorMode = when (owner.state.value.snapshot.preferences.colorMode) {
    SavedColorMode.LIGHT -> ColorMode.LIGHT
    SavedColorMode.DARK -> ColorMode.DARK
    SavedColorMode.SYSTEM -> try { systemMode() } catch (_: Throwable) { ColorMode.LIGHT }
}

@InitSilk
fun initColorMode(ctx: InitSilkContext) {
    initializingOwner?.dispose()
    val owner = createProgressOwner()
    initializingOwner = owner
    ctx.config.initialColorMode = initialSilkMode(owner)
}

@InitSilk
fun initStyles(ctx: InitSilkContext) {
    ctx.stylesheet.apply {
        registerStyleBase("html, body") { Modifier.fillMaxHeight() }
    }
}

@App
@Composable
fun AppEntry(content: @Composable () -> Unit) {
    SilkApp {
        // Read the owner after InitSilk; otherwise initColorMode disposes the one we provide.
        val owner = remember { initializingOwner ?: createProgressOwner().also { initializingOwner = it } }
        DisposableEffect(owner) {
            onDispose {
                if (initializingOwner === owner) initializingOwner = null
                owner.dispose()
            }
        }
        val scope = rememberCoroutineScope()
        val study = remember(scope) {
            StudyContent(scope) {
                if (kotlinx.browser.document.querySelector("meta[name=hiragame-pack]") != null) {
                    loadStudyPack(BrowserFetchTransport)
                } else {
                    // Development serves the original JSON files for live content editing.
                    BundledContentLoader(BrowserContentTextSource()).load()
                }
            }
        }
        val browser = remember { LessonBrowser() }
        CompositionLocalProvider(
            LocalProgress provides owner, LocalStudyContent provides study, LocalLessonBrowser provides browser,
        ) {
            val mode = ColorMode.current
            SideEffect {
                kotlinx.browser.document.documentElement?.setAttribute("data-theme", if (mode == ColorMode.DARK) "dark" else "light")
                kotlinx.browser.document.querySelector("meta[name='theme-color']")
                    ?.setAttribute("content", if (mode == ColorMode.DARK) "#171f22" else "#f7f5ef")
            }
            Surface(Modifier.fillMaxHeight()) {
                content()
            }
        }
    }
}
