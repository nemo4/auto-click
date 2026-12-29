package com.nemo4.autoclick.ui

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nemo4.autoclick.Screen
import com.nemo4.autoclick.app
import com.nemo4.autoclick.data.Script
import com.nemo4.autoclick.service.ClickService
import java.io.IOException

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                Root()
            }
        }
    }

    @Composable
    private fun Root() {
        var consented by remember { mutableStateOf(app.settings.consented) }
        // "list", "test", "settings", "permission", "edit:<id>"
        var route by rememberSaveable { mutableStateOf("list") }
        val service by ClickService.connected.collectAsStateWithLifecycle()
        val scripts by app.store.scripts.collectAsStateWithLifecycle()

        if (!consented) {
            ConsentScreen(
                onAgree = {
                    app.settings.consented = true
                    consented = true
                    if (service == null) route = "permission"
                },
                onDecline = ::finish,
            )
            return
        }

        BackHandler(enabled = route != "list") { route = "list" }
        LaunchedEffect(service != null) {
            if (service != null && route == "permission") route = "list"
        }

        val openController: (Script) -> Unit = { script ->
            if (service == null) route = "permission" else openController(service!!, script)
        }

        when {
            route == "permission" -> PermissionScreen(onBack = { route = "list" })
            route == "test" -> TouchTestScreen(
                targets = { service?.overlay?.targetPixels().orEmpty() },
                onBack = { route = "list" },
            )
            route == "settings" -> SettingsScreen(app.settings, onBack = { route = "list" })
            route.startsWith("edit:") -> {
                val script = scripts.find { it.id == route.removePrefix("edit:") }
                if (script == null) {
                    LaunchedEffect(Unit) { route = "list" }
                } else {
                    EditScreen(
                        script = script,
                        onChange = { saving { app.store.save(it) } },
                        onOpenController = { openController(script) },
                        onBack = { route = "list" },
                    )
                }
            }
            else -> ScriptListScreen(
                scripts = scripts,
                unreadableCount = app.store.unreadableFiles.size,
                serviceOn = service != null,
                onCreate = {
                    saving { route = "edit:" + app.store.create(Screen.of(this).orientation).id }
                },
                onEdit = { route = "edit:" + it.id },
                onDuplicate = { saving { app.store.duplicate(it.id) } },
                onDelete = { app.store.delete(it.id) },
                onOpenController = openController,
                onPermission = { route = "permission" },
                onTest = { route = "test" },
                onSettings = { route = "settings" },
            )
        }
    }

    private fun openController(service: ClickService, script: Script) {
        val target = script.targetPackage
        val launch = target?.let(packageManager::getLaunchIntentForPackage)
        if (target != null && launch == null) {
            toast("대상 앱을 찾을 수 없습니다. 편집 화면에서 다시 골라 주세요")
            return
        }
        service.overlay?.show(script) ?: return
        if (launch != null) {
            startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } else {
            toast("컨트롤러를 띄웠습니다. 누를 앱으로 이동하세요")
        }
    }

    private inline fun saving(block: () -> Unit) = try {
        block()
    } catch (_: IOException) {
        toast("저장하지 못했습니다. 저장 공간을 확인하세요")
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
}
