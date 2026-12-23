package com.dandatools

import android.app.Application
import com.dandatools.core.SettingsStore
import com.dandatools.core.TaskRunner
import com.dandatools.data.ProjectRepository
import com.dandatools.ui.AppState
import java.io.File

class RomToolsApp : Application() {
    lateinit var settings: SettingsStore
        private set
    lateinit var projects: ProjectRepository
        private set
    lateinit var runner: TaskRunner
        private set
    lateinit var state: AppState
        private set

    override fun onCreate() {
        super.onCreate()
        settings = SettingsStore(this)
        projects = ProjectRepository(filesDir)
        runner = TaskRunner(this, settings)
        state = AppState(settings, projects, runner)
        File(filesDir, "temp").deleteRecursively()
        File(cacheDir, "ipc").deleteRecursively()
        File(cacheDir, "jar").deleteRecursively()
    }
}
