package com.supernova.launcher

import android.os.Build
import android.os.Bundle
import androidx.test.runner.AndroidJUnitRunner
import com.supernova.launcher.data.LauncherItem
import com.supernova.launcher.data.ItemType
import kotlinx.coroutines.runBlocking

class LauncherTestRunner : AndroidJUnitRunner() {
    private var disposable = false

    override fun onCreate(arguments: Bundle) {
        disposable = arguments.getString("supernovaDisposable") == "true"
        super.onCreate(arguments)
    }

    override fun onStart() {
        if (disposable) {
            check(Build.HARDWARE in setOf("ranchu", "goldfish")) { "The launcher fixture requires an emulator" }
            val graph = targetContext.appGraph
            runBlocking {
                graph.preferences.markOnboardingComplete()
                graph.repository.seedDefaultLayout(listOf(
                    LauncherItem(
                        id = "fixture-settings",
                        itemType = ItemType.APP,
                        label = "Supernova Settings",
                        packageName = targetContext.packageName,
                        className = "com.supernova.launcher.SettingsLauncherAlias"
                    )
                ))
            }
        }
        super.onStart()
    }
}
