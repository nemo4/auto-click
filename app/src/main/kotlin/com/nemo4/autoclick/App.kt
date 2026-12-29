package com.nemo4.autoclick

import android.app.Application
import android.content.Context
import com.nemo4.autoclick.data.ScriptStore
import java.io.File

class App : Application() {
    val store by lazy { ScriptStore(File(filesDir, "scripts")) }
    val settings by lazy { Settings(this) }
}

val Context.app: App get() = applicationContext as App
