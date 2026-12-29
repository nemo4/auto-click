package io.github.nemo4.autoclick

import android.app.Application
import android.content.Context
import java.io.File

class App : Application() {
    val store by lazy { ScriptStore(File(filesDir, "scripts")) }
    val settings by lazy { Settings(this) }
    val updates by lazy { UpdateChecker(this) }
}

val Context.app: App get() = applicationContext as App
