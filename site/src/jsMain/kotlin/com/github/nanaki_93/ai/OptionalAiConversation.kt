package com.github.nanaki_93.ai

import androidx.compose.runtime.*
import com.github.nanaki_93.audio.AudioSource
import com.github.nanaki_93.audio.browserAudio
import com.github.nanaki_93.audio.browserAudioOwner
import com.github.nanaki_93.content.Lesson
import com.github.nanaki_93.components.widgets.*
import kotlinx.coroutines.*
import org.jetbrains.compose.web.attributes.InputType
import org.jetbrains.compose.web.dom.*

private enum class AiBackendMode { PHONE_CLOUD, LOCAL_OLLAMA }

@Composable
fun OptionalAiConversation(lesson: Lesson) {
    val scope = rememberCoroutineScope()
    var enabled by remember(lesson.id) { mutableStateOf(false) }
    var backendMode by remember { mutableStateOf(AiBackendMode.PHONE_CLOUD) }
    var vendor by remember { mutableStateOf(CloudAiVendor.GEMINI) }
    var cloudModel by remember { mutableStateOf(CloudAiVendor.GEMINI.defaultModel) }
    var apiKey by remember { mutableStateOf("") }
    var endpoint by remember { mutableStateOf("http://127.0.0.1:11434") }
    var model by remember { mutableStateOf("") }
    var draft by remember { mutableStateOf("") }
    var history by remember { mutableStateOf(emptyList<ConversationTurn>()) }
    var suggestion by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var generation by remember { mutableStateOf(0) }
    var job by remember { mutableStateOf<Job?>(null) }
    val aiVoiceIdentity = remember(lesson.id) { Any() }

    fun cancel() { generation++; job?.cancel(); busy = false }
    DisposableEffect(lesson.id) {
        onDispose {
            cancel()
            if (browserAudioOwner === aiVoiceIdentity) {
                browserAudio.stop()
                browserAudio.changed = {}
                browserAudioOwner = null
            }
        }
    }
    Section {
        H3 { Text("Optional AI role-play") }
        P { Text("Authored conversation is the default. AI role-play is experimental: replies and suggestions can be wrong and never change lesson grades.") }
        SecondaryButton(if (enabled) "Disable AI and discard conversation" else "Opt in to AI role-play for this activity", onClick = {
            cancel(); enabled = !enabled; history = emptyList(); suggestion = ""; draft = ""
        })
        if (enabled) {
            Div(attrs = { classes("shadow-playlist-controls") }) {
                SecondaryButton(
                    "Phone / Cloud API (your key)${if (backendMode == AiBackendMode.PHONE_CLOUD) " ✓" else ""}",
                    onClick = { cancel(); backendMode = AiBackendMode.PHONE_CLOUD; status = "" },
                )
                SecondaryButton(
                    "Local Ollama (desktop)${if (backendMode == AiBackendMode.LOCAL_OLLAMA) " ✓" else ""}",
                    onClick = { cancel(); backendMode = AiBackendMode.LOCAL_OLLAMA; status = "" },
                )
            }
            if (backendMode == AiBackendMode.PHONE_CLOUD) {
                P { Text("Use your own Gemini or OpenAI API key directly from your phone. Your key stays in memory for this session only and is never saved or exported. Prompts include this lesson and your reply; avoid confidential data.") }
                Div(attrs = { classes("shadow-playlist-controls") }) {
                    for (option in CloudAiVendor.entries) {
                        SecondaryButton(
                            "${option.label}${if (vendor == option) " ✓" else ""}",
                            onClick = {
                                cancel()
                                vendor = option
                                cloudModel = option.defaultModel
                                history = emptyList()
                            },
                        )
                    }
                }
                Label(attrs = { attr("for", "cloud-model-name") }) { Text("Model") }
                Input(InputType.Text, attrs = {
                    id("cloud-model-name")
                    value(cloudModel)
                    onInput { cancel(); cloudModel = it.value }
                })
                Label(attrs = { attr("for", "cloud-api-key") }) { Text("${vendor.label} key (session-only)") }
                Input(InputType.Password, attrs = {
                    id("cloud-api-key")
                    attr("autocomplete", "off")
                    value(apiKey)
                    onInput { apiKey = it.value }
                })
            } else {
                P { Text("Use a downloaded local Ollama model with cloud features disabled. Nothing downloads automatically. Prompts contain this lesson and your response; avoid confidential information.") }
                Label(attrs = { attr("for", "local-model-endpoint") }) { Text("Loopback endpoint") }
                Input(InputType.Text, attrs = { id("local-model-endpoint"); value(endpoint); onInput { cancel(); endpoint = it.value; history = emptyList() } })
                Label(attrs = { attr("for", "local-model-name") }) { Text("Installed model name") }
                Input(InputType.Text, attrs = { id("local-model-name"); value(model); onInput { cancel(); model = it.value; history = emptyList() } })
                SecondaryButton("Check installed local models", enabled = !busy, onClick = {
                    val token = ++generation; busy = true
                    job = scope.launch {
                        try {
                            val models = installedModels(endpoint, BrowserModelTransport)
                            if (token == generation) status = if (models.isEmpty()) "No downloaded local models were found." else models.joinToString { "${it.name} (${it.bytes / 1_000_000} MB)" }
                        } catch (e: CancellationException) { if (e !is TimeoutCancellationException) throw e; if (token == generation) status = "Model check timed out. Guided practice remains available." }
                        catch (_: Exception) { if (token == generation) status = "Cannot connect. Check Ollama/CORS or use the optional loopback helper described in README. Guided practice remains available." }
                        finally { if (token == generation) busy = false }
                    }
                })
            }
            history.forEach { turn ->
                P(attrs = { attr("lang", "ja") }) { Text("You: ${turn.learner}") }
                Div(attrs = { classes("review-audio-bar") }) {
                    P(attrs = { attr("lang", "ja") }) { Text("AI partner (unreviewed): ${turn.reply}") }
                    Button(attrs = {
                        attr("type", "button")
                        classes("hear-btn")
                        attr("aria-label", "Hear AI reply")
                        onClick {
                            browserAudio.stop()
                            browserAudioOwner = aiVoiceIdentity
                            browserAudio.play(AudioSource.Synthetic(turn.reply))
                        }
                    }) { Text("▶ Hear reply") }
                }
            }
            if (suggestion.isNotBlank()) P { Text("Uncertain AI suggestion: $suggestion") }
            val readyToSend = when (backendMode) {
                AiBackendMode.PHONE_CLOUD -> !busy && draft.isNotBlank() && apiKey.isNotBlank() && runCatching { validateCloudModelName(cloudModel) }.isSuccess
                AiBackendMode.LOCAL_OLLAMA -> !busy && draft.isNotBlank() && localModelName(model)
            }
            if (history.size < 6) {
                Label(attrs = { attr("for", "ai-response") }) { Text("Your response for this situation") }
                JapaneseResponseArea(draft, { draft = it }, "ai-response")
                PrimaryButton("Send to AI partner", enabled = readyToSend, onClick = {
                    val token = ++generation; val input = draft; val prior = history; busy = true
                    job = scope.launch {
                        try {
                            val result = when (backendMode) {
                                AiBackendMode.PHONE_CLOUD -> CloudAiConversationProvider(vendor, cloudModel, apiKey, BrowserCloudModelTransport).reply(lesson, prior, input)
                                AiBackendMode.LOCAL_OLLAMA -> OllamaConversationProvider(endpoint, model, BrowserModelTransport).reply(lesson, prior, input)
                            }
                            if (token == generation) { history = prior + ConversationTurn(input, result.reply); suggestion = result.suggestion; draft = ""; status = "Unreviewed reply received. Compare with authored examples." }
                        } catch (e: CancellationException) { if (e !is TimeoutCancellationException) throw e; if (token == generation) status = "Reply timed out. Continue the authored conversation." }
                        catch (_: Exception) { if (token == generation) status = "The AI model failed or returned an invalid reply. Check your settings/key or continue the authored conversation." }
                        finally { if (token == generation) busy = false }
                    }
                })
            } else P { Text("Six-turn limit reached. Restart or return to the authored activity.") }
            if (busy) SecondaryButton("Cancel model request", onClick = { cancel(); status = "Request cancelled." })
            SecondaryButton("Restart conversation", onClick = { cancel(); history = emptyList(); suggestion = ""; draft = "" })
            P(attrs = { attr("role", "status") }) { Text(if (busy) "Waiting for reply…" else status) }
            P { Text("This conversation, key, and model selection are session-local and excluded from saves and backups.") }
        }
    }
}
