package com.dozelix.flotador

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.dozelix.flotador.data.LocalWifiConfigStore
import com.dozelix.flotador.data.UserTankRepository
import com.dozelix.flotador.data.attemptAutoSignIn
import com.dozelix.flotador.data.authStateFlow
import com.dozelix.flotador.data.local.FlotadorDatabase
import com.dozelix.flotador.data.local.TelemetrySyncRepository
import com.dozelix.flotador.data.signOutWithCleanup
import com.dozelix.flotador.ui.AuthScreen
import com.dozelix.flotador.ui.MonitorScreen
import com.dozelix.flotador.ui.OnboardingScreen
import com.dozelix.flotador.ui.theme.FlotadorTheme
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        setContent {
            FlotadorTheme {
                AppNavigation()
            }
        }
    }
}

@Composable
private fun FirebaseConfigMissingScreen() {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Rounded.WarningAmber,
            contentDescription = null,
            modifier = Modifier.size(48.dp)
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = "Firebase no está configurado",
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Agrega app/google-services.json y vuelve a compilar para habilitar " +
                "el inicio de sesión y la sincronización en la nube.",
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun AppNavigation() {
    val context = LocalContext.current
    if (FirebaseApp.getApps(context).isEmpty()) {
        FirebaseConfigMissingScreen()
        return
    }
    val auth = Firebase.auth
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val currentUser by auth.authStateFlow()
        .collectAsStateWithLifecycle(initialValue = auth.currentUser)

    var autoSignInAttempted by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!autoSignInAttempted) {
            autoSignInAttempted = true
            if (auth.currentUser == null) {
                attemptAutoSignIn(
                    context = context,
                    credentialManager = credentialManager,
                    onAuthSuccess = {},
                    onUnauthenticated = {},
                    scope = scope
                )
            }
        }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            AuthenticatedFlow(
                currentUserId = user.uid,
                initialDisplayName = user.displayName.orEmpty(),
                credentialManager = credentialManager
            )
        }
    }
}

@Composable
private fun AuthenticatedFlow(
    currentUserId: String,
    initialDisplayName: String,
    credentialManager: CredentialManager
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val viewModel: MonitorViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                val userTankRepo = UserTankRepository(db)
                val roomDao = FlotadorDatabase.getInstance(app).flotadorDao()
                val telemetrySyncRepo = TelemetrySyncRepository(
                    dao = roomDao,
                    db = db,
                    userTankRepository = userTankRepo
                )
                MonitorViewModel(
                    userTankRepository = userTankRepo,
                    telemetrySyncRepository = telemetrySyncRepo,
                    currentUserId = currentUserId,
                    networkMonitor = LocalNetworkMonitor(app),
                    notifier = NivelNotifier(app),
                    wifiConfigStore = LocalWifiConfigStore(app),
                    permissionChecker = PermissionChecker(app)
                )
            }
        }
    )

    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val recentReadings by viewModel.recentReadings.collectAsStateWithLifecycle()
    val recentCommands by viewModel.recentCommands.collectAsStateWithLifecycle()
    val pendingSyncCount by viewModel.pendingSyncCount.collectAsStateWithLifecycle()

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.onPermissionsRequested()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val performSignOut: () -> Unit = {
        signOutWithCleanup(
            credentialManager = credentialManager,
            scope = scope,
            onBeforeSignOut = { viewModel.stopLink() }
        )
    }

    when (val pState = profileState) {
        is ProfileState.Loading -> {
            LoadingScaffold(message = stringResource(R.string.profile_loading))
        }
        is ProfileState.NeedsOnboarding -> {
            OnboardingScreen(
                initialDisplayName = initialDisplayName,
                isSaving = uiState.isSavingOnboarding,
                errorMessage = uiState.onboardingError,
                onCompleteOnboarding = { displayName, tankName ->
                    viewModel.completeOnboarding(displayName, tankName)
                },
                onSwitchAccount = performSignOut
            )
        }
        is ProfileState.Ready -> {
            MonitorScreen(
                profile = pState.profile,
                uiState = uiState,
                recentReadings = recentReadings,
                recentCommands = recentCommands,
                pendingSyncCount = pendingSyncCount,
                onRequestPermissions = {
                    permissionLauncher.launch(Permissions.runtime)
                },
                onOpenSettings = {
                    val intent = Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null)
                    )
                    context.startActivity(intent)
                },
                onCopyText = { label, text ->
                    val clipboard =
                        context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
                },
                onSaveWifiConfig = { ssid, hostOverride, useCustomHost, port, hmacSecret ->
                    viewModel.saveWifiConfig(ssid, hostOverride, useCustomHost, port, hmacSecret)
                },
                onResetWifiConfig = {
                    viewModel.resetWifiConfig()
                },
                onSendLedMode = { mode -> viewModel.sendLedMode(mode) },
                onSendTelemetryInterval = { intervalMs -> viewModel.sendTelemetryInterval(intervalMs) },
                onSendPing = { viewModel.sendPing() },
                onSendCustomTestCommand = { cmd, value -> viewModel.sendRawTestCommand(cmd, value) },
                onSyncNow = { viewModel.triggerPendingSync() },
                onSignOut = performSignOut
            )
        }
        is ProfileState.Error -> {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    ElevatedCard(
                        modifier = Modifier
                            .widthIn(max = 480.dp)
                            .fillMaxWidth(),
                        colors = CardDefaults.elevatedCardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(32.dp)
                            )
                            Text(
                                text = pState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center
                            )
                            Button(
                                onClick = { viewModel.retryProfile() },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                            ) {
                                Text(stringResource(R.string.profile_retry))
                            }
                            OutlinedButton(
                                onClick = performSignOut,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                            ) {
                                Text(stringResource(R.string.sign_out_label))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LoadingScaffold(message: String) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CircularProgressIndicator()
                Spacer(Modifier.height(4.dp))
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
