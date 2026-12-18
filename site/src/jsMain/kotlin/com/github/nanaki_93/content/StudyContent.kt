package com.github.nanaki_93.content

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json

/** One in-flight read per app lifetime. Navigation cancels a waiter, never another page's read. */
internal class StudyContent(
    private val scope: CoroutineScope,
    private val read: suspend () -> CatalogLoad,
) {
    private var pending: Deferred<Result<CatalogLoad>>? = null

    suspend fun load(): CatalogLoad {
        val task = pending ?: scope.async {
            try {
                Result.success(read())
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                Result.failure(error)
            }
        }.also { pending = it }
        val result = task.await()
        if (result.getOrNull() !is CatalogLoad.Ready && pending === task) pending = null
        return result.getOrThrow()
    }
}

/** Production sends the same reviewed files as a single response. Validate before publishing. */
internal suspend fun loadStudyPack(transport: ContentHttpTransport): CatalogLoad {
    val path = "study-pack.json"
    return withTimeoutOrNull(30_000L) {
        val documents = try {
            val response = transport.get("/hiragame/$path")
            if (!response.ok) throw ContentHttpException(response.status)
            Json.decodeFromString<Map<String, String>>(response.body)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            throw BundledContentException(path, "could not open the study pack", error)
        }
        BundledContentLoader(object : ContentTextSource {
            override suspend fun readText(relativePath: String) =
                documents[relativePath] ?: throw BundledContentException(relativePath, "missing from study pack")
        }).load()
    } ?: throw BundledContentException(path, "study pack timed out after 30 seconds")
}
