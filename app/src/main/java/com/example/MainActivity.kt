package com.example

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.signOut
import com.example.data.model.MainDestination
import com.example.data.model.UiState
import com.example.data.remote.LeadRepository
import com.example.data.util.BusinessUtils
import com.example.firebase.configureAppCheck
import com.example.ui.MainViewModel
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.BuildWebsiteScreen
import com.example.ui.screens.BusinessListScreen
import com.example.ui.screens.FindClientsScreen
import com.example.ui.screens.SavedLeadsScreen
import com.example.ui.screens.WriteMessageScreen
import com.example.ui.theme.ClientFinderTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before any UI or Firebase calls.
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            ClientFinderTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    ClientFinderRoot()
                }
            }
        }
    }
}

@Composable
fun ClientFinderRoot() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose {
            Firebase.auth.removeAuthStateListener(listener)
        }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            onAuthSuccess = {
                currentUser = Firebase.auth.currentUser
            }
        )
    } else {
        key(user.uid) {
            ClientFinderApp(
                currentUserId = user.uid,
                userEmail = user.email
            )
        }
    }
}

@Composable
private fun ClientFinderApp(
    currentUserId: String,
    userEmail: String?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: MainViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val db = FirebaseFirestore.getInstance(
                    context.applicationContext.getString(R.string.firestore_database_id)
                )
                MainViewModel(
                    userId = currentUserId,
                    leadRepository = LeadRepository(db)
                )
            }
        }
    )

    val destination by viewModel.currentDestination.collectAsStateWithLifecycle()
    val cityInput by viewModel.cityInput.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
    val radiusMeters by viewModel.radiusMeters.collectAsStateWithLifecycle()
    val searchState by viewModel.searchState.collectAsStateWithLifecycle()
    val listFilter by viewModel.listFilter.collectAsStateWithLifecycle()
    val savedFilter by viewModel.savedFilter.collectAsStateWithLifecycle()
    val savedLeadsState by viewModel.savedLeadsState.collectAsStateWithLifecycle()
    val selectedBusiness by viewModel.selectedBusiness.collectAsStateWithLifecycle()
    val outreachMessage by viewModel.outreachMessage.collectAsStateWithLifecycle()
    val outreachTone by viewModel.outreachTone.collectAsStateWithLifecycle()
    val messageGenState by viewModel.messageGenState.collectAsStateWithLifecycle()
    val websiteRequirements by viewModel.websiteRequirements.collectAsStateWithLifecycle()
    val websiteGenState by viewModel.websiteGenState.collectAsStateWithLifecycle()
    val websiteCharCount by viewModel.websiteCharCount.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) {
        viewModel.toastEvents.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val savedLeads = (savedLeadsState as? UiState.Success)?.data.orEmpty()
    val savedLeadsMap = remember(savedLeads) {
        savedLeads.associateBy { it.osmKey }
    }

    val showTopLevelChrome = destination == MainDestination.FIND || destination == MainDestination.SAVED

    fun openExternalUrl(url: String, errorText: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            context.startActivity(intent)
        } catch (_: Exception) {
            viewModel.emitToast(errorText)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp && showTopLevelChrome

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = {
                SnackbarHost(hostState = snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = MaterialTheme.colorScheme.inverseSurface,
                        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                        shape = MaterialTheme.shapes.extraLarge
                    )
                }
            },
            bottomBar = {
                if (showTopLevelChrome && !useNavRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                    ) {
                        NavigationBarItem(
                            selected = destination == MainDestination.FIND,
                            onClick = { viewModel.selectTopLevelTab(MainDestination.FIND) },
                            icon = {
                                Icon(
                                    imageVector = if (destination == MainDestination.FIND) Icons.Filled.Search else Icons.Outlined.Search,
                                    contentDescription = null
                                )
                            },
                            label = { Text(stringResource(R.string.tab_find)) },
                            modifier = Modifier.testTag("nav_tab_find")
                        )
                        NavigationBarItem(
                            selected = destination == MainDestination.SAVED,
                            onClick = { viewModel.selectTopLevelTab(MainDestination.SAVED) },
                            icon = {
                                BadgedBox(
                                    badge = {
                                        if (savedLeads.isNotEmpty()) {
                                            Badge {
                                                Text(savedLeads.size.toString())
                                            }
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (destination == MainDestination.SAVED) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                                        contentDescription = null
                                    )
                                }
                            },
                            label = { Text(stringResource(R.string.tab_saved)) },
                            modifier = Modifier.testTag("nav_tab_saved")
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                    ) {
                        NavigationRailItem(
                            selected = destination == MainDestination.FIND,
                            onClick = { viewModel.selectTopLevelTab(MainDestination.FIND) },
                            icon = {
                                Icon(
                                    imageVector = if (destination == MainDestination.FIND) Icons.Filled.Search else Icons.Outlined.Search,
                                    contentDescription = null
                                )
                            },
                            label = { Text(stringResource(R.string.tab_find)) }
                        )
                        NavigationRailItem(
                            selected = destination == MainDestination.SAVED,
                            onClick = { viewModel.selectTopLevelTab(MainDestination.SAVED) },
                            icon = {
                                BadgedBox(
                                    badge = {
                                        if (savedLeads.isNotEmpty()) {
                                            Badge { Text(savedLeads.size.toString()) }
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (destination == MainDestination.SAVED) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                                        contentDescription = null
                                    )
                                }
                            },
                            label = { Text(stringResource(R.string.tab_saved)) }
                        )
                    }
                }

                when (destination) {
                    MainDestination.AUTH -> {
                        // Handled at ClientFinderRoot level
                    }

                    MainDestination.FIND -> {
                        FindClientsScreen(
                            cityInput = cityInput,
                            selectedCategory = selectedCategory,
                            radiusMeters = radiusMeters,
                            userEmail = userEmail,
                            onCityChange = viewModel::updateCityInput,
                            onCategoryChange = viewModel::updateCategory,
                            onRadiusChange = viewModel::updateRadius,
                            onSearchClick = viewModel::searchClients,
                            onSignOut = {
                                signOut(
                                    credentialManager = credentialManager,
                                    scope = scope
                                )
                            }
                        )
                    }

                    MainDestination.RESULTS -> {
                        BusinessListScreen(
                            cityLabel = cityInput,
                            category = selectedCategory,
                            searchState = searchState,
                            activeFilter = listFilter,
                            savedLeadsMap = savedLeadsMap,
                            onFilterChange = viewModel::updateListFilter,
                            onRetry = viewModel::searchClients,
                            onBack = viewModel::navigateBack,
                            onWriteMessage = { business ->
                                viewModel.openWriteMessage(business)
                            },
                            onToggleSave = { business, isCurrentlySaved ->
                                if (isCurrentlySaved) {
                                    viewModel.deleteLead(business.osmKey)
                                } else {
                                    viewModel.saveLead(business)
                                }
                            },
                            onOpenMap = { business ->
                                openExternalUrl(
                                    url = BusinessUtils.buildOsmMapUrl(business.latitude, business.longitude),
                                    errorText = "No map app or browser available."
                                )
                            }
                        )
                    }

                    MainDestination.SAVED -> {
                        SavedLeadsScreen(
                            leadsState = savedLeadsState,
                            activeStatusFilter = savedFilter,
                            onFilterChange = viewModel::updateSavedFilter,
                            onWriteMessage = { business -> viewModel.openWriteMessage(business) },
                            onBuildWebsite = { business -> viewModel.openBuildWebsite(business) },
                            onDeleteLead = viewModel::deleteLead,
                            onGoFind = { viewModel.selectTopLevelTab(MainDestination.FIND) }
                        )
                    }

                    MainDestination.WRITE_MESSAGE -> {
                        val business = selectedBusiness
                        if (business == null) {
                            LaunchedEffect(Unit) { viewModel.navigateBack() }
                        } else {
                            WriteMessageScreen(
                                business = business,
                                currentStatus = savedLeadsMap[business.osmKey]?.parsedStatus(),
                                messageText = outreachMessage,
                                selectedTone = outreachTone,
                                generationState = messageGenState,
                                onMessageChange = viewModel::updateOutreachMessage,
                                onToneChange = viewModel::updateOutreachTone,
                                onRegenerateMessage = viewModel::generateOutreachMessage,
                                onStatusChange = { status -> viewModel.updateStatusForLead(business, status) },
                                onSendWhatsApp = { url ->
                                    viewModel.markSentOnWhatsApp(business, outreachMessage)
                                    openExternalUrl(url, "Could not open WhatsApp link.")
                                },
                                onBuildWebsite = { viewModel.openBuildWebsite(business) },
                                onSaveManualPhone = viewModel::saveManualPhoneForSelected,
                                onNotify = viewModel::emitToast,
                                onBack = viewModel::navigateBack
                            )
                        }
                    }

                    MainDestination.BUILD_WEBSITE -> {
                        val business = selectedBusiness
                        if (business == null) {
                            LaunchedEffect(Unit) { viewModel.navigateBack() }
                        } else {
                            BuildWebsiteScreen(
                                business = business,
                                requirements = websiteRequirements,
                                generationState = websiteGenState,
                                streamedCharCount = websiteCharCount,
                                onTaglineChange = viewModel::updateWebsiteTagline,
                                onServicesChange = viewModel::updateWebsiteServices,
                                onExtraNotesChange = viewModel::updateWebsiteExtraNotes,
                                onThemeChange = viewModel::updateWebsiteTheme,
                                onGenerateHtml = viewModel::generateWebsiteHtml,
                                onNotify = viewModel::emitToast,
                                onBack = viewModel::navigateBack
                            )
                        }
                    }
                }
            }
        }
    }
}
