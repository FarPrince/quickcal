package dev.quickcal

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.m3e.M3ETheme
import dev.m3e.PageStack
import dev.quickcal.ui.AddScreen
import dev.quickcal.ui.EditScreen
import dev.quickcal.ui.HomeScreen
import dev.quickcal.ui.LocalExplain
import dev.quickcal.ui.PlaceScreen
import dev.quickcal.ui.SettingsScreen
import dev.quickcal.ui.ShortcutScreen
import dev.quickcal.ui.TravelScreen
import kotlinx.coroutines.launch

sealed interface Page {
    data object Home : Page
    data class Add(val preset: String) : Page
    data class Travel(val preset: String) : Page
    /** [preset] is null for a new one. */
    data class Edit(val preset: String?) : Page
    data object Settings : Page
    /** [id] is null for a new one. */
    data class Place(val id: String?) : Page
    /** [id] is null for a new one. */
    data class Shortcut(val id: String?) : Page
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { M3ETheme { App() } }
    }
}

private val PERMISSIONS = arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)

@Composable
fun App(vm: AppViewModel = viewModel()) {
    var stack by remember { mutableStateOf(listOf<Page>(Page.Home)) }
    val open = { p: Page -> if (stack.last() != p) stack = stack + p }
    val back = { if (stack.size > 1) stack = stack.dropLast(1) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { vm.refresh() }
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose {}
    }
    LaunchedEffect(Unit) {
        vm.refresh()
        if (!vm.allowed) ask.launch(PERMISSIONS)
    }

    LaunchedEffect(Unit) {
        Launch.pending.collect { id ->
            if (id == null) return@collect
            Launch.pending.value = null
            val shortcut = vm.data.shortcuts.firstOrNull { it.id == id }
            val preset = shortcut?.let { vm.preset(it.preset) }
            if (preset == null) {
                vm.say("That shortcut is no longer in Quickcal.")
                return@collect
            }
            val travel = preset.kind == Kind.TRAVEL
            // A trip with an address missing can't be added blind; its page asks for it.
            val unready = travel && listOf(preset.from, preset.to).any { vm.place(it)?.address.isNullOrBlank() }
            if (shortcut.tap == Tap.ADD && !unready) vm.quickAdd(preset)
            else stack = listOf(Page.Home, if (travel) Page.Travel(preset.id) else Page.Add(preset.id))
        }
    }

    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        vm.notices.collect { n ->
            // The newest message replaces the last; waiting in line would offer to undo the wrong thing late.
            snackbar.currentSnackbarData?.dismiss()
            launch {
                val r = snackbar.showSnackbar(n.text, n.button, duration = if (n.button != null) SnackbarDuration.Long else SnackbarDuration.Short)
                if (r == SnackbarResult.ActionPerformed) n.action()
            }
        }
    }

    CompositionLocalProvider(LocalExplain provides !vm.data.hideExplanations) { Box(Modifier.fillMaxSize()) {
        PageStack(stack, pop = back, Modifier.fillMaxSize()) { page ->
            when (page) {
                Page.Home -> HomeScreen(vm, open, askPermission = { ask.launch(PERMISSIONS) })
                is Page.Add -> AddScreen(vm, page.preset, open, back)
                is Page.Travel -> TravelScreen(vm, page.preset, open, back)
                is Page.Edit -> EditScreen(vm, page.preset, back)
                Page.Settings -> SettingsScreen(vm, open, back)
                is Page.Place -> PlaceScreen(vm, page.id, back)
                is Page.Shortcut -> ShortcutScreen(vm, page.id, back)
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding().padding(bottom = 80.dp))
    } }
}
