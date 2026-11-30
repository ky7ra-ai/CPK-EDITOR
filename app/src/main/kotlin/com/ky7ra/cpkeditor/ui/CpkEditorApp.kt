@file:OptIn(ExperimentalMaterial3Api::class)

package com.ky7ra.cpkeditor.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ky7ra.cpkeditor.preview.PreviewScreen
import com.ky7ra.cpkeditor.preview.PreviewViewModel
import com.ky7ra.cpkeditor.toolbox.ToolboxHost
import com.ky7ra.cpkeditor.toolbox.ToolboxViewModel
import com.ky7ra.cpkeditor.R

@Composable
fun CpkEditorApp(vm: CpkViewModel, settings: AppSettings) {
    // The opening animation plays on every launch (it survives rotation, not a fresh start).
    var splashDone by rememberSaveable { mutableStateOf(false) }
    var showExit by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    Box(Modifier.fillMaxSize()) {
        // After "Siapa kamu?" the greeting slides away and the app slides in behind it.
        AnimatedContent(
            targetState = settings.onboarded,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                (slideInHorizontally(tween(440, easing = FastOutSlowInEasing)) { it / 3 } +
                    fadeIn(tween(380, delayMillis = 60))) togetherWith
                    (slideOutHorizontally(tween(340, easing = FastOutSlowInEasing)) { -it / 3 } +
                        fadeOut(tween(220)))
            },
            label = "root",
        ) { onboarded ->
            if (!onboarded) {
                BackHandler { showExit = true }
                OnboardingScreen(onDone = settings::completeOnboarding)
            } else {
                MainShell(vm, settings, onRequestExit = { showExit = true })
            }
        }
        if (!splashDone) SplashScreen(onFinished = { splashDone = true })
    }

    if (showExit) {
        AlertDialog(
            onDismissRequest = { showExit = false },
            title = { Text(stringResource(R.string.exit_title)) },
            text = { Text(stringResource(R.string.exit_body)) },
            confirmButton = {
                TextButton(onClick = {
                    showExit = false
                    context.findActivity()?.finish()
                }) { Text(stringResource(R.string.action_yes)) }
            },
            dismissButton = {
                TextButton(onClick = { showExit = false }) { Text(stringResource(R.string.action_no)) }
            },
        )
    }
}

@Composable
private fun MainShell(vm: CpkViewModel, settings: AppSettings, onRequestExit: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val previewVm: PreviewViewModel = viewModel()
    val toolboxVm: ToolboxViewModel = viewModel()
    val previewState by previewVm.state.collectAsStateWithLifecycle()
    // the previewer belongs to the open project: closing the CPK closes it too
    LaunchedEffect(state.hasProject) { if (!state.hasProject) previewVm.close() }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var confirmClose by rememberSaveable { mutableStateOf(false) }
    var tabIndex by rememberSaveable { mutableIntStateOf(0) }
    var searching by rememberSaveable(state.hasProject, state.title) { mutableStateOf(false) }
    var lastProject by remember { mutableStateOf(state) }
    if (state.hasProject) lastProject = state
    val tab = AppTab.entries[tabIndex]
    val busy = state.progress != null
    // The editor page is full screen: no floating nav bar, its own back arrow.
    val editorVisible = tab == AppTab.Home && state.hasProject

    LaunchedEffect(state.notice?.id) {
        val notice = state.notice
        if (notice != null) {
            snackbar.showSnackbar(notice.text)
            vm.consumeNotice(notice.id)
        }
    }

    val openCpk = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.openCpk(uri)
    }
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) vm.requestAddFiles(uris)
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) vm.requestAddFolder(uri)
    }
    val saveAs = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) vm.saveAs(uri)
    }
    val extractTree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) vm.extractToTree(uri)
    }
    val extractFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) vm.extractSingle(uri)
    }
    val replaceFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.replaceEntry(uri)
    }

    val onReplace: (String) -> Unit = { path ->
        vm.prepareReplace(path)
        replaceFile.launch(arrayOf("*/*"))
    }
    val onExtract: (Set<String>?) -> Unit = { paths ->
        vm.prepareExtract(paths)
        if (paths != null && paths.size == 1) {
            extractFile.launch(paths.first().substringAfterLast('/'))
        } else {
            extractTree.launch(null)
        }
    }
    val closeOrConfirm: () -> Unit = {
        if (state.dirty) {
            confirmClose = true
        } else {
            vm.closeProject()
        }
    }
    val setSearching: (Boolean) -> Unit = { on ->
        searching = on
        if (!on) vm.setQuery("")
    }

    // One place decides what "back" means, for both the system gesture and the top-bar arrow.
    val goBack: () -> Unit = {
        when {
            busy -> Unit
            tab != AppTab.Home -> tabIndex = 0
            searching -> setSearching(false)
            state.selected.isNotEmpty() -> vm.clearSelection()
            state.dir.isNotEmpty() -> vm.goUp()
            !state.hasProject -> onRequestExit()   // nothing left to go back to: ask before leaving
            else -> closeOrConfirm()
        }
    }
    BackHandler(enabled = !previewState.visible) { goBack() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = {
            SnackbarHost(snackbar, Modifier.padding(bottom = if (editorVisible) 150.dp else NavBarSpace))
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            // Pages slide in from the side of the tab you moved towards.
            AnimatedContent(
                targetState = tab,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = {
                    val dir = if (targetState.ordinal > initialState.ordinal) 1 else -1
                    (slideInHorizontally(tween(340, easing = FastOutSlowInEasing)) { dir * it / 5 } +
                        fadeIn(tween(260, delayMillis = 70))) togetherWith
                        (slideOutHorizontally(tween(260, easing = FastOutSlowInEasing)) { -dir * it / 5 } +
                            fadeOut(tween(150)))
                },
                label = "tabContent",
            ) { page ->
            when (page) {
                AppTab.Home -> AnimatedContent(
                    targetState = state.hasProject,
                    modifier = Modifier.fillMaxSize(),
                    transitionSpec = {
                        // Opening a project pushes the editor in from the right; closing slides it back out.
                        val spec = tween<IntOffset>(380, easing = FastOutSlowInEasing)
                        if (targetState) {
                            (slideInHorizontally(spec) { it } + fadeIn(tween(200))) togetherWith
                                (slideOutHorizontally(spec) { -it / 4 } + fadeOut(tween(260)))
                        } else {
                            (slideInHorizontally(spec) { -it / 4 } + fadeIn(tween(260))) togetherWith
                                (slideOutHorizontally(spec) { it } + fadeOut(tween(200)))
                        }.apply { targetContentZIndex = if (targetState) 1f else -1f }
                    },
                    label = "homeEditor",
                ) { hasProject ->
                    // While the editor slides away the project is already closed: keep drawing its last state.
                    val shown = if (state.hasProject) state else lastProject
                    if (!hasProject) {
                        HomeLanding(
                            name = settings.userName,
                            onOpen = { openCpk.launch(arrayOf("*/*")) },
                            onNew = vm::newProject,
                            bottomInset = NavBarSpace,
                        )
                    } else {
                        EditorScreen(
                            state = shown,
                            vm = vm,
                            searching = searching,
                            onSearchingChange = setSearching,
                            onBack = goBack,
                            onSaveAs = { saveAs.launch(vm.suggestedSaveName()) },
                            onAddFiles = { pickFiles.launch(arrayOf("*/*")) },
                            onAddFolder = { pickFolder.launch(null) },
                            onExtract = onExtract,
                            onReplace = onReplace,
                            onPreview = { path ->
                                val source = vm.previewSource()
                                if (source != null) previewVm.start(path, source)
                            },
                            onDelete = { confirmDelete = true },
                            onCloseProject = closeOrConfirm,
                        )
                    }
                }
                AppTab.Settings -> SettingsScreen(settings, NavBarSpace)
                AppTab.About -> AboutScreen(NavBarSpace)
                AppTab.Toolbox -> ToolboxHost(
                    cpk = vm,
                    cpkState = state,
                    vm = toolboxVm,
                    onExit = { tabIndex = 0 },
                )
            }
            }

            if (!editorVisible) {
                state.progress?.let { progress ->
                    ProgressCard(
                        progress = progress,
                        onCancel = vm::cancel,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 20.dp)
                            .padding(bottom = NavBarSpace),
                    )
                }
            }
            // The bar slips down out of the way when the editor opens and rises back when it closes.
            AnimatedVisibility(
                visible = !editorVisible && tab != AppTab.Toolbox,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
                enter = slideInVertically(tween(340, easing = FastOutSlowInEasing)) { it * 2 } + fadeIn(tween(240)),
                exit = slideOutVertically(tween(260, easing = FastOutSlowInEasing)) { it * 2 } + fadeOut(tween(160)),
            ) {
                FloatingNavBar(selected = tab, onSelect = { tabIndex = it.ordinal })
            }
            // Full-screen previewer above everything; the browser underneath keeps its selection and folder.
            AnimatedVisibility(
                visible = previewState.visible,
                enter = fadeIn(tween(200)) + slideInVertically(tween(300, easing = FastOutSlowInEasing)) { it / 8 },
                exit = fadeOut(tween(160)),
            ) {
                PreviewScreen(vm = previewVm, onClose = previewVm::close)
            }
        }
    }

    state.pendingAdd?.let { pending ->
        AddDialog(pending = pending, onConfirm = vm::confirmAdd, onDismiss = vm::cancelAdd)
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.dialog_delete_title, state.selected.size)) },
            text = { Text(stringResource(R.string.dialog_delete_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    vm.deleteSelected()
                }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    if (confirmClose) {
        AlertDialog(
            onDismissRequest = { confirmClose = false },
            title = { Text(stringResource(R.string.dialog_discard_title)) },
            text = { Text(stringResource(R.string.dialog_discard_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClose = false
                    vm.closeProject()
                }) { Text(stringResource(R.string.action_discard)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClose = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
private fun AddDialog(pending: PendingAdd, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var dir by rememberSaveable { mutableStateOf("") }
    val what = when (pending) {
        is PendingAdd.Files -> stringResource(R.string.pending_files, pending.uris.size)
        is PendingAdd.Folder -> stringResource(R.string.pending_folder)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_add_title)) },
        text = {
            Column {
                Text(stringResource(R.string.dialog_add_body, what))
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = dir,
                    onValueChange = { dir = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.dialog_add_dir_label)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(dir) }) { Text(stringResource(R.string.action_add)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
