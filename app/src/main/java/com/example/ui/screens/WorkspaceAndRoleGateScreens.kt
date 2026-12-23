package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Apartment
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.model.PropertyCatalog
import com.example.data.model.StaffMember
import com.example.data.model.Workspace
import com.example.ui.components.NetworkStatusBadge
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StatusRed
import com.example.ui.theme.StatusRedContainer

@Composable
fun WorkspaceOnboardingScreen(
    defaultOwnerName: String,
    isBusy: Boolean,
    isOnline: Boolean,
    onCreateWorkspace: (ownerName: String, ownerPin: String) -> Unit,
    onJoinWorkspace: (inviteCode: String) -> Unit,
    onSignOutGoogle: () -> Unit
) {
    var modeIndex by remember { mutableIntStateOf(0) }
    var ownerName by remember { mutableStateOf(defaultOwnerName.ifBlank { "Owner Properti" }) }
    var ownerPin by remember { mutableStateOf("1234") }
    var inviteCode by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp)
                .widthIn(max = 560.dp)
                .align(Alignment.TopCenter),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            BackHandler(enabled = modeIndex == 1) {
                modeIndex = 0
                localError = null
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = {
                            if (modeIndex == 1) {
                                modeIndex = 0
                                localError = null
                            } else {
                                onSignOutGoogle()
                            }
                        },
                        modifier = Modifier.testTag("onboarding_back_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Kembali"
                        )
                    }
                    Column {
                        Text("Setup Perangkat", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            "1 HP Owner + 3 HP Staf Cabang",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                NetworkStatusBadge(
                    isOnline = isOnline,
                    pendingKtpCount = 0,
                    isSyncingKtp = false,
                    onClick = {}
                )
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = modeIndex == 0,
                    onClick = { modeIndex = 0; localError = null },
                    shape = SegmentedButtonDefaults.itemShape(0, 2)
                ) {
                    Text("Buat Baru (Owner)")
                }
                SegmentedButton(
                    selected = modeIndex == 1,
                    onClick = { modeIndex = 1; localError = null },
                    shape = SegmentedButtonDefaults.itemShape(1, 2)
                ) {
                    Text("Gabung Cabang (Staf)")
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = MaterialTheme.shapes.large
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (modeIndex == 0) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                Icons.Filled.Apartment,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                "Inisialisasi 3 Properti & 53 Kamar",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        Text(
                            "Otomatis membuat Pulosari Living (16 kamar), Studio Living (13 kamar), Kos Ijen (24 kamar), dan 3 akun staf awal (PIN 1111, 2222, 3333).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = ownerName,
                            onValueChange = { ownerName = it },
                            label = { Text("Nama Pemilik (Owner)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = ownerPin,
                            onValueChange = {
                                if (it.length <= 6 && it.all(Char::isDigit)) ownerPin = it
                            },
                            label = { Text("PIN Otorisasi Owner (4-6 digit)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (localError != null) {
                            Text(localError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                        Button(
                            onClick = {
                                if (ownerName.isBlank()) {
                                    localError = "Nama pemilik wajib diisi."
                                } else if (ownerPin.length < 4) {
                                    localError = "PIN Owner minimal 4 digit."
                                } else {
                                    localError = null
                                    onCreateWorkspace(ownerName, ownerPin)
                                }
                            },
                            enabled = !isBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("create_workspace_button")
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Text("Buat Workspace & 53 Kamar")
                            }
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                Icons.Filled.GroupAdd,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                "Gabung Workspace Cabang",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        Text(
                            "Masukkan Kode Undangan yang tampil di HP Owner (contoh: LV-A1B2C3) untuk menyinkronkan data kamar secara real-time.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = inviteCode,
                            onValueChange = { inviteCode = it.uppercase() },
                            label = { Text("Kode Undangan Workspace") },
                            placeholder = { Text("LV-XXXXXX") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (localError != null) {
                            Text(localError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                        Button(
                            onClick = {
                                if (inviteCode.isBlank()) {
                                    localError = "Masukkan kode undangan terlebih dahulu."
                                } else {
                                    localError = null
                                    onJoinWorkspace(inviteCode)
                                }
                            },
                            enabled = !isBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("join_workspace_button")
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Text("Hubungkan Perangkat")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RolePinGateScreen(
    workspace: Workspace,
    staffList: List<StaffMember>,
    isOnline: Boolean,
    pendingKtpCount: Int,
    isSyncingKtp: Boolean,
    forcedLogoutNotice: String?,
    onDismissForcedNotice: () -> Unit,
    onLoginOwner: (String) -> Boolean,
    onLoginStaff: (StaffMember, String) -> String?,
    onJoinAnotherWorkspace: (String) -> Unit,
    onSignOutGoogle: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Staff, 1 = Owner
    var ownerPinInput by remember { mutableStateOf("") }
    var ownerPinError by remember { mutableStateOf<String?>(null) }

    var selectedStaffForPin by remember { mutableStateOf<StaffMember?>(null) }
    var staffPinInput by remember { mutableStateOf("") }
    var staffPinError by remember { mutableStateOf<String?>(null) }

    var showJoinDialog by remember { mutableStateOf(false) }
    var joinCodeInput by remember { mutableStateOf("") }

    BackHandler(enabled = selectedTab == 1) {
        selectedTab = 0
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp)
                .widthIn(max = 580.dp)
                .align(Alignment.TopCenter),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Pilih Peran & PIN", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "Workspace: ${workspace.ownerName} • Kode: ${workspace.inviteCode}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onSignOutGoogle,
                    modifier = Modifier.testTag("sign_out_google_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Keluar Google")
                }
            }

            NetworkStatusBadge(
                isOnline = isOnline,
                pendingKtpCount = pendingKtpCount,
                isSyncingKtp = isSyncingKtp,
                onClick = {}
            )

            if (!forcedLogoutNotice.isNullOrBlank()) {
                Surface(
                    color = StatusRedContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = StatusRed)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Sesi Dihentikan Otomatis",
                                style = MaterialTheme.typography.titleSmall,
                                color = StatusRed
                            )
                            Text(
                                forcedLogoutNotice,
                                style = MaterialTheme.typography.bodySmall,
                                color = StatusRed
                            )
                        }
                        TextButton(onClick = onDismissForcedNotice) {
                            Text("Tutup", color = StatusRed)
                        }
                    }
                }
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                    icon = { Icon(Icons.Filled.Badge, contentDescription = null, modifier = Modifier.size(18.dp)) }
                ) {
                    Text("Staf Cabang")
                }
                SegmentedButton(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                    icon = { Icon(Icons.Filled.AdminPanelSettings, contentDescription = null, modifier = Modifier.size(18.dp)) }
                ) {
                    Text("Owner (Pemilik)")
                }
            }

            if (selectedTab == 0) {
                Text(
                    "Pilih akun petugas yang sedang bertugas (mendukung Staf Pengganti / Oper Shift):",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (staffList.isEmpty()) {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("Belum ada akun staf terdaftar.", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Masuk sebagai Owner untuk menambahkan staf cabang.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                } else {
                    staffList.forEach { staff ->
                        val branch = PropertyCatalog.branchById(staff.assignedPropertyId)
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (staff.active) {
                                    MaterialTheme.colorScheme.surface
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                                }
                            ),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = staff.active) {
                                    selectedStaffForPin = staff
                                    staffPinInput = ""
                                    staffPinError = null
                                }
                                .testTag("staff_login_card_${staff.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    color = if (staff.active) MaterialTheme.colorScheme.primaryContainer else StatusRedContainer,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (staff.active) Icons.Filled.Badge else Icons.Filled.Block,
                                            contentDescription = null,
                                            tint = if (staff.active) MaterialTheme.colorScheme.onPrimaryContainer else StatusRed
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = staff.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = if (staff.active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "${branch.name} • ${staff.shiftName}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (staff.active) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            "Masuk PIN",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                } else {
                                    Surface(
                                        color = StatusRedContainer,
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            "Nonaktif (Resign)",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = StatusRed,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = MaterialTheme.shapes.large
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.Key, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Akses Penuh Owner (53 Kamar)", style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            "Masukkan PIN Owner untuk memantau okupansi 3 cabang, keuntungan bersih, ubah tarif, kelola staf resign, dan lihat Audit Log.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = ownerPinInput,
                            onValueChange = {
                                if (it.length <= 6 && it.all(Char::isDigit)) {
                                    ownerPinInput = it
                                    ownerPinError = null
                                }
                            },
                            label = { Text("PIN Owner") },
                            placeholder = { Text("Default: 1234") },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true,
                            isError = ownerPinError != null,
                            supportingText = ownerPinError?.let { msg -> { Text(msg) } },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("owner_gate_pin_input")
                        )
                        Button(
                            onClick = {
                                if (!onLoginOwner(ownerPinInput)) {
                                    ownerPinError = "PIN Owner tidak cocok."
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("owner_gate_login_button")
                        ) {
                            Text("Masuk Dashboard Owner")
                        }
                    }
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            OutlinedButton(
                onClick = { showJoinDialog = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Filled.GroupAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Gabung Workspace Cabang Lain")
            }
        }
    }

    selectedStaffForPin?.let { staff ->
        AlertDialog(
            onDismissRequest = { selectedStaffForPin = null },
            title = { Text("PIN Staf: ${staff.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Cabang: ${PropertyCatalog.branchById(staff.assignedPropertyId).name}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = staffPinInput,
                        onValueChange = {
                            if (it.length <= 6 && it.all(Char::isDigit)) {
                                staffPinInput = it
                                staffPinError = null
                            }
                        },
                        label = { Text("PIN 4-Digit") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        isError = staffPinError != null,
                        supportingText = staffPinError?.let { msg -> { Text(msg) } },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("staff_pin_input")
                    )
                    Text(
                        text = "Tip demo awal: PIN default ${staff.pinCode.map { '*' }.joinToString("")}",
                        fontFamily = MonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val err = onLoginStaff(staff, staffPinInput)
                        if (err != null) {
                            staffPinError = err
                        } else {
                            selectedStaffForPin = null
                        }
                    },
                    modifier = Modifier.testTag("staff_pin_confirm_button")
                ) {
                    Text("Masuk Shift")
                }
            },
            dismissButton = {
                TextButton(onClick = { selectedStaffForPin = null }) {
                    Text("Batal")
                }
            }
        )
    }

    if (showJoinDialog) {
        AlertDialog(
            onDismissRequest = { showJoinDialog = false },
            title = { Text("Gabung Workspace via Kode") },
            text = {
                OutlinedTextField(
                    value = joinCodeInput,
                    onValueChange = { joinCodeInput = it.uppercase() },
                    label = { Text("Kode Undangan") },
                    placeholder = { Text("LV-XXXXXX") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (joinCodeInput.isNotBlank()) {
                        onJoinAnotherWorkspace(joinCodeInput)
                        showJoinDialog = false
                    }
                }) {
                    Text("Gabung")
                }
            },
            dismissButton = {
                TextButton(onClick = { showJoinDialog = false }) {
                    Text("Batal")
                }
            }
        )
    }
}
