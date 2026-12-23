package com.dandatools.ui.framework

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dandatools.framework.ClassRef
import com.dandatools.framework.DexProject
import com.dandatools.framework.PackageTree
import com.dandatools.framework.SearchHit
import com.dandatools.framework.SearchQuery
import com.dandatools.framework.SessionStore
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DexSession(val dex: DexProject, private val store: SessionStore) {
    var expanded by mutableStateOf(emptySet<String>())
    var tab by mutableIntStateOf(0)
    var query by mutableStateOf(SearchQuery(""))
    var hits by mutableStateOf<List<SearchHit>>(emptyList())
    var searching by mutableStateOf(false)
    var progress by mutableIntStateOf(0)
    var error by mutableStateOf<String?>(null)
    var edits by mutableIntStateOf(0)
        private set
    var dirty by mutableStateOf(false)
        private set
    var history by mutableStateOf(store.history().filter(dex::contains))
        private set
    var collapsed by mutableStateOf(emptySet<String>())
        private set
    val explorerList = LazyListState()
    val resultList = LazyListState()
    val tree = PackageTree(dex.classes())
    private var job: Job? = null

    fun restore(): Int {
        val saved = store.load()
        val skipped = dex.restore(saved)
        edits = dex.editCount
        return skipped
    }

    fun edited() {
        edits = dex.editCount
        dirty = true
    }

    fun saveEdits() = store.save(dex.snapshot())

    fun saved() {
        edits = dex.editCount
        dirty = false
    }

    fun opened(ref: ClassRef) {
        history = (listOf(ref) + (history - ref)).take(100)
    }

    fun saveHistory() = store.saveHistory(history)

    fun toggleResult(path: String) {
        collapsed = if (path in collapsed) collapsed - path else collapsed + path
    }

    fun toggle(path: String) {
        expanded = if (path in expanded) expanded - path else expanded + path
    }

    fun search(scope: CoroutineScope, value: SearchQuery) {
        query = value
        job?.cancel()
        hits = emptyList()
        collapsed = emptySet()
        error = null
        searching = true
        progress = 0
        job = scope.launch(Dispatchers.Default) {
            val found = ConcurrentLinkedQueue<SearchHit>()
            val publisher = launch {
                while (true) {
                    delay(250)
                    val snapshot = found.sortedWith(ORDER)
                    withContext(Dispatchers.Main) { hits = snapshot }
                }
            }
            try {
                val current = coroutineContext
                dex.search(value, { found.add(it) }, { current.isActive }, { progress = it })
            } catch (e: IllegalArgumentException) {
                withContext(Dispatchers.Main) { error = e.message }
            } finally {
                publisher.cancel()
                if (coroutineContext.isActive) {
                    val sorted = found.sortedWith(ORDER)
                    withContext(Dispatchers.Main) {
                        hits = sorted
                        searching = false
                    }
                }
            }
        }
    }

    fun stop() {
        job?.cancel()
        searching = false
    }

    private companion object {
        val ORDER = compareBy<SearchHit>({ it.ref.type }, { it.ref.dex }, { it.line })
    }
}
