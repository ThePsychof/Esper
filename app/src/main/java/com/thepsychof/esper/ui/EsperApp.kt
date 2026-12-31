package com.thepsychof.esper.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import com.thepsychof.esper.ui.theme.EsperGlass
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import com.thepsychof.esper.ui.screens.LocalBottomBarSpace
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import com.thepsychof.esper.ui.components.MediaDeleteRequests
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.text.font.FontWeight
import com.thepsychof.esper.R
import com.thepsychof.esper.data.NasLink
import com.thepsychof.esper.data.isNasUri
import com.thepsychof.esper.data.StreamLinks
import com.thepsychof.esper.data.isStreamLink
import com.thepsychof.esper.ui.screens.LinkUpdateRequests
import com.thepsychof.esper.ui.screens.UpdateLinkDialog
import com.thepsychof.esper.ui.screens.LinkPlanPreview
import com.thepsychof.esper.ui.screens.applyLinkUpdates
import com.thepsychof.esper.ui.screens.rememberLinkPlan
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.thepsychof.esper.ui.theme.EsperColors
import com.thepsychof.esper.ui.theme.esperBackdrop
import com.thepsychof.esper.ui.theme.EsperHudShape
import com.thepsychof.esper.ui.theme.esperGlass
import androidx.compose.foundation.BorderStroke
import com.thepsychof.esper.ui.components.EsperGlyph
import com.thepsychof.esper.ui.components.EsperIcon
import com.thepsychof.esper.ui.components.EsperNotificationType
import com.thepsychof.esper.ui.components.EsperSnackbarHost
import com.thepsychof.esper.ui.components.showEsperSnackbar
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.thepsychof.esper.ui.screens.BrowseSection
import com.thepsychof.esper.ui.screens.LibraryScreen
import com.thepsychof.esper.ui.screens.MediaBrowseScreen
import com.thepsychof.esper.ui.screens.MediaDetailsScreen
import com.thepsychof.esper.ui.screens.PlayerDialog
import com.thepsychof.esper.ui.screens.PlayerScreen
import com.thepsychof.esper.ui.screens.SettingsScreen
import com.thepsychof.esper.ui.screens.SyncScreen
import com.thepsychof.esper.ui.screens.WatchPartyScreen
import com.thepsychof.esper.ui.theme.EsperThemeStore
import com.thepsychof.esper.ui.theme.esperTopBar
import com.thepsychof.esper.ui.components.GlitchDownloadIcon

private data class AppDestination(val route: String, val label: String, val icon: EsperGlyph)

private data class PendingDelete(val fileIds: List<Long>, val name: String, val isShow: Boolean)

private val destinations = listOf(
    AppDestination("movies", "Movies", EsperGlyph.MOVIE),
    AppDestination("home", "Home", EsperGlyph.HOME),
    AppDestination("tv", "TV Shows", EsperGlyph.TV),
)

private const val MAIN_ROUTE = "main"
private const val TAB_COUNT = 3
private const val HOME_TAB = 1
private const val LOOP_PAGES = 3_000_000
private const val LOOP_START = LOOP_PAGES / 2 / TAB_COUNT * TAB_COUNT

/** Icon-only tab. Home is emphasised by its circular container, never by a bigger icon. */
@Composable
private fun MainTab(
    destination: AppDestination,
    selected: Boolean,
    emphasized: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) 0.9f else 1f,
        spring(dampingRatio = 0.6f, stiffness = 500f),
        label = "tabPress",
    )
    val tint by animateColorAsState(
        when {
            emphasized && selected -> EsperColors.Background
            emphasized || selected -> EsperColors.Cyan
            else -> EsperColors.Muted
        },
        tween(180),
        label = "tabTint",
    )
    val fill by animateColorAsState(
        when {
            emphasized && selected -> EsperColors.Cyan
            emphasized -> EsperColors.Cyan.copy(alpha = 0.16f)
            selected -> EsperColors.Cyan.copy(alpha = 0.14f)
            else -> Color.Transparent
        },
        tween(180),
        label = "tabFill",
    )
    val shape = if (EsperThemeStore.legacy && emphasized) CircleShape else EsperHudShape
    Box(
        modifier
            .fillMaxHeight()
            .selectable(
                selected = selected,
                interactionSource = interaction,
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .size(
                    width = if (emphasized) 48.dp else 64.dp,
                    height = if (emphasized) 48.dp else 32.dp,
                )
                .then(
                    if (emphasized && selected && !EsperThemeStore.legacy) {
                        Modifier.shadow(14.dp, shape, ambientColor = EsperColors.Cyan, spotColor = EsperColors.Cyan)
                    } else {
                        Modifier
                    },
                )
                .clip(shape)
                .background(fill)
                .then(
                    if (emphasized) {
                        Modifier.border(
                            1.5.dp,
                            EsperColors.Cyan.copy(alpha = if (selected) 0f else 0.55f),
                            shape,
                        )
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            EsperIcon(
                destination.icon,
                contentDescription = "${destination.label} tab",
                modifier = Modifier.size(24.dp),
                tint = tint,
            )
        }
    }
}

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun EsperApp(
    modifier: Modifier = Modifier,
    traktAuthorizationCallback: Uri? = null,
    onTraktCallbackHandled: () -> Unit = {},
) {
    val navController = rememberNavController()
    val pagerState = rememberPagerState(
        initialPage = LOOP_START + HOME_TAB,
        pageCount = { LOOP_PAGES },
    )
    val scope = rememberCoroutineScope()
    var pendingTab by remember { mutableStateOf<Int?>(null) }
    val appRefreshViewModel: AppRefreshViewModel = viewModel()
    val refreshState by appRefreshViewModel.state.collectAsStateWithLifecycle()
    val updateViewModel: UpdateViewModel = viewModel()
    val updateState by updateViewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var lastPresentedRefreshNotice by remember { mutableStateOf<String?>(null) }
    val backStackEntry = navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry.value?.destination
    val isPlayerDestination = currentDestination?.route?.startsWith("player") == true
    val isImmersive = isPlayerDestination ||
        currentDestination?.route?.startsWith("details") == true
    var playerFullscreen by remember { mutableStateOf(false) }
    var pendingTraktCallback by remember { mutableStateOf<Uri?>(null) }
    var pendingProviderCallback by remember { mutableStateOf<Uri?>(null) }
    val appContext = LocalContext.current.applicationContext
    var pendingDelete by remember { mutableStateOf<PendingDelete?>(null) }
    val browseViewModel: BrowseViewModel = viewModel()
    DisposableEffect(Unit) {
        MediaDeleteRequests.handler = { fileId, name ->
            pendingDelete = PendingDelete(listOf(fileId), name, isShow = false)
        }
        MediaDeleteRequests.showHandler = { fileIds, name ->
            pendingDelete = PendingDelete(fileIds, name, isShow = true)
        }
        onDispose {
            MediaDeleteRequests.handler = { _, _ -> }
            MediaDeleteRequests.showHandler = { _, _ -> }
        }
    }
    pendingDelete?.let { request ->
        val onNas by androidx.compose.runtime.produceState(false, request) {
            value = request.fileIds.all { com.thepsychof.esper.data.NasLibrary.isNasFile(appContext, it) }
        }
        val isLink by androidx.compose.runtime.produceState(false, request) {
            val files = com.thepsychof.esper.data.EsperDatabase.getInstance(appContext).mediaFileDao()
            value = request.fileIds.all { id -> files.findById(id)?.let { isStreamLink(it.contentUri) } == true }
        }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingDelete = null },
            modifier = Modifier.border(1.dp, EsperGlass.Edge, RoundedCornerShape(28.dp)),
            containerColor = EsperColors.Surface,
            titleContentColor = EsperColors.Error,
            textContentColor = EsperColors.Text,
            title = {
                Text(
                    if (onNas || isLink) "Remove from Esper?" else "Delete forever?",
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                val count = request.fileIds.size
                val target = if (request.isShow) {
                    "$count ${if (count == 1) "episode" else "episodes"} of \"${request.name}\""
                } else {
                    "\"${request.name}\""
                }
                Text(
                    if (isLink) {
                        "$target will be removed from your library. Your watch history stays."
                    } else if (onNas) {
                        "$target will be removed from your phone. The files on the NAS stay."
                    } else {
                        "$target will be erased from your phone."
                    },
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete = null
                        request.fileIds.forEach { browseViewModel.deleteMedia(it) }
                    },
                ) { Text("Delete", color = EsperColors.Error, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } },
        )
    }

    LaunchedEffect(refreshState.error, refreshState.message, isImmersive) {
        if (refreshState.error == null && refreshState.message == null) {
            lastPresentedRefreshNotice = null
        }
        if (isImmersive) {
            appRefreshViewModel.consumeMessage()
            return@LaunchedEffect
        }
        (refreshState.error ?: refreshState.message)?.takeIf {
            it != lastPresentedRefreshNotice
        }?.let {
            lastPresentedRefreshNotice = it
            if (refreshState.error != null) {
                snackbarHostState.showEsperSnackbar(it, EsperNotificationType.ERROR)
            }
            appRefreshViewModel.consumeMessage()
        }
    }

    LaunchedEffect(updateState.error) {
        updateState.error?.let {
            snackbarHostState.showEsperSnackbar(it, EsperNotificationType.ERROR)
            updateViewModel.consumeError()
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        updateViewModel.checkForUpdates()
    }

    fun openRootDestination(route: String) {
        navController.navigate(route) {
            openMainNavigationRoot(navController.graph.findStartDestination().id)
        }
    }

    val onMainRoute = currentDestination?.route == MAIN_ROUTE
    val selectedTab by remember { derivedStateOf { pagerState.currentPage.mod(TAB_COUNT) } }

    fun openTab(tab: Int) {
        if (currentDestination?.route == MAIN_ROUTE) {
            val page = pagerState.currentPage
            val target = (page - 1..page + 1).first { it.mod(TAB_COUNT) == tab }
            if (target != page) {
                scope.launch {
                    pagerState.animateScrollToPage(
                        target,
                        animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
                    )
                }
            }
        } else {
            pendingTab = tab
            openRootDestination(MAIN_ROUTE)
        }
    }

    LaunchedEffect(traktAuthorizationCallback) {
        val callback = traktAuthorizationCallback
        if (callback != null) {
            // Settings → Sync finishes every sign-in (Trakt, Simkl) and tells them apart itself.
            pendingProviderCallback = callback
            if (currentDestination?.route != "settings") {
                openRootDestination("settings")
            }
            onTraktCallbackHandled()
        }
    }

    // The title whose link is being replaced, and the player to open if the user tries it anyway.
    var linkRequest by remember { mutableStateOf<Pair<Long, String?>?>(null) }
    DisposableEffect(Unit) {
        LinkUpdateRequests.handler = { linkRequest = it to null }
        onDispose { LinkUpdateRequests.handler = {} }
    }
    linkRequest?.let { (fileId, route) ->
        UpdateLinkDialog(
            fileId = fileId,
            onTry = route?.let {
                {
                    linkRequest = null
                    navController.navigate(it)
                }
            },
            onDismiss = { linkRequest = null },
        )
    }

    fun openPlayer(uri: String, title: String, mediaFileId: Long? = null) {
        appRefreshViewModel.consumeMessage()
        val route = playerRoute(uri, title, mediaFileId) { Uri.encode(it) }
        val gone = StreamLinks.isExpired(uri) || uri in StreamLinks.deadLinks(appContext).value
        if (mediaFileId != null && isStreamLink(uri) && gone) {
            linkRequest = mediaFileId to route
            return
        }
        navController.navigate(route)
    }
    var showNetworkDialog by remember { mutableStateOf(false) }
    var networkUrl by remember { mutableStateOf("") }
    if (showNetworkDialog) {
        val trimmedUrl = networkUrl.trim()
        val scheme = trimmedUrl.substringBefore("://", "").lowercase()
        val streamUrl = when {
            trimmedUrl.isEmpty() -> null
            // DLNA has no links to type; its files play over http.
            isNasUri(trimmedUrl) && scheme != "dlna" -> trimmedUrl.takeIf {
                // SMB and NFS need host, share and file; the others need host and file.
                val parts = it.substringAfter("://").replace('\\', '/').split('/')
                    .count(String::isNotEmpty)
                parts >= if (scheme == "smb" || scheme == "nfs") 3 else 2
            }
            else -> when {
                scheme == "http" || scheme == "https" -> trimmedUrl
                "://" in trimmedUrl -> null
                else -> "https://$trimmedUrl"
            }?.takeIf { !Uri.parse(it).host.isNullOrBlank() }
        }
        // Several links in the box are detected on their own and can only be added.
        val pasted = StreamLinks.extract(networkUrl)
        val bulk = pasted.size > 1
        val addable = pasted.ifEmpty { listOfNotNull(streamUrl?.takeIf(::isStreamLink)) }
        val plan = rememberLinkPlan(addable)
        PlayerDialog(
            onDismissRequest = { showNetworkDialog = false },
            title = { Text("Network stream") },
            text = {
                Column {
                    OutlinedTextField(
                        value = networkUrl,
                        onValueChange = { networkUrl = it },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 4,
                        label = { Text(if (bulk) "${pasted.size} links" else "Media link") },
                        placeholder = { Text("https://, smb://, sftp://…") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    )
                    LinkPlanPreview(plan)
                }
            },
            confirmButton = {
                Row {
                    if (addable.isNotEmpty() && plan == null) {
                        TextButton(enabled = false, onClick = {}) { Text("Checking…") }
                    }
                    if (plan != null && plan.updates.isNotEmpty()) {
                        TextButton(
                            onClick = {
                                showNetworkDialog = false
                                networkUrl = ""
                                scope.launch {
                                    val updated = applyLinkUpdates(appContext, plan.updates)
                                    snackbarHostState.showEsperSnackbar(
                                        if (updated == 1) "Updated 1 link" else "Updated $updated links",
                                        EsperNotificationType.SUCCESS,
                                    )
                                }
                            },
                        ) { Text("Update ${plan.updates.size}") }
                    }
                    if (plan != null && (plan.fresh.isNotEmpty() || plan.updates.isEmpty())) {
                        val toAdd = plan.fresh.ifEmpty { addable }
                        TextButton(
                            onClick = {
                                showNetworkDialog = false
                                networkUrl = ""
                                scope.launch {
                                    val added = StreamLinks.add(appContext, toAdd)
                                    // Fetches posters and details for the new titles.
                                    appRefreshViewModel.refresh()
                                    snackbarHostState.showEsperSnackbar(
                                        when (added) {
                                            0 -> "Already in your library"
                                            1 -> "Added 1 link"
                                            else -> "Added $added links"
                                        },
                                        EsperNotificationType.SUCCESS,
                                    )
                                }
                            },
                        ) { Text(if (toAdd.size > 1) "Add ${toAdd.size} links" else "Add") }
                    }
                    if (!bulk) {
                        TextButton(
                            enabled = streamUrl != null,
                            onClick = {
                                streamUrl?.let { url ->
                                    showNetworkDialog = false
                                    networkUrl = ""
                                    val playUrl = if (isNasUri(url)) {
                                        NasLink.prepare(appContext, url)
                                    } else {
                                        url
                                    }
                                    val parsed = Uri.parse(playUrl)
                                    openPlayer(
                                        playUrl,
                                        parsed.lastPathSegment?.takeIf(String::isNotBlank)
                                            ?: parsed.host
                                            ?: "Network stream",
                                    )
                                }
                            },
                        ) { Text("Play") }
                    }
                }
            },
            dismissButton = { TextButton(onClick = { showNetworkDialog = false }) { Text("Cancel") } },
        )
    }
    fun openDetails(mediaFileId: Long) {
        navController.navigate("details/$mediaFileId")
    }

    Scaffold(
        modifier = modifier.then(
            if (isPlayerDestination) {
                Modifier.background(EsperColors.Background)
            } else {
                Modifier.esperBackdrop()
            },
        ),
        containerColor = Color.Transparent,
        contentColor = EsperColors.Text,
        contentWindowInsets = if (isPlayerDestination) {
            WindowInsets(0, 0, 0, 0)
        } else {
            WindowInsets.safeDrawing
        },
        snackbarHost = { EsperSnackbarHost(snackbarHostState) },
        topBar = {
            if (!isImmersive) {
                MainTopBar(
                    onOpenSettings = {
                        openRootDestination("settings")
                    },
                    onOpenLibrary = {
                        openRootDestination("library")
                    },
                    onOpenSync = {
                        openRootDestination("sync")
                    },
                    onOpenNetworkStream = { showNetworkDialog = true },
                    onOpenParty = { openRootDestination("party") },
                    isRefreshing = refreshState.running,
                    refreshFailed = refreshState.error != null,
                    refreshStage = refreshState.stage,
                    updateState = updateState,
                    onUpdateClick = updateViewModel::onUpdateClick,
                )
            }
        },
        bottomBar = {
            if (!isImmersive) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(
                            WindowInsets.systemBars.only(
                                WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal,
                            ),
                        )
                        .padding(bottom = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth(0.6f)
                            .clip(EsperHudShape)
                            .background(EsperGlass.NavFill)
                            .border(
                                1.dp,
                                EsperGlass.Edge,
                                EsperHudShape,
                            )
                            .height(64.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        destinations.forEachIndexed { index, destination ->
                            MainTab(
                                destination = destination,
                                selected = onMainRoute && selectedTab == index,
                                emphasized = index == HOME_TAB,
                                onClick = { openTab(index) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = MAIN_ROUTE,
            modifier = Modifier
                .padding(
                    start = innerPadding.calculateStartPadding(LocalLayoutDirection.current),
                    end = innerPadding.calculateEndPadding(LocalLayoutDirection.current),
                    top = if (isImmersive || EsperThemeStore.legacy) {
                        innerPadding.calculateTopPadding()
                    } else {
                        WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
                    },
                    bottom = if (isImmersive) {
                        innerPadding.calculateBottomPadding()
                    } else {
                        WindowInsets.systemBars.asPaddingValues().calculateBottomPadding()
                    },
                )
                .consumeWindowInsets(innerPadding),
        ) {
            val homePage: @Composable () -> Unit = {
                val context = LocalContext.current
                val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    if (uri != null) {
                        val title = runCatching {
                            context.contentResolver.query(
                                uri,
                                arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                                null,
                                null,
                                null,
                            )?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                        }.getOrNull() ?: uri.lastPathSegment ?: "Video"
                        openPlayer(uri.toString(), title)
                    }
                }
                MediaBrowseScreen(
                    BrowseSection.HOME,
                    appRefreshViewModel = appRefreshViewModel,
                    onPlay = { openPlayer(it.contentUri, it.displayName, it.id) },
                    onOpenVideo = { picker.launch(arrayOf("video/*")) },
                    onOpenDetails = ::openDetails,
                )
            }
            val moviesPage: @Composable () -> Unit = {
                MediaBrowseScreen(
                    BrowseSection.MOVIES,
                    appRefreshViewModel = appRefreshViewModel,
                    onPlay = { openPlayer(it.contentUri, it.displayName, it.id) },
                    onOpenDetails = ::openDetails,
                )
            }
            val tvPage: @Composable () -> Unit = {
                MediaBrowseScreen(
                    BrowseSection.SHOWS,
                    appRefreshViewModel = appRefreshViewModel,
                    onPlay = { openPlayer(it.contentUri, it.displayName, it.id) },
                    onOpenDetails = ::openDetails,
                )
            }
            composable(MAIN_ROUTE) {
                val pages = listOf(moviesPage, homePage, tvPage)
                LaunchedEffect(pendingTab) {
                    pendingTab?.let { tab ->
                        val page = pagerState.currentPage
                        pagerState.scrollToPage((page - 1..page + 1).first { it.mod(TAB_COUNT) == tab })
                        pendingTab = null
                    }
                }
                BackHandler(enabled = selectedTab != HOME_TAB) { openTab(HOME_TAB) }
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    flingBehavior = PagerDefaults.flingBehavior(
                        state = pagerState,
                        pagerSnapDistance = PagerSnapDistance.atMost(1),
                        snapAnimationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMedium,
                        ),
                    ),
                ) { page ->
                    CompositionLocalProvider(
                        LocalBottomBarSpace provides (
                            innerPadding.calculateBottomPadding() -
                                WindowInsets.systemBars.asPaddingValues().calculateBottomPadding()
                            ).coerceAtLeast(0.dp),
                    ) {
                        pages[page.mod(TAB_COUNT)]()
                    }
                }
            }
            composable("party") {
                val context = LocalContext.current
                val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    if (uri != null) {
                        val title = runCatching {
                            context.contentResolver.query(
                                uri,
                                arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                                null,
                                null,
                                null,
                            )?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                        }.getOrNull() ?: uri.lastPathSegment ?: "Video"
                        openPlayer(uri.toString(), title)
                    }
                }
                WatchPartyScreen(
                    onChooseVideo = { picker.launch(arrayOf("video/*")) },
                    onPlayFile = { openPlayer(it.contentUri, it.displayName, it.id) },
                )
            }
            composable("unknown") {
                MediaBrowseScreen(
                    BrowseSection.UNKNOWN,
                    appRefreshViewModel = appRefreshViewModel,
                    onPlay = { openPlayer(it.contentUri, it.displayName, it.id) },
                    onOpenDetails = ::openDetails,
                )
            }
            composable("library") {
                LibraryScreen(
                    onPlay = { openPlayer(it.contentUri, it.displayName, it.id) },
                    appRefreshViewModel = appRefreshViewModel,
                    onOpenUnknown = { navController.navigate("unknown") },
                )
            }
            composable("settings") {
                SettingsScreen(
                    onOpenLibrary = { navController.navigate("library") },
                    onOpenSync = { navController.navigate("sync") { launchSingleTop = true } },
                    providerCallback = pendingProviderCallback,
                    onProviderCallbackHandled = { pendingProviderCallback = null },
                )
            }
            composable("sync") {
                SyncScreen(
                    authorizationCallback = pendingTraktCallback,
                    onAuthorizationCallbackHandled = {
                        pendingTraktCallback = null
                        onTraktCallbackHandled()
                    },
                )
            }
            composable(
                route = "player?uri={uri}&title={title}&mediaFileId={mediaFileId}",
                arguments = listOf(
                    navArgument("uri") { type = NavType.StringType; defaultValue = "" },
                    navArgument("title") { type = NavType.StringType; defaultValue = "Video" },
                    navArgument("mediaFileId") { type = NavType.LongType; defaultValue = -1L },
                ),
            ) { entry ->
                PlayerScreen(
                    uri = entry.arguments?.getString("uri").orEmpty(),
                    title = entry.arguments?.getString("title") ?: "Video",
                    mediaFileId = entry.arguments?.getLong("mediaFileId")?.takeIf { it > 0 },
                    onFullscreenChanged = { playerFullscreen = it },
                    onBack = { navController.popBackStack() },
                )
            }
            composable(
                route = "details/{mediaFileId}",
                arguments = listOf(navArgument("mediaFileId") { type = NavType.LongType }),
            ) { entry ->
                MediaDetailsScreen(
                    mediaFileId = entry.arguments?.getLong("mediaFileId") ?: -1L,
                    onPlay = { openPlayer(it.contentUri, it.displayName, it.id) },
                    onBack = { navController.popBackStack() },
                )
            }
        }
    }
}

@Composable
private fun MainTopBar(
    onOpenSettings: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenSync: () -> Unit,
    onOpenNetworkStream: () -> Unit,
    onOpenParty: () -> Unit,
    isRefreshing: Boolean,
    refreshFailed: Boolean,
    refreshStage: String?,
    updateState: UpdateUiState,
    onUpdateClick: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    var wasRefreshing by remember { mutableStateOf(false) }
    var showDone by remember { mutableStateOf(false) }
    LaunchedEffect(isRefreshing) {
        if (isRefreshing) {
            wasRefreshing = true
            showDone = false
        } else if (wasRefreshing) {
            wasRefreshing = false
            showDone = !refreshFailed
            delay(2_000)
            showDone = false
        }
    }
    val mirrorContext = LocalContext.current
    Surface(color = Color.Transparent, contentColor = EsperColors.Text) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                )
                .esperTopBar(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    painter = painterResource(R.drawable.esper_brand_logo),
                    contentDescription = "Esper logo",
                    modifier = Modifier.size(28.dp),
                    contentScale = ContentScale.Fit,
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    "ESPER",
                    color = EsperColors.Cyan,
                    fontWeight = FontWeight.Bold,
                    style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                    letterSpacing = 2.sp,
                )
                Spacer(Modifier.weight(1f))
                if (isRefreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier.padding(end = 12.dp).size(18.dp),
                        color = EsperColors.Cyan,
                        strokeWidth = 2.dp,
                    )
                } else if (showDone) {
                    EsperIcon(
                        EsperGlyph.CHECK,
                        "Refresh finished",
                        Modifier.padding(end = 12.dp).size(18.dp),
                        EsperColors.Cyan,
                    )
                }
                if (updateState.stage in setOf(
                        UpdateStage.AVAILABLE,
                        UpdateStage.DOWNLOADING,
                        UpdateStage.DOWNLOAD_FAILED,
                        UpdateStage.READY,
                    )
                ) {
                    IconButton(
                        onClick = onUpdateClick,
                        enabled = updateState.stage != UpdateStage.DOWNLOADING,
                    ) {
                        if (!EsperThemeStore.legacy) {
                            GlitchDownloadIcon(
                                label = when (updateState.stage) {
                                    UpdateStage.READY -> "Install update"
                                    UpdateStage.DOWNLOAD_FAILED -> "Retry update download"
                                    else -> "Download update"
                                },
                                progress = (updateState.progress ?: 0) / 100f,
                                downloading = updateState.stage == UpdateStage.DOWNLOADING,
                                ready = updateState.stage == UpdateStage.READY,
                                failed = updateState.stage == UpdateStage.DOWNLOAD_FAILED,
                            )
                        } else if (updateState.stage == UpdateStage.DOWNLOADING) {
                            val progress by animateFloatAsState(
                                targetValue = (updateState.progress ?: 0).coerceIn(0, 100) / 100f,
                                label = "Update download progress",
                            )
                            CircularProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.size(20.dp),
                                color = EsperColors.Violet,
                                trackColor = EsperColors.Muted.copy(alpha = 0.25f),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            EsperIcon(
                                EsperGlyph.DOWNLOAD,
                                when (updateState.stage) {
                                    UpdateStage.READY -> "Install update"
                                    UpdateStage.DOWNLOAD_FAILED -> "Retry update download"
                                    else -> "Download update"
                                },
                                Modifier.size(24.dp),
                                when (updateState.stage) {
                                    UpdateStage.READY -> EsperColors.Cyan
                                    UpdateStage.DOWNLOAD_FAILED -> EsperColors.Error
                                    else -> EsperColors.Muted
                                },
                            )
                        }
                    }
                }
                Box {
                    IconButton(
                        onClick = { expanded = true },
                        modifier = if (EsperThemeStore.legacy) Modifier else Modifier.esperGlass(RoundedCornerShape(14.dp)),
                    ) {
                        EsperIcon(EsperGlyph.MENU, "Open navigation menu", Modifier.size(24.dp), EsperColors.Cyan)
                    }
                    DropdownMenu(
                        expanded = expanded,
                        onDismissRequest = { expanded = false },
                        shape = RoundedCornerShape(18.dp),
                        containerColor = EsperGlass.Menu,
                        tonalElevation = 0.dp,
                        shadowElevation = 0.dp,
                        border = BorderStroke(1.dp, EsperGlass.Edge),
                    ) {
                        DropdownMenuItem(
                            text = { Text("Library") },
                            leadingIcon = {
                                EsperIcon(EsperGlyph.LIBRARY, null, Modifier.size(20.dp), EsperColors.Cyan)
                            },
                            onClick = {
                                expanded = false
                                onOpenLibrary()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Settings") },
                            leadingIcon = {
                                EsperIcon(EsperGlyph.SETTINGS, null, Modifier.size(20.dp), EsperColors.Cyan)
                            },
                            onClick = {
                                expanded = false
                                onOpenSettings()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Sync") },
                            leadingIcon = {
                                EsperIcon(EsperGlyph.SYNC, null, Modifier.size(20.dp), EsperColors.Violet)
                            },
                            onClick = {
                                expanded = false
                                onOpenSync()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Stream") },
                            leadingIcon = {
                                EsperIcon(EsperGlyph.TV, null, Modifier.size(20.dp), EsperColors.Cyan)
                            },
                            onClick = {
                                expanded = false
                                onOpenNetworkStream()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Party") },
                            leadingIcon = {
                                EsperIcon(EsperGlyph.MOVIE, null, Modifier.size(20.dp), EsperColors.Violet)
                            },
                            onClick = {
                                expanded = false
                                onOpenParty()
                            },
                        )
                    }
                }
            }
        }
    }
}

