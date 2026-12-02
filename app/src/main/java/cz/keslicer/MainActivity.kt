package cz.keslicer

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.keslicer.ui.ExportScreen
import cz.keslicer.ui.HomeScreen
import cz.keslicer.ui.PrepareScreen
import cz.keslicer.ui.PreviewScreen
import cz.keslicer.ui.PrintersScreen
import cz.keslicer.ui.SettingsScreen
import cz.keslicer.ui.SlicingScreen
import cz.keslicer.ui.theme.C
import cz.keslicer.ui.theme.KETheme
import cz.keslicer.ui.theme.ThemeMode

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) vm.handleIntent(intent)
        setContent {
            val dark = when (vm.themeMode) {
                ThemeMode.System -> isSystemInDarkTheme()
                ThemeMode.Light -> false
                ThemeMode.Dark -> true
            }
            LaunchedEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            KETheme(vm.themeMode) { App(vm) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        vm.handleIntent(intent)
    }
}

@Composable
fun App(vm: AppViewModel) {
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(vm.message) {
        val msg = vm.message ?: return@LaunchedEffect
        snackbar.showSnackbar(msg)
        vm.message = null
    }
    BackHandler(enabled = vm.screen != Screen.Home && vm.screen != Screen.Slicing) {
        vm.screen = when (vm.screen) {
            Screen.Settings -> Screen.Prepare
            Screen.Printers -> Screen.Home
            Screen.Export -> Screen.Preview
            Screen.Preview -> Screen.Prepare
            else -> Screen.Home
        }
    }

    Box(Modifier.fillMaxSize().background(C.Bg).safeDrawingPadding()) {
        Column(Modifier.fillMaxSize()) {
            TopBar(vm)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (vm.screen) {
                    Screen.Home -> HomeScreen(vm)
                    Screen.Printers -> PrintersScreen(vm)
                    Screen.Prepare -> PrepareScreen(vm)
                    Screen.Settings -> SettingsScreen(vm)
                    Screen.Slicing -> SlicingScreen(vm)
                    Screen.Preview -> PreviewScreen(vm)
                    Screen.Export -> ExportScreen(vm)
                }
            }
            if (vm.screen != Screen.Slicing) BottomNav(vm)
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 84.dp))
        val busy = vm.busy
        if (busy != null) {
            Box(Modifier.fillMaxSize().background(C.Bg.copy(alpha = 0.7f)), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = C.AccentText)
                    Spacer(Modifier.height(12.dp))
                    Text(busy, color = C.Text)
                }
            }
        }
    }
}

@Composable
private fun TopBar(vm: AppViewModel) {
    val title = when (vm.screen) {
        Screen.Home -> "Projekty"
        Screen.Printers -> "Výběr tiskárny"
        Screen.Prepare -> "Příprava"
        Screen.Settings -> "Nastavení tisku"
        Screen.Slicing -> "Slicování"
        Screen.Preview -> "Náhled vrstev"
        Screen.Export -> "Export G-code"
    }
    val subtitle = when (vm.screen) {
        Screen.Home, Screen.Printers -> vm.printer.name
        else -> listOfNotNull(vm.model?.name, vm.printer.shortName).joinToString(" · ")
    }
    Column {
        Row(Modifier.fillMaxWidth().height(64.dp).padding(start = 8.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (vm.screen == Screen.Settings || vm.screen == Screen.Printers) {
                IconButton(onClick = { vm.screen = if (vm.screen == Screen.Settings) Screen.Prepare else Screen.Home }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zpět", tint = C.Text)
                }
            } else Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = C.Text)
                Text(subtitle, fontSize = 12.sp, color = C.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(C.Surface).padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(Modifier.size(8.dp).clip(RoundedCornerShape(50)).background(if (vm.engineAvailable) C.Ok else C.Danger))
                Text(if (vm.engineAvailable) "PrusaSlicer jádro" else "Bez jádra", fontSize = 12.sp, color = C.TextDim)
            }
        }
        HorizontalDivider(color = C.Border)
    }
}

@Composable
private fun BottomNav(vm: AppViewModel) {
    NavigationBar(containerColor = C.Viewport, windowInsets = WindowInsets(0, 0, 0, 0)) {
        NavItem(vm, Screen.Home, "Projekty", Icons.Filled.GridView, setOf(Screen.Home, Screen.Printers))
        NavItem(vm, Screen.Prepare, "Příprava", Icons.Filled.ViewInAr, setOf(Screen.Prepare, Screen.Settings))
        NavItem(vm, Screen.Preview, "Náhled", Icons.Filled.Layers, setOf(Screen.Preview))
        NavItem(vm, Screen.Export, "Export", Icons.Filled.Download, setOf(Screen.Export))
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.NavItem(
    vm: AppViewModel, target: Screen, label: String, icon: ImageVector, active: Set<Screen>,
) {
    NavigationBarItem(
        selected = vm.screen in active,
        onClick = {
            when {
                target == Screen.Prepare && vm.model == null -> vm.toast("Nejdřív importuj model.")
                (target == Screen.Preview || target == Screen.Export) && vm.result == null ->
                    vm.toast("Nejdřív model naslicuj tlačítkem Slicovat.")
                else -> vm.screen = target
            }
        },
        icon = { Icon(icon, label) },
        label = { Text(label, fontSize = 11.sp) },
        colors = NavigationBarItemDefaults.colors(
            selectedIconColor = C.AccentText, selectedTextColor = C.AccentText, indicatorColor = C.Surface2,
            unselectedIconColor = C.Muted, unselectedTextColor = C.Muted,
        ),
    )
}
