package io.github.xdrive.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.xdrive.BuildConfig
import io.github.xdrive.data.Formatters
import io.github.xdrive.ui.ActiveSheet
import io.github.xdrive.ui.MainUiState
import io.github.xdrive.ui.MainViewModel
import io.github.xdrive.ui.theme.XDriveColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSheetsHost(
    state: MainUiState,
    vm: MainViewModel,
    onEnableBiometric: () -> Unit
) {
    val context = LocalContext.current

    if (state.activeSheet != ActiveSheet.NONE) {
        ModalBottomSheet(
            onDismissRequest = { vm.closeSheet() },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (state.activeSheet) {
                    ActiveSheet.ACCOUNTS -> AccountsSheetContent(state, vm)
                    ActiveSheet.CLOUD -> CloudSheetContent(state, vm)
                    ActiveSheet.SETTINGS -> SettingsSheetContent(state, vm, onEnableBiometric)
                    ActiveSheet.PASSWORD -> PasswordSheetContent(state, vm)
                    ActiveSheet.STORAGE -> StorageSheetContent(state, vm)
                    ActiveSheet.NONE -> {}
                }
            }
        }
    }

    if (state.pendingFileForPassword != null) {
        var pw by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { vm.dismissFilePassword() },
            title = { Text("Sandi file") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Masukkan sandi untuk membuka ${state.pendingFileForPassword.name}.")
                    OutlinedTextField(
                        value = pw,
                        onValueChange = { pw = it },
                        placeholder = { Text("Sandi file") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (state.filePasswordError.isNotBlank()) {
                        Text(state.filePasswordError, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                Button(onClick = { vm.submitFilePassword(context, pw) }) { Text("Buka") }
            },
            dismissButton = {
                TextButton(onClick = { vm.dismissFilePassword() }) { Text("Batal") }
            }
        )
    }
}

@Composable
private fun AccountsSheetContent(state: MainUiState, vm: MainViewModel) {
    val context = LocalContext.current
    val totalUsage = state.accounts.sumOf { it.usage }
    val allHaveLimit = state.accounts.isNotEmpty() && state.accounts.all { it.limit > 0L }
    val totalLimit = if (allHaveLimit) state.accounts.sumOf { it.limit } else 0L
    val ratio = if (totalLimit > 0L) (totalUsage.toFloat() / totalLimit).coerceIn(0f, 1f) else 0f

    Text("Akun Google", fontSize = 20.sp, fontWeight = FontWeight.Bold)

    // Hero storage card
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        XDriveColors.Accent1.copy(alpha = 0.24f),
                        XDriveColors.Accent2.copy(alpha = 0.12f)
                    )
                )
            )
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text("Total penyimpanan terpakai", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = if (state.accounts.isNotEmpty()) Formatters.bytes(totalUsage, "0 B") else "—",
            fontSize = 30.sp,
            fontWeight = FontWeight.ExtraBold
        )
        LinearProgressIndicator(
            progress = { ratio },
            color = XDriveColors.Accent1,
            trackColor = MaterialTheme.colorScheme.outline,
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(RoundedCornerShape(4.dp))
        )
        Text(
            text = if (state.accounts.isNotEmpty())
                "${state.accounts.size} akun" + if (totalLimit > 0L) " • kapasitas ${Formatters.bytes(totalLimit)}" else ""
            else "Belum ada akun. Tekan + Tambah akun Google.",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    if (state.accounts.isEmpty()) {
        Text("Belum ada akun terhubung.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
    } else {
        state.accounts.forEach { acc ->
            val accent = Color(vm.accountColorHex(acc.email))
            val selected = state.selectedAccount == acc.email
            Surface(
                onClick = { vm.selectAccountFilter(acc.email) },
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = if (selected) 2.dp else 1.dp,
                        color = if (selected) accent else MaterialTheme.colorScheme.outline,
                        shape = RoundedCornerShape(16.dp)
                    )
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(accent),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (state.hideEmail) acc.number.toString() else acc.email.first().uppercase(),
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(vm.accountLabel(acc.email), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        val sub = if (!acc.isValid) "perlu sambung ulang"
                        else Formatters.bytes(acc.usage, "0 B") + if (acc.limit > 0L) " / ${Formatters.bytes(acc.limit)}" else ""
                        Text(sub, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (!acc.isValid) {
                        TextButton(onClick = { vm.reconnectAccount(context, acc) }) { Text("Sambung", fontSize = 12.sp) }
                    }
                    TextButton(onClick = { vm.removeAccount(acc) }) { Text("Lepas", fontSize = 12.sp) }
                }
            }
        }
    }

    Button(
        onClick = { vm.startAddAccount(context) },
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text("Tambah akun Google")
    }

    OutlinedButton(
        onClick = { vm.openSheet(ActiveSheet.CLOUD) },
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(Icons.Rounded.Cloud, null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Akun Cloud (Supabase)")
    }

    OutlinedButton(
        onClick = { vm.openSheet(ActiveSheet.STORAGE) },
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(Icons.Rounded.Storage, null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Penyimpanan: file terbesar & duplikat")
    }
}

@Composable
private fun CloudSheetContent(state: MainUiState, vm: MainViewModel) {
    var email by remember { mutableStateOf("") }
    var pw by remember { mutableStateOf("") }
    val hasCfg = state.supabaseUrl.isNotBlank() && state.supabaseKey.isNotBlank()

    Text("Akun Cloud (Supabase)", fontSize = 20.sp, fontWeight = FontWeight.Bold)
    Text(
        text = when {
            !hasCfg -> "Isi Supabase Project URL dan Publishable key di Pengaturan dulu."
            state.cloudEmail != null -> "Masuk sebagai ${if (state.hideEmail) "akun cloud" else state.cloudEmail}. Akun Google tersimpan di cloud dan tersambung otomatis."
            else -> "Masuk atau daftar akun cloud agar login Google, riwayat, posisi putar, dan favorit ikut tersinkron."
        },
        fontSize = 13.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    if (hasCfg && state.cloudEmail == null) {
        OutlinedTextField(
            value = email,
            onValueChange = { email = it },
            label = { Text("Email akun cloud") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = pw,
            onValueChange = { pw = it },
            label = { Text("Kata sandi (min. 8 karakter)") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = { vm.cloudAuth(email, pw, signUp = false) },
                enabled = !state.cloudBusy,
                modifier = Modifier.weight(1f)
            ) { Text("Masuk") }
            OutlinedButton(
                onClick = { vm.cloudAuth(email, pw, signUp = true) },
                enabled = !state.cloudBusy,
                modifier = Modifier.weight(1f)
            ) { Text("Daftar") }
        }
    }

    if (state.cloudEmail != null) {
        Button(
            onClick = { vm.cloudSync(true) },
            enabled = !state.cloudBusy,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Sinkronkan akun Google") }
        OutlinedButton(
            onClick = { vm.syncNow(true) },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Sinkronkan riwayat, posisi, favorit") }
        OutlinedButton(
            onClick = { vm.cloudSignOut() },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Keluar dari akun cloud") }
    }

    if (state.cloudMsg.isNotBlank()) {
        Text(state.cloudMsg, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SettingsSheetContent(
    state: MainUiState,
    vm: MainViewModel,
    onEnableBiometric: () -> Unit
) {
    var cid by remember(state.clientId) { mutableStateOf(state.clientId) }
    var sbu by remember(state.supabaseUrl) { mutableStateOf(state.supabaseUrl) }
    var sbk by remember(state.supabaseKey) { mutableStateOf(state.supabaseKey) }
    var customScheme by remember(state.useCustomSchemeRedirect) { mutableStateOf(state.useCustomSchemeRedirect) }
    var confirmReset by remember { mutableStateOf(false) }

    Text("Pengaturan", fontSize = 20.sp, fontWeight = FontWeight.Bold)

    OutlinedTextField(
        value = cid,
        onValueChange = { cid = it },
        label = { Text("Google OAuth Client ID") },
        placeholder = { Text("xxxx.apps.googleusercontent.com") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
    OutlinedTextField(
        value = sbu,
        onValueChange = { sbu = it },
        label = { Text("Supabase Project URL") },
        placeholder = { Text("https://xxxx.supabase.co") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
    OutlinedTextField(
        value = sbk,
        onValueChange = { sbk = it },
        label = { Text("Supabase Publishable key") },
        placeholder = { Text("sb_publishable_…") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
    SwitchRow(
        label = "Gunakan redirect io.github.xdrive://oauth (untuk OAuth Client Android/Desktop)",
        checked = customScheme,
        onCheckedChange = { customScheme = it }
    )
    Text(
        text = if (customScheme) "Redirect URI: ${BuildConfig.OAUTH_REDIRECT_SCHEME}"
        else "Redirect URI (Web Client): ${BuildConfig.OAUTH_REDIRECT_WEB}",
        fontSize = 11.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Button(
        onClick = { vm.saveConnectionSettings(cid, sbu, sbk, customScheme) },
        modifier = Modifier.fillMaxWidth()
    ) { Text("Simpan koneksi") }
    if (state.settingsMsg.isNotBlank()) {
        Text(state.settingsMsg, fontSize = 12.sp, color = XDriveColors.Accent2)
    }

    HorizontalDivider()

    SwitchRow("Izinkan unduh file", state.downloadEnabled) { vm.setDownloadEnabled(it) }
    SwitchRow("Sembunyikan nama email akun Google", state.hideEmail) { vm.setHideEmail(it) }
    SwitchRow("Lindungi layar & recents (FLAG_SECURE)", state.flagSecure) { vm.setFlagSecure(it) }
    SwitchRow("Jendela mengambang (PiP) ikuti rasio video", state.pipFollowOrientation) { vm.setPipFollowOrientation(it) }
    SwitchRow("Hapus cache video saat aplikasi dikunci", state.clearCacheOnLock) { vm.setClearCacheOnLock(it) }
    SwitchRow("Beri tahu bila ada APK baru", state.updateCheckEnabled) { vm.setUpdateCheckEnabled(it) }

    // Cache limit chips
    Text("Batas cache video sementara (${Formatters.bytes(state.cacheUsedBytes, "0 B")} terpakai)", fontSize = 13.sp, fontWeight = FontWeight.Medium)
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        listOf(
            0L to "Mati",
            268435456L to "256 MB",
            536870912L to "512 MB",
            1073741824L to "1 GB",
            2147483648L to "2 GB"
        ).forEach { (bytes, label) ->
            FilterChip(
                selected = state.cacheLimitBytes == bytes,
                onClick = { vm.setCacheLimit(bytes) },
                label = { Text(label, fontSize = 12.sp) }
            )
        }
    }
    OutlinedButton(onClick = { vm.clearTempCache() }, modifier = Modifier.fillMaxWidth()) {
        Text("Hapus cache video")
    }

    // Auto-lock timeout chips
    Text("Kunci otomatis setelah di latar belakang", fontSize = 13.sp, fontWeight = FontWeight.Medium)
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        listOf(
            0L to "Segera",
            30_000L to "30 dtk",
            60_000L to "1 mnt",
            300_000L to "5 mnt",
            900_000L to "15 mnt",
            3_600_000L to "1 jam"
        ).forEach { (ms, label) ->
            FilterChip(
                selected = state.autoLockMs == ms,
                onClick = { vm.setAutoLockMs(ms) },
                label = { Text(label, fontSize = 12.sp) }
            )
        }
    }

    HorizontalDivider()

    OutlinedButton(
        onClick = {
            if (state.bioEnabled) vm.disableBiometric() else onEnableBiometric()
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(Icons.Rounded.Fingerprint, null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(if (state.bioEnabled) "Matikan sidik jari / kunci layar" else "Aktifkan sidik jari / kunci layar")
    }
    if (state.bioMsg.isNotBlank()) {
        Text(state.bioMsg, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    OutlinedButton(onClick = { vm.openSheet(ActiveSheet.PASSWORD) }, modifier = Modifier.fillMaxWidth()) {
        Text("Ganti sandi aplikasi / sandi file")
    }
    OutlinedButton(onClick = { vm.clearHistory() }, modifier = Modifier.fillMaxWidth()) {
        Text("Hapus riwayat dan posisi putar")
    }
    OutlinedButton(onClick = { vm.clearAllPins() }, modifier = Modifier.fillMaxWidth()) {
        Text("Hapus semua file offline (${Formatters.bytes(state.pinsUsedBytes, "0 B")})")
    }
    OutlinedButton(onClick = { vm.checkForUpdate(true) }, modifier = Modifier.fillMaxWidth()) {
        Text("Periksa versi sekarang")
    }
    if (state.updateStatusText.isNotBlank()) {
        Text(state.updateStatusText, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    OutlinedButton(
        onClick = { confirmReset = true },
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("Hapus semua data & atur ulang sandi", color = MaterialTheme.colorScheme.error)
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Hapus semua data?") },
            text = { Text("Semua akun, sandi, cache, dan file offline akan dihapus dari perangkat.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    vm.resetAll()
                }) { Text("Hapus", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) { Text("Batal") }
            }
        )
    }
}

@Composable
private fun PasswordSheetContent(state: MainUiState, vm: MainViewModel) {
    var oldApp by remember { mutableStateOf("") }
    var newApp1 by remember { mutableStateOf("") }
    var newApp2 by remember { mutableStateOf("") }
    var oldFile by remember { mutableStateOf("") }
    var newFile1 by remember { mutableStateOf("") }
    var newFile2 by remember { mutableStateOf("") }

    Text("Ganti sandi", fontSize = 20.sp, fontWeight = FontWeight.Bold)
    Text("Sandi aplikasi", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    OutlinedTextField(oldApp, { oldApp = it }, label = { Text("Sandi lama") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(newApp1, { newApp1 = it }, label = { Text("Sandi baru (min. 4)") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(newApp2, { newApp2 = it }, label = { Text("Ulangi sandi baru") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
    Button(onClick = { vm.changeAppPassword(oldApp, newApp1, newApp2) }, modifier = Modifier.fillMaxWidth()) { Text("Ganti sandi aplikasi") }

    HorizontalDivider()
    Text("Sandi file", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    OutlinedTextField(oldFile, { oldFile = it }, label = { Text("Sandi file lama") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(newFile1, { newFile1 = it }, label = { Text("Sandi file baru (min. 4)") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(newFile2, { newFile2 = it }, label = { Text("Ulangi sandi file baru") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
    Button(onClick = { vm.changeFilePassword(oldFile, newFile1, newFile2) }, modifier = Modifier.fillMaxWidth()) { Text("Ganti sandi file") }

    if (state.passwordMsg.isNotBlank()) {
        Text(state.passwordMsg, fontSize = 13.sp, color = XDriveColors.Accent2)
    }
}

@Composable
private fun StorageSheetContent(state: MainUiState, vm: MainViewModel) {
    val context = LocalContext.current
    var showDupes by remember { mutableStateOf(false) }

    Text("Penyimpanan", fontSize = 20.sp, fontWeight = FontWeight.Bold)
    Text(
        "Memindai file milik akun (hanya baca) mulai dari yang terbesar. Duplikat dikenali dari checksum MD5 yang sama.",
        fontSize = 13.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        listOf(
            10L * 1024 * 1024 to "≥10 MB",
            50L * 1024 * 1024 to "≥50 MB",
            100L * 1024 * 1024 to "≥100 MB",
            500L * 1024 * 1024 to "≥500 MB"
        ).forEach { (sz, lbl) ->
            FilterChip(
                selected = state.storMinSize == sz,
                onClick = { vm.setStorMinSize(sz) },
                label = { Text(lbl, fontSize = 12.sp) }
            )
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Button(
            onClick = { vm.startStorageScan() },
            enabled = !state.storScanning,
            modifier = Modifier.weight(1f)
        ) { Text("Pindai") }
        if (state.storScanning) {
            OutlinedButton(onClick = { vm.stopStorageScan() }) { Text("Batal") }
        }
    }

    if (state.storProgress.isNotBlank()) {
        Text(state.storProgress, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        FilterChip(selected = !showDupes, onClick = { showDupes = false }, label = { Text("Terbesar (${state.storLargest.size})") })
        FilterChip(selected = showDupes, onClick = { showDupes = true }, label = { Text("Duplikat (${state.storDuplicates.size})") })
    }

    if (!showDupes) {
        state.storLargest.take(40).forEach { f ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { vm.closeSheet(); vm.onFileClicked(context, f, state.storLargest) }
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(f.name, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(vm.accountLabel(f.acc), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(Formatters.bytes(f.displaySize), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    } else {
        state.storDuplicates.forEach { grp ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    "${grp.files.size} salinan • ${Formatters.bytes(grp.fileSize)} tiap file",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                grp.files.forEach { f ->
                    Text(
                        "• ${f.name} (${vm.accountLabel(f.acc)})",
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable { vm.closeSheet(); vm.onFileClicked(context, f, grp.files) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontSize = 14.sp, modifier = Modifier.weight(1f).padding(end = 12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
