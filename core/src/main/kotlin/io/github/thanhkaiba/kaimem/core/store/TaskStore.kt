package io.github.thanhkaiba.kaimem.core.store

import io.github.thanhkaiba.kaimem.core.model.AppData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Keeps all app data in one JSON file and in memory.
 *
 * A personal to-do list is a few hundred small records, so one file read at start and rewritten
 * on change is enough. Writes go to a temporary file first and are then moved into place, so a
 * crash mid-write leaves the previous file intact.
 */
class TaskStore private constructor(private val file: File, initial: AppData) {
    private val mutex = Mutex()
    private val state = MutableStateFlow(initial)

    val data: StateFlow<AppData> = state

    /** Applies [transform] to the current data and saves the result before publishing it. */
    suspend fun update(transform: (AppData) -> AppData): AppData = mutex.withLock {
        val current = state.value
        val next = transform(current)
        if (next != current) {
            withContext(Dispatchers.IO) { write(file, next) }
            state.value = next
        }
        next
    }

    companion object {
        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        /**
         * Reads [file], or starts empty when it does not exist. A file that cannot be parsed is
         * kept beside the new one under a `.unreadable-` name instead of being overwritten.
         */
        fun open(file: File): TaskStore {
            val initial = if (file.exists()) {
                try {
                    json.decodeFromString(AppData.serializer(), file.readText())
                } catch (e: SerializationException) {
                    setAside(file)
                    AppData()
                } catch (e: IllegalArgumentException) {
                    setAside(file)
                    AppData()
                }
            } else {
                AppData()
            }
            return TaskStore(file, initial)
        }

        private fun setAside(file: File) {
            val copy = File(file.parentFile, "${file.name}.unreadable-${System.currentTimeMillis()}")
            if (!file.renameTo(copy)) throw IOException("Could not set aside unreadable data file ${file.path}")
        }

        private fun write(file: File, data: AppData) {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp")
            // Forced to disk before the rename, so a power cut cannot leave an empty file in its place.
            FileOutputStream(tmp).use { out ->
                out.write(json.encodeToString(AppData.serializer(), data).toByteArray())
                out.fd.sync()
            }
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        }
    }
}
