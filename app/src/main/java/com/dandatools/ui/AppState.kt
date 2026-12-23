package com.dandatools.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dandatools.core.SettingsStore
import com.dandatools.core.TaskRunner
import com.dandatools.data.Project
import com.dandatools.data.ProjectRepository
import com.dandatools.framework.ClassRef
import com.dandatools.framework.SearchHit
import com.dandatools.framework.SearchQuery
import com.dandatools.ui.framework.DexSession
import com.dandatools.ui.home.FolderSizes

sealed interface Screen {
    data object Main : Screen
    data object Settings : Screen
    data object Credits : Screen
    data object Tools : Screen
    data object RepackImage : Screen
    data object RepackSuper : Screen
    data object Dex : Screen
    data class ClassEditor(val ref: ClassRef, val hit: SearchHit? = null, val query: SearchQuery? = null) : Screen
}

class AppState(val settings: SettingsStore, val projects: ProjectRepository, val runner: TaskRunner) {
    val stack = mutableStateListOf<Screen>(Screen.Main)
    var tab by mutableIntStateOf(0)
    var hasAccess by mutableStateOf(false)
    var project by mutableStateOf<Project?>(null)
        private set
    var dex by mutableStateOf<DexSession?>(null)
        private set

    val rootMode: Boolean get() = settings.settings.value.rootEnabled

    fun open(screen: Screen) {
        if (stack.last() != screen) stack.add(screen)
    }

    fun back() {
        if (stack.size > 1) stack.removeAt(stack.size - 1)
    }

    val folderSizes = mutableStateMapOf<String, FolderSizes>()

    fun refresh() {
        hasAccess = projects.hasAccess()
        if (!hasAccess) return
        projects.refresh()
        val list = projects.projects.value
        val saved = project?.name ?: settings.settings.value.project
        project = list.firstOrNull { it.name == saved } ?: list.firstOrNull()
    }

    fun select(value: Project?) {
        project = value
        settings.setProject(value?.name)
    }

    fun params(target: Project, vararg values: Pair<String, String>): Map<String, String> =
        mapOf("work" to projects.workDir(target.name, rootMode).path, "config" to target.config.path, "temp" to projects.tempDir(rootMode).path) + values

    fun run(title: String, op: String, vararg values: Pair<String, String>, onDone: (List<String>) -> Unit = {}): Boolean {
        val target = project ?: return false
        target.ensure()
        return runner.start(title, op, params(target, *values), target.dir, onDone)
    }

    suspend fun query(op: String, vararg values: Pair<String, String>): List<String> =
        project?.let { runner.query(op, params(it.ensure(), *values)) }.orEmpty()

    fun openDex(session: DexSession) {
        dex = session
        open(Screen.Dex)
    }

    fun closeDex() {
        dex = null
        while (stack.last() is Screen.Dex || stack.last() is Screen.ClassEditor) back()
    }
}
