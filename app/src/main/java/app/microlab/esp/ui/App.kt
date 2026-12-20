package app.microlab.esp.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.microlab.esp.MainViewModel
import app.microlab.esp.R
import app.microlab.esp.diag.DiagnosticFilter

sealed interface Screen {
    data object Home : Screen
    data object Boards : Screen
    data object Projects : Screen
    data object Console : Screen
    data class ProjectDetail(val id: String) : Screen
    data class Firmware(val targetKey: String?, val fromBoards: Boolean = false) : Screen
    data class DeviceFiles(val key: String) : Screen
    data class Guide(val startStep: Int = 0, val firstRun: Boolean = false) : Screen
    data object Logs : Screen
}

private fun Screen.isTopLevel(): Boolean =
    this is Screen.Home || this is Screen.Boards || this is Screen.Projects || this is Screen.Console

@Composable
fun MicroLabApp(vm: MainViewModel = viewModel()) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val prefs = remember { context.getSharedPreferences("microlab_prefs", Context.MODE_PRIVATE) }
    var screen by remember {
        mutableStateOf<Screen>(
            if (!prefs.getBoolean(KEY_GUIDE_SEEN, false)) Screen.Guide(startStep = 0, firstRun = true) else Screen.Home
        )
    }
    var guideReturn by remember { mutableStateOf<Screen>(Screen.Home) }
    var logsReturn by remember { mutableStateOf<Screen>(Screen.Home) }

    fun copyDiagnostics(filter: DiagnosticFilter = DiagnosticFilter.ALL) {
        val text = vm.buildDiagnosticReport(filter)
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("MicroLab ESP — diagnóstico", text))
        vm.toast("Diagnóstico copiado! Agora é só colar no chat.")
    }

    fun openLogs() {
        if (screen !is Screen.Logs) logsReturn = screen
        screen = Screen.Logs
    }

    fun finishGuide(openBoards: Boolean) {
        prefs.edit().putBoolean(KEY_GUIDE_SEEN, true).apply()
        screen = if (openBoards) Screen.Boards else guideReturn
    }

    fun openGuide(startStep: Int) {
        if (screen !is Screen.Guide) guideReturn = screen
        screen = Screen.Guide(startStep = startStep, firstRun = false)
    }

    val boards by vm.boards.collectAsStateWithLifecycle()
    val ports by vm.ports.collectAsStateWithLifecycle()
    val projects by vm.projects.collectAsStateWithLifecycle()
    val flash by vm.flash.collectAsStateWithLifecycle()
    val selectedBoardKey by vm.selectedBoardKey.collectAsStateWithLifecycle()
    val consoleText by vm.consoleText.collectAsStateWithLifecycle()
    val projectRuns by vm.projectRuns.collectAsStateWithLifecycle()
    val diagnostics by vm.diagnostics.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        vm.messages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    BackHandler(enabled = !screen.isTopLevel()) {
        when (val current = screen) {
            is Screen.Guide -> finishGuide(false)
            is Screen.Logs -> screen = logsReturn
            is Screen.ProjectDetail -> screen = Screen.Projects
            is Screen.DeviceFiles -> screen = Screen.Boards
            is Screen.Firmware -> {
                if (flash.active) {
                    vm.toast("Aguarde a gravação terminar para sair.")
                } else {
                    vm.dismissFlashResult()
                    screen = if (current.fromBoards) Screen.Boards else Screen.Home
                }
            }
            else -> screen = Screen.Home
        }
    }

    Scaffold(
        containerColor = Bg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = Surface3,
                    contentColor = TextPrimary,
                    shape = RoundedCornerShape(14.dp),
                    actionColor = Mint,
                )
            }
        },
        bottomBar = {
            if (screen.isTopLevel()) {
                BottomBar(current = screen, onSelect = { screen = it })
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (val current = screen) {
                Screen.Home -> HomeScreen(
                    boards = boards,
                    projects = projects,
                    officialFirmware = vm.officialFirmware,
                    onOpenBoards = { screen = Screen.Boards },
                    onOpenProject = { screen = Screen.ProjectDetail(it) },
                    onCreateProject = { name, description, templateId ->
                        vm.createProject(name, description, templateId)
                    },
                    onOpenConsole = { key ->
                        if (key != null) vm.selectBoard(key)
                        screen = Screen.Console
                    },
                    onOpenFirmware = { key ->
                        vm.dismissFlashResult()
                        screen = Screen.Firmware(key, fromBoards = false)
                    },
                    onOpenGuide = { openGuide(0) },
                    diagnostics = diagnostics,
                    onOpenLogs = { openLogs() },
                    onCopyDiagnostics = { copyDiagnostics() },
                )

                Screen.Boards -> BoardsScreen(
                    ports = ports,
                    boards = boards,
                    onRefresh = vm::refreshPorts,
                    onConnect = vm::connect,
                    onDisconnect = vm::disconnect,
                    onOpenConsole = { key ->
                        vm.selectBoard(key)
                        screen = Screen.Console
                    },
                    onOpenFirmware = { key ->
                        vm.dismissFlashResult()
                        screen = Screen.Firmware(key, fromBoards = true)
                    },
                    onOpenFiles = { key -> screen = Screen.DeviceFiles(key) },
                    onOpenGuide = { openGuide(0) },
                    onCopyDiagnostics = { copyDiagnostics() },
                )

                Screen.Projects -> ProjectsScreen(
                    projects = projects,
                    boards = boards,
                    onCreateProject = { name, description, templateId ->
                        vm.createProject(name, description, templateId)
                    },
                    onOpenProject = { screen = Screen.ProjectDetail(it) },
                    onDuplicate = vm::duplicateProject,
                    onDelete = vm::deleteProject,
                )

                Screen.Console -> ConsoleScreen(
                    boards = boards,
                    selectedKey = selectedBoardKey,
                    consoleText = consoleText,
                    onSelectBoard = vm::selectBoard,
                    onSend = { vm.sendConsole(it) },
                    onSendByte = { vm.sendConsoleByte(it) },
                    onSoftReboot = vm::softRebootSelected,
                    onClear = vm::clearConsole,
                    onOpenBoards = { screen = Screen.Boards },
                )

                is Screen.ProjectDetail -> {
                    val project = projects.firstOrNull { it.id == current.id }
                    val runState = projectRuns[current.id] ?: ProjectRunState()
                    ProjectDetailScreen(
                        project = project,
                        boards = boards,
                        runState = runState,
                        onBack = { screen = Screen.Projects },
                        onOpenBoards = { screen = Screen.Boards },
                        onUpdateMeta = { name, description -> vm.updateProjectMeta(current.id, name, description) },
                        onDuplicate = { vm.duplicateProject(current.id) },
                        onDelete = {
                            vm.deleteProject(current.id)
                            screen = Screen.Projects
                        },
                        onUpdateFile = { fileName, content -> vm.updateProjectFile(current.id, fileName, content) },
                        onAddFile = { name -> vm.addProjectFile(current.id, name) },
                        onDeleteFile = { name -> vm.deleteProjectFile(current.id, name) },
                        onToggleDevice = { key -> vm.toggleProjectDevice(current.id, key) },
                        onUpdateDevice = { key, alias, role -> vm.updateProjectDevice(current.id, key, alias, role) },
                        onDeploy = { reboot -> vm.deployProject(current.id, reboot) },
                        onRunMain = { vm.runProjectMain(current.id) },
                        onStopRun = { vm.stopProjectRun(current.id) },
                        onCopyDiagnostics = { copyDiagnostics() },
                    )
                }

                is Screen.Firmware -> FirmwareScreen(
                    ports = ports,
                    flash = flash,
                    official = vm.officialFirmware,
                    initialTargetKey = current.targetKey,
                    onBack = {
                        if (flash.active) {
                            vm.toast("Aguarde a gravação terminar para sair.")
                        } else {
                            vm.dismissFlashResult()
                            screen = if (current.fromBoards) Screen.Boards else Screen.Home
                        }
                    },
                    onRefresh = vm::refreshPorts,
                    onStartOfficial = { port, skipReset -> vm.startOfficialFlash(port, skipReset) },
                    onStartCustom = { port, bytes, name, skipReset -> vm.startCustomFlash(port, bytes, name, skipReset) },
                    onDismissResult = { vm.dismissFlashResult() },
                    onOpenConsole = { key ->
                        if (key != null) vm.selectBoard(key)
                        vm.dismissFlashResult()
                        screen = Screen.Console
                    },
                    onOpenGuide = { startStep -> openGuide(startStep) },
                    onCopyDiagnostics = { copyDiagnostics() },
                    onOpenLogs = { openLogs() },
                )

                Screen.Logs -> DiagnosticsScreen(
                    entries = diagnostics,
                    onBack = { screen = logsReturn },
                    buildReport = vm::buildDiagnosticReport,
                    onClear = vm::clearDiagnostics,
                )

                is Screen.Guide -> GuideScreen(
                    initialStep = current.startStep,
                    firstRun = current.firstRun,
                    onClose = { finishGuide(false) },
                    onFinish = { openBoards -> finishGuide(openBoards) },
                )

                is Screen.DeviceFiles -> DeviceFilesScreen(
                    board = boards[current.key],
                    onBack = { screen = Screen.Boards },
                    onRefresh = vm::refreshBoardFiles,
                    onFetchFile = { key, name -> vm.fetchBoardFile(key, name) },
                    onExecuteFile = { key, name, timeout, shouldStop ->
                        vm.executeBoardFile(key, name, timeout, shouldStop)
                    },
                    onDeleteFile = { key, name -> vm.deleteBoardFile(key, name) },
                    onInterrupt = vm::interruptBoard,
                    onOpenConsole = { key ->
                        vm.selectBoard(key)
                        screen = Screen.Console
                    },
                )
            }
        }
    }
}

private const val KEY_GUIDE_SEEN = "guide_seen_v1"

@Composable
private fun BottomBar(current: Screen, onSelect: (Screen) -> Unit) {
    val colors = NavigationBarItemDefaults.colors(
        selectedIconColor = Color(0xFF04241A),
        selectedTextColor = Mint,
        indicatorColor = Mint,
        unselectedIconColor = TextSecondary,
        unselectedTextColor = TextMuted,
    )
    Surface(
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        color = BgElevated,
        border = BorderStroke(1.dp, Stroke),
    ) {
        NavigationBar(
            containerColor = Color.Transparent,
            tonalElevation = 0.dp,
        ) {
            NavigationBarItem(
                selected = current is Screen.Home,
                onClick = { onSelect(Screen.Home) },
                icon = { Icon(Icons.Default.Home, contentDescription = null) },
                label = { androidx.compose.material3.Text("Início", style = MaterialTheme.typography.labelSmall) },
                colors = colors,
            )
            NavigationBarItem(
                selected = current is Screen.Boards,
                onClick = { onSelect(Screen.Boards) },
                icon = { Icon(painterResource(R.drawable.ic_usb), contentDescription = null) },
                label = { androidx.compose.material3.Text("Placas", style = MaterialTheme.typography.labelSmall) },
                colors = colors,
            )
            NavigationBarItem(
                selected = current is Screen.Projects,
                onClick = { onSelect(Screen.Projects) },
                icon = { Icon(Icons.Default.List, contentDescription = null) },
                label = { androidx.compose.material3.Text("Projetos", style = MaterialTheme.typography.labelSmall) },
                colors = colors,
            )
            NavigationBarItem(
                selected = current is Screen.Console,
                onClick = { onSelect(Screen.Console) },
                icon = { Icon(painterResource(R.drawable.ic_terminal), contentDescription = null) },
                label = { androidx.compose.material3.Text("Console", style = MaterialTheme.typography.labelSmall) },
                colors = colors,
            )
        }
    }
}
