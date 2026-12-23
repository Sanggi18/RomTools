package com.dandatools.core

import android.content.Context
import android.content.Intent
import com.dandatools.engine.LogLevel
import com.dandatools.engine.OpCancelledException
import com.dandatools.engine.OpContext
import com.dandatools.engine.RomEngine
import com.dandatools.root.RootClient
import com.dandatools.service.TaskService
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class TaskStatus { RUNNING, DONE, FAILED, CANCELLED }

data class LogEntry(val id: Long, val level: LogLevel, val text: String)

data class TaskState(val title: String, val status: TaskStatus, val percent: Int)

class TaskRunner(context: Context, private val settings: SettingsStore) {
    private val app = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val root = RootClient(app)
    private val local = RomEngine(File(app.applicationInfo.nativeLibraryDir), false)
    private val cancelled = AtomicBoolean(false)
    private val counter = AtomicLong()

    private val _state = MutableStateFlow<TaskState?>(null)
    val state: StateFlow<TaskState?> = _state.asStateFlow()
    private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
    val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()

    val isRunning: Boolean get() = _state.value?.status == TaskStatus.RUNNING

    fun requestRoot(): Boolean = root.request()

    private fun log(level: LogLevel, text: String) {
        _logs.update { (it + LogEntry(counter.incrementAndGet(), level, text)).takeLast(600) }
    }

    fun execute(op: String, params: Map<String, String>, share: File?, ctx: OpContext): List<String> =
        if (settings.settings.value.rootEnabled) root.execute(op, params, share, ctx) else local.execute(op, params, ctx)

    suspend fun query(op: String, params: Map<String, String>): List<String> = withContext(Dispatchers.IO) {
        execute(op, params, null, OpContext({ _, _ -> }))
    }

    fun start(title: String, op: String, params: Map<String, String>, share: File?, onDone: (List<String>) -> Unit = {}): Boolean =
        startBlock(title, onDone) { ctx -> execute(op, params, share, ctx) }

    @Synchronized
    fun startBlock(title: String, onDone: (List<String>) -> Unit = {}, block: (OpContext) -> List<String>): Boolean {
        if (isRunning) return false
        cancelled.set(false)
        _logs.value = emptyList()
        _state.value = TaskState(title, TaskStatus.RUNNING, 0)
        runCatching { app.startForegroundService(Intent(app, TaskService::class.java)) }
        scope.launch {
            val ctx = OpContext(
                onLog = ::log,
                onProgress = { percent -> _state.update { it?.copy(percent = percent) } },
                isCancelled = { cancelled.get() }
            )
            val status = try {
                val result = block(ctx)
                withContext(Dispatchers.Main) { onDone(result) }
                log(LogLevel.INFO, "Finished")
                TaskStatus.DONE
            } catch (e: OpCancelledException) {
                log(LogLevel.WARN, "Cancelled")
                TaskStatus.CANCELLED
            } catch (e: OutOfMemoryError) {
                log(LogLevel.ERROR, "Not enough memory")
                TaskStatus.FAILED
            } catch (e: Exception) {
                log(LogLevel.ERROR, e.message ?: e.javaClass.simpleName)
                TaskStatus.FAILED
            }
            _state.update { it?.copy(status = status, percent = if (status == TaskStatus.DONE) 100 else it.percent) }
        }
        return true
    }

    fun cancel() {
        cancelled.set(true)
    }

    fun dismiss() {
        if (!isRunning) _state.value = null
    }
}
