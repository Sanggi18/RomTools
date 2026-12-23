package com.dandatools.engine

enum class LogLevel { INFO, WARN, ERROR }

class OpCancelledException : RuntimeException("Cancelled")

class OpContext(
    private val onLog: (LogLevel, String) -> Unit,
    private val onProgress: (Int) -> Unit = {},
    private val isCancelled: () -> Boolean = { false }
) {
    private var lastPercent = -1

    fun info(message: String) = onLog(LogLevel.INFO, message)
    fun warn(message: String) = onLog(LogLevel.WARN, message)
    fun error(message: String) = onLog(LogLevel.ERROR, message)

    fun check() {
        if (isCancelled()) throw OpCancelledException()
    }

    @Synchronized
    fun progress(done: Long, total: Long) {
        val percent = if (total <= 0L) 0 else (done * 100L / total).toInt().coerceIn(0, 100)
        if (percent != lastPercent) {
            lastPercent = percent
            onProgress(percent)
        }
    }
}
