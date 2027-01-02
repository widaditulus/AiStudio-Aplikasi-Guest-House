package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Apartment
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.local.KtpQueueDatabase
import com.example.data.local.TransactionOutboxDatabase
import com.example.data.model.ActiveRoleSession
import com.example.data.model.PropertyCatalog
import com.example.data.remote.FirestoreProvider
import com.example.data.repository.LivingOpsRepository
import com.example.data.sync.NetworkSyncMonitor
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOutFromGoogle
import com.example.ui.components.NetworkStatusBadge
import com.example.ui.components.TransactionReceiptDialog
import com.example.ui.screens.OwnerManagementScreen
import com.example.ui.screens.ReservationsScreen
import com.example.ui.screens.RolePinGateScreen
import com.example.ui.screens.RoomBoardScreen
import com.example.ui.screens.TransactionsAndCashScreen
import com.example.ui.screens.WorkspaceOnboardingScreen
import com.example.ui.theme.LivingOpsTheme
import com.example.viewmodel.LivingOpsViewModel
import com.example.viewmodel.UiState
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

const val ROUTE_ROOMS = "rooms_board"
const val ROUTE_RESERVATIONS = "reservations"
const val ROUTE_TRANSACTIONS = "transactions_cash"
const val ROUTE_OWNER_ADMIN = "owner_admin"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LivingOpsTheme {
                AppContent()
            }
        }
    }
}

@Composable
fun AppContent() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        key(user.uid) {
            AuthenticatedLivingOpsApp(
                currentUserId = user.uid,
                userDisplayName = user.displayName ?: user.email.orEmpty()
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedLivingOpsApp(
    currentUserId: String,
    userDisplayName: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val syncMonitor = remember(context) {
        val dao = KtpQueueDatabase.getInstance(context).ktpPhotoDao()
        NetworkSyncMonitor(context.applicationContext, dao)
    }
    DisposableEffect(syncMonitor) {
        onDispose { syncMonitor.unregister() }
    }

    val viewModel: LivingOpsViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val db = FirestoreProvider.getInstance(app)
                val dao = KtpQueueDatabase.getInstance(app).ktpPhotoDao()
                val outboxDao = TransactionOutboxDatabase.getInstance(app).outboxDao()
                val repo = LivingOpsRepository(db, dao, syncMonitor, transactionOutboxDao = outboxDao)
                LivingOpsViewModel(repo, syncMonitor, currentUserId)
            }
        }
    )

    val workspacesState by viewModel.workspacesState.collectAsStateWithLifecycle()
    val activeWorkspace by viewModel.activeWorkspace.collectAsStateWithLifecycle()
    val roomsState by viewModel.roomsState.collectAsStateWithLifecycle()
    val staffState by viewModel.staffState.collectAsStateWithLifecycle()
    val transactionsState by viewModel.transactionsState.collectAsStateWithLifecycle()
    val pettyCashState by viewModel.pettyCashState.collectAsStateWithLifecycle()
    val auditLogsState by viewModel.auditLogsState.collectAsStateWithLifecycle()
    val reservationsState by viewModel.reservationsState.collectAsStateWithLifecycle()
    val financialSummary by viewModel.financialSummary.collectAsStateWithLifecycle()

    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val isSyncingKtp by viewModel.isSyncingKtp.collectAsStateWithLifecycle()
    val pendingKtpCount by viewModel.pendingKtpCount.collectAsStateWithLifecycle()
    val roleSession by viewModel.roleSession.collectAsStateWithLifecycle()
    val forcedLogoutNotice by viewModel.forcedLogoutNotice.collectAsStateWithLifecycle()
    val lastCompletedTx by viewModel.lastCompletedTransaction.collectAsStateWithLifecycle()
    val uiMessage by viewModel.uiMessage.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(uiMessage) {
        if (!uiMessage.isNullOrBlank()) {
            snackbarHostState.showSnackbar(uiMessage!!)
            viewModel.clearMessage()
        }
    }

    when (val wsState = workspacesState) {
        UiState.Loading -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        is UiState.Error -> {
            Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Gagal memuat workspace", style = MaterialTheme.typography.titleMedium)
                    Text(wsState.message, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        is UiState.Success -> {
            val ws = activeWorkspace
            if (ws == null) {
                WorkspaceOnboardingScreen(
                    defaultOwnerName = userDisplayName,
                    isBusy = isBusy,
                    isOnline = isOnline,
                    onCreateWorkspace = viewModel::createOwnerWorkspace,
                    onJoinWorkspace = viewModel::joinWorkspace,
                    onSignOutGoogle = {
                        signOutFromGoogle(credentialManager, scope)
                    }
                )
            } else {
                val activeSession = roleSession
                val staffList = (staffState as? UiState.Success)?.data.orEmpty()

                if (activeSession == null) {
                    RolePinGateScreen(
                        workspace = ws,
                        staffList = staffList,
                        isOnline = isOnline,
                        pendingKtpCount = pendingKtpCount,
                        isSyncingKtp = isSyncingKtp,
                        forcedLogoutNotice = forcedLogoutNotice,
                        onDismissForcedNotice = viewModel::dismissForcedLogoutNotice,
                        onLoginOwner = viewModel::loginAsOwner,
                        onLoginStaff = viewModel::loginAsStaff,
                        onJoinAnotherWorkspace = viewModel::joinWorkspace,
                        onSignOutGoogle = {
                            signOutFromGoogle(credentialManager, scope)
                        }
                    )
                } else {
                    BackHandler {
                        viewModel.lockRoleSession()
                    }

                    val navController = rememberNavController()
                    val backStackEntry by navController.currentBackStackEntryAsState()
                    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_ROOMS
                    val isOwner = activeSession is ActiveRoleSession.Owner

                    val rooms = (roomsState as? UiState.Success)?.data.orEmpty()
                    val transactions = (transactionsState as? UiState.Success)?.data.orEmpty()
                    val pettyCash = (pettyCashState as? UiState.Success)?.data.orEmpty()
                    val auditLogs = (auditLogsState as? UiState.Success)?.data.orEmpty()
                    val reservations = (reservationsState as? UiState.Success)?.data.orEmpty()

                    val subtitle = when (activeSession) {
                        is ActiveRoleSession.Owner -> "Owner • ${activeSession.ownerName}"
                        is ActiveRoleSession.Staff -> {
                            val branchName = PropertyCatalog.branchById(activeSession.staff.assignedPropertyId).name
                            "${activeSession.staff.name} • $branchName"
                        }
                    }

                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val useRail = maxWidth >= 700.dp

                        Scaffold(
                            contentWindowInsets = WindowInsets.safeDrawing,
                            snackbarHost = { SnackbarHost(snackbarHostState) },
                            topBar = {
                                TopAppBar(
                                    colors = TopAppBarDefaults.topAppBarColors(
                                        containerColor = MaterialTheme.colorScheme.surface
                                    ),
                                    navigationIcon = {
                                        IconButton(
                                            onClick = {
                                                if (currentRoute != ROUTE_ROOMS) {
                                                    val popped = navController.popBackStack(ROUTE_ROOMS, inclusive = false)
                                                    if (!popped) {
                                                        navController.navigate(ROUTE_ROOMS) {
                                                            popUpTo(ROUTE_ROOMS) { inclusive = true }
                                                            launchSingleTop = true
                                                        }
                                                    }
                                                } else {
                                                    viewModel.lockRoleSession()
                                                }
                                            },
                                            modifier = Modifier.testTag("top_bar_back_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                                contentDescription = if (currentRoute != ROUTE_ROOMS) {
                                                    "Kembali ke Papan Kamar"
                                                } else {
                                                    "Kembali ke Pilih Peran"
                                                }
                                            )
                                        }
                                    },
                                    title = {
                                        Column {
                                            Text("LivingOps", style = MaterialTheme.typography.titleLarge)
                                            Text(
                                                subtitle,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    },
                                    actions = {
                                        NetworkStatusBadge(
                                            isOnline = isOnline,
                                            pendingKtpCount = pendingKtpCount,
                                            isSyncingKtp = isSyncingKtp,
                                            onClick = viewModel::retryKtpSync
                                        )
                                        IconButton(
                                            onClick = viewModel::lockRoleSession,
                                            modifier = Modifier.testTag("lock_role_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Lock,
                                                contentDescription = "Kunci / Ganti Peran"
                                            )
                                        }
                                    }
                                )
                            },
                            bottomBar = {
                                if (!useRail) {
                                    NavigationBar {
                                        NavigationBarItem(
                                            selected = currentRoute == ROUTE_ROOMS,
                                            onClick = {
                                                navController.navigate(ROUTE_ROOMS) {
                                                    popUpTo(ROUTE_ROOMS) { saveState = true }
                                                    launchSingleTop = true
                                                    restoreState = true
                                                }
                                            },
                                            icon = { Icon(Icons.Filled.Apartment, contentDescription = "Kamar") },
                                            label = { Text("Kamar") }
                                        )
                                        NavigationBarItem(
                                            selected = currentRoute == ROUTE_RESERVATIONS,
                                            onClick = {
                                                navController.navigate(ROUTE_RESERVATIONS) {
                                                    popUpTo(ROUTE_ROOMS) { saveState = true }
                                                    launchSingleTop = true
                                                    restoreState = true
                                                }
                                            },
                                            icon = { Icon(Icons.Filled.EventAvailable, contentDescription = "Booking") },
                                            label = { Text("Booking") }
                                        )
                                        NavigationBarItem(
                                            selected = currentRoute == ROUTE_TRANSACTIONS,
                                            onClick = {
                                                navController.navigate(ROUTE_TRANSACTIONS) {
                                                    popUpTo(ROUTE_ROOMS) { saveState = true }
                                                    launchSingleTop = true
                                                    restoreState = true
                                                }
                                            },
                                            icon = { Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = "Transaksi") },
                                            label = { Text("Kas") }
                                        )
                                        if (isOwner) {
                                            NavigationBarItem(
                                                selected = currentRoute == ROUTE_OWNER_ADMIN,
                                                onClick = {
                                                    navController.navigate(ROUTE_OWNER_ADMIN) {
                                                        popUpTo(ROUTE_ROOMS) { saveState = true }
                                                        launchSingleTop = true
                                                        restoreState = true
                                                    }
                                                },
                                                icon = { Icon(Icons.Filled.AdminPanelSettings, contentDescription = "Owner") },
                                                label = { Text("Owner") }
                                            )
                                        }
                                    }
                                }
                            }
                        ) { innerPadding ->
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding)
                            ) {
                                if (useRail) {
                                    NavigationRail(modifier = Modifier.fillMaxHeight()) {
                                        Spacer(modifier = Modifier.weight(0.1f))
                                        NavigationRailItem(
                                            selected = currentRoute == ROUTE_ROOMS,
                                            onClick = {
                                                navController.navigate(ROUTE_ROOMS) {
                                                    popUpTo(ROUTE_ROOMS) { saveState = true }
                                                    launchSingleTop = true
                                                    restoreState = true
                                                }
                                            },
                                            icon = { Icon(Icons.Filled.Apartment, contentDescription = "Kamar") },
                                            label = { Text("Kamar") }
                                        )
                                        NavigationRailItem(
                                            selected = currentRoute == ROUTE_RESERVATIONS,
                                            onClick = {
                                                navController.navigate(ROUTE_RESERVATIONS) {
                                                    popUpTo(ROUTE_ROOMS) { saveState = true }
                                                    launchSingleTop = true
                                                    restoreState = true
                                                }
                                            },
                                            icon = { Icon(Icons.Filled.EventAvailable, contentDescription = "Booking") },
                                            label = { Text("Booking") }
                                        )
                                        NavigationRailItem(
                                            selected = currentRoute == ROUTE_TRANSACTIONS,
                                            onClick = {
                                                navController.navigate(ROUTE_TRANSACTIONS) {
                                                    popUpTo(ROUTE_ROOMS) { saveState = true }
                                                    launchSingleTop = true
                                                    restoreState = true
                                                }
                                            },
                                            icon = { Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = "Kas & Nota") },
                                            label = { Text("Kas") }
                                        )
                                        if (isOwner) {
                                            NavigationRailItem(
                                                selected = currentRoute == ROUTE_OWNER_ADMIN,
                                                onClick = {
                                                    navController.navigate(ROUTE_OWNER_ADMIN) {
                                                        popUpTo(ROUTE_ROOMS) { saveState = true }
                                                        launchSingleTop = true
                                                        restoreState = true
                                                    }
                                                },
                                                icon = { Icon(Icons.Filled.AdminPanelSettings, contentDescription = "Owner") },
                                                label = { Text("Owner") }
                                            )
                                        }
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }

                                NavHost(
                                    navController = navController,
                                    startDestination = ROUTE_ROOMS,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    composable(ROUTE_ROOMS) {
                                        RoomBoardScreen(
                                            rooms = rooms,
                                            transactions = transactions,
                                            reservations = reservations,
                                            roleSession = activeSession,
                                            onSubmitTransaction = { room, txType, pkg, count, name, phone, emName, emPhone, dep, disc, authBy, pay, ktpUri ->
                                                viewModel.submitRoomTransaction(
                                                    context = context,
                                                    room = room,
                                                    txType = txType,
                                                    packageType = pkg,
                                                    durationCount = count,
                                                    guestName = name,
                                                    guestPhone = phone,
                                                    emergencyContactName = emName,
                                                    emergencyContactPhone = emPhone,
                                                    depositAmount = dep,
                                                    discountAmount = disc,
                                                    discountAuthorizedBy = authBy,
                                                    paymentMethod = pay,
                                                    ktpImageUri = ktpUri
                                                )
                                            },
                                            onCheckOutRoom = viewModel::checkOutRoom,
                                            onMarkRoomStatus = viewModel::markRoomStatus,
                                            onReprintTransaction = viewModel::showTransactionReceipt,
                                            onCheckReservationConflict = viewModel::checkReservationConflict,
                                            onCreateReservationForRoom = { room, pkg, count, channel, name, phone, checkInMillis, dpAmt, dpMethod, notes ->
                                                viewModel.createReservation(
                                                    room = room,
                                                    packageType = pkg,
                                                    durationCount = count,
                                                    bookingChannel = channel,
                                                    guestName = name,
                                                    guestPhone = phone,
                                                    checkInDateMillis = checkInMillis,
                                                    downPaymentAmount = dpAmt,
                                                    downPaymentMethod = dpMethod,
                                                    notes = notes
                                                )
                                            },
                                            onVerifyOwnerPin = viewModel::verifyOwnerPin
                                        )
                                    }
                                    composable(ROUTE_RESERVATIONS) {
                                        ReservationsScreen(
                                            reservations = reservations,
                                            rooms = rooms,
                                            transactions = transactions,
                                            roleSession = activeSession,
                                            onCheckConflict = viewModel::checkReservationConflict,
                                            onCreateReservation = { room, pkg, count, channel, name, phone, checkInMillis, dpAmt, dpMethod, notes ->
                                                viewModel.createReservation(
                                                    room = room,
                                                    packageType = pkg,
                                                    durationCount = count,
                                                    bookingChannel = channel,
                                                    guestName = name,
                                                    guestPhone = phone,
                                                    checkInDateMillis = checkInMillis,
                                                    downPaymentAmount = dpAmt,
                                                    downPaymentMethod = dpMethod,
                                                    notes = notes
                                                )
                                            },
                                            onCheckInFromReservation = { room, rsv, payMethod, ktpUri ->
                                                val txType = if (room.propertyId == PropertyCatalog.PROPERTY_IJEN) {
                                                    com.example.data.model.TxType.KOS_PAYMENT
                                                } else {
                                                    com.example.data.model.TxType.CHECK_IN
                                                }
                                                viewModel.submitRoomTransaction(
                                                    context = context,
                                                    room = room,
                                                    txType = txType,
                                                    packageType = com.example.data.model.PackageType.fromRaw(rsv.packageType),
                                                    durationCount = rsv.durationCount,
                                                    guestName = rsv.guestName,
                                                    guestPhone = rsv.guestPhone,
                                                    emergencyContactName = "",
                                                    emergencyContactPhone = "",
                                                    depositAmount = 0L,
                                                    discountAmount = 0L,
                                                    discountAuthorizedBy = "",
                                                    paymentMethod = payMethod,
                                                    ktpImageUri = ktpUri,
                                                    linkedReservation = rsv
                                                )
                                            },
                                            onUpdateReservationStatus = viewModel::updateReservationStatus,
                                            onShowDpReceipt = viewModel::showTransactionReceipt
                                        )
                                    }
                                    composable(ROUTE_TRANSACTIONS) {
                                        TransactionsAndCashScreen(
                                            transactions = transactions,
                                            pettyCash = pettyCash,
                                            staffList = staffList,
                                            roleSession = activeSession,
                                            onShowReceipt = viewModel::showTransactionReceipt,
                                            onVoidTransaction = viewModel::voidTransaction,
                                            onAddPettyCash = viewModel::addPettyCash,
                                            onPerformShiftHandover = viewModel::performShiftHandover,
                                            onVerifyOwnerPin = viewModel::verifyOwnerPin
                                        )
                                    }
                                    composable(ROUTE_OWNER_ADMIN) {
                                        if (isOwner) {
                                            OwnerManagementScreen(
                                                workspace = ws,
                                                rooms = rooms,
                                                staffList = staffList,
                                                transactions = transactions,
                                                pettyCash = pettyCash,
                                                auditLogs = auditLogs,
                                                financialSummary = financialSummary,
                                                onSyncDeviceAccess = viewModel::syncMemberAccessToAllDevices,
                                                onUpdateSingleRoomRate = viewModel::updateSingleRoomRate,
                                                onUpdateBulkRoomRate = viewModel::updateBulkRoomTypeRates,
                                                onAddStaff = viewModel::addStaff,
                                                onEditStaff = viewModel::updateStaffProfile,
                                                onSetStaffActive = viewModel::setStaffActiveStatus
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    lastCompletedTx?.let { tx ->
                        TransactionReceiptDialog(
                            transaction = tx,
                            onDismiss = viewModel::clearLastTransaction
                        )
                    }
                }
            }
        }
    }
}
