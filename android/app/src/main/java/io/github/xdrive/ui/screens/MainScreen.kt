package io.github.xdrive.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.xdrive.data.*
import io.github.xdrive.ui.ActiveSheet
import io.github.xdrive.ui.MainUiState
import io.github.xdrive.ui.MainViewModel
import io.github.xdrive.ui.theme.XDriveColors

@Composable
fun MainScreen(
    state: MainUiState,
    vm: MainViewModel,
    onOpenUrl: (String) -> Unit
) {
    val context = LocalContext.current
    val snackHost = remember { SnackbarHostState() }

    LaunchedEffect(state.toast) {
        val msg = state.toast ?: return@LaunchedEffect
        snackHost.showSnackbar(msg, duration = SnackbarDuration.Short)
        vm.clearToast()
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackHost) },
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            Column {
                if (state.multiSelect) {
                    MultiSelectBar(
                        count = state.selectedKeys.size,
                        onAll = { vm.selectAllVisible() },
                        onDownload = { vm.multiDownload(context) },
                        onPin = { vm.multiPin() },
                        onFav = { vm.multiFavorite() },
                        onDone = { vm.clearMultiSelect() }
                    )
                }
                BottomNavBar(
                    selected = state.tab,
                    onSelect = { vm.selectTab(it) }
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 14.dp)
        ) {
            // Update banner
            if (state.updateBannerVisible && state.updateInfo != null) {
                val info = state.updateInfo
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (info.installedBuild > 0)
                                "APK baru tersedia (build ${info.latestBuild}, terpasang ${info.installedBuild})."
                            else "Ada APK baru (build ${info.latestBuild}).",
                            fontSize = 13.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                vm.graceLock(30_000L)
                                onOpenUrl(info.downloadUrl)
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Text("Unduh", fontSize = 12.sp)
                        }
                        IconButton(
                            onClick = { vm.dismissUpdateBanner() },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Tutup", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(XDriveColors.Accent1, XDriveColors.Accent2)))
                    )
                    Text(
                        text = "Drive Gabungan",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TopIconButton(Icons.Rounded.Person, "Akun") { vm.openSheet(ActiveSheet.ACCOUNTS) }
                    TopIconButton(Icons.Rounded.Settings, "Pengaturan") { vm.openSheet(ActiveSheet.SETTINGS) }
                    TopIconButton(Icons.Rounded.Lock, "Kunci") { vm.lock(manual = true) }
                }
            }

            // Search bar
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = { vm.setSearch(it) },
                placeholder = { Text("Telusuri di semua akun…", fontSize = 14.sp) },
                leadingIcon = {
                    Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(20.dp))
                },
                trailingIcon = {
                    if (state.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { vm.setSearch("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Hapus", modifier = Modifier.size(18.dp))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedBorderColor = XDriveColors.Accent1,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
            )

            // Filter chips row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (state.selectedAccount.isNotBlank()) {
                    FilterChip(
                        selected = true,
                        onClick = { vm.selectAccountFilter(state.selectedAccount) },
                        label = { Text(vm.accountLabel(state.selectedAccount)) },
                        trailingIcon = {
                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(14.dp))
                        }
                    )
                }
                FileFilter.entries.forEach { f ->
                    FilterChip(
                        selected = state.filter == f,
                        onClick = { vm.setFilter(f) },
                        label = { Text(f.label, fontSize = 13.sp) }
                    )
                }
            }

            // Breadcrumbs
            if (state.path.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = { vm.navigateToBreadcrumb(-1) },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(state.tab.label, fontSize = 13.sp)
                    }
                    state.path.forEachIndexed { idx, bc ->
                        Icon(
                            Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(
                            onClick = { vm.navigateToBreadcrumb(idx) },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                bc.name,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = if (idx == state.path.lastIndex) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }
            }

            // Toolbar: sort, direction, multi-select, view modes
            ToolbarRow(state = state, vm = vm)

            if (state.statusText.isNotBlank()) {
                Text(
                    text = state.statusText,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 2.dp, vertical = 4.dp)
                )
            }

            // File list & home sections
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(top = 4.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (state.tab == AppTab.HOME && state.path.isEmpty() && state.searchQuery.isBlank() && state.filter == FileFilter.ALL) {
                    val activeFavs = vm.activeFavorites()
                    val activePins = state.pins.values.filter { it.complete }.sortedByDescending { it.updatedAt }
                    if (state.history.isNotEmpty()) {
                        item(key = "sec_hist") {
                            QuickCarousel(
                                title = "Terakhir dibuka",
                                files = state.history.take(12).map { it.toDriveFile() },
                                vm = vm,
                                onClick = { f, list -> vm.onFileClicked(context, f, list) }
                            )
                        }
                    }
                    if (activeFavs.isNotEmpty()) {
                        item(key = "sec_fav") {
                            QuickCarousel(
                                title = "Favorit",
                                files = activeFavs.take(12).map { it.toDriveFile() },
                                vm = vm,
                                onClick = { f, list -> vm.onFileClicked(context, f, list) }
                            )
                        }
                    }
                    if (activePins.isNotEmpty()) {
                        item(key = "sec_pins") {
                            QuickCarousel(
                                title = "Tersedia offline",
                                files = activePins.map { it.toDriveFile() },
                                vm = vm,
                                onClick = { f, list -> vm.onFileClicked(context, f, list) }
                            )
                        }
                    }
                }

                if (state.loading && state.files.isEmpty()) {
                    item(key = "loading") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(strokeWidth = 2.5.dp)
                        }
                    }
                } else if (state.files.isEmpty() && !state.loading) {
                    item(key = "empty") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 42.dp, horizontal = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(44.dp)
                            )
                            Text(
                                text = if (state.accounts.isEmpty()) "Belum ada akun Google tersambung"
                                else "Tidak ada file di sini",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (state.accounts.isEmpty()) {
                                Button(onClick = { vm.openSheet(ActiveSheet.ACCOUNTS) }) {
                                    Text("Tambah akun Google")
                                }
                            }
                        }
                    }
                } else {
                    when (state.viewMode) {
                        ViewMode.GRID -> {
                            val rows = state.files.chunked(2)
                            items(rows, key = { r -> r.joinToString(",") { it.compositeKey } }) { pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    pair.forEach { file ->
                                        FileGridCard(
                                            file = file,
                                            accountLabel = vm.accountLabel(file.acc),
                                            accent = Color(vm.accountColorHex(file.acc)),
                                            isFav = vm.isFavorite(file),
                                            isPinned = vm.isPinnedComplete(file),
                                            multiSelect = state.multiSelect,
                                            selected = file.compositeKey in state.selectedKeys,
                                            onClick = { vm.onFileClicked(context, file) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                        ViewMode.LIST, ViewMode.COMPACT, ViewMode.DETAIL -> {
                            items(state.files, key = { it.compositeKey }) { file ->
                                FileListRow(
                                    file = file,
                                    viewMode = state.viewMode,
                                    accountLabel = vm.accountLabel(file.acc),
                                    accent = Color(vm.accountColorHex(file.acc)),
                                    isFav = vm.isFavorite(file),
                                    isPinned = vm.isPinnedComplete(file),
                                    multiSelect = state.multiSelect,
                                    selected = file.compositeKey in state.selectedKeys,
                                    onClick = { vm.onFileClicked(context, file) }
                                )
                            }
                        }
                    }
                }

                if (state.hasMore) {
                    item(key = "more") {
                        OutlinedButton(
                            onClick = { vm.loadMore() },
                            enabled = !state.loading,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                        ) {
                            Text(if (state.loading) "Memuat…" else "Muat lebih banyak")
                        }
                    }
                }
            }
        }
    }

    // Privacy curtain overlay
    if (state.showCurtain) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(XDriveColors.DarkBg)
                .clickable { vm.dismissCurtain() },
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(48.dp)
                )
                Spacer(Modifier.height(10.dp))
                Text("Drive Gabungan", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Spacer(Modifier.height(4.dp))
                Text("Ketuk untuk melanjutkan", fontSize = 13.sp, color = XDriveColors.DarkMuted)
            }
        }
    }
}

@Composable
private fun TopIconButton(icon: ImageVector, desc: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .size(40.dp)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = desc, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun ToolbarRow(state: MainUiState, vm: MainViewModel) {
    var sortMenu by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box {
            AssistChip(
                onClick = { sortMenu = true },
                label = { Text("Urut: ${state.sortKey.label}", fontSize = 12.sp) },
                trailingIcon = { Icon(Icons.Rounded.ArrowDropDown, null, Modifier.size(16.dp)) }
            )
            DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                SortKey.entries.forEach { sk ->
                    DropdownMenuItem(
                        text = { Text(sk.label) },
                        onClick = {
                            sortMenu = false
                            vm.setSortKey(sk)
                        }
                    )
                }
            }
        }

        val dirText = when (state.sortKey) {
            SortKey.MOD, SortKey.CRE -> if (state.sortDesc) "↓ Terbaru" else "↑ Terlama"
            SortKey.SIZE -> if (state.sortDesc) "↓ Terbesar" else "↑ Terkecil"
            else -> if (state.sortDesc) "↓ Z→A" else "↑ A→Z"
        }
        AssistChip(
            onClick = { vm.flipSortDir() },
            label = { Text(dirText, fontSize = 12.sp) }
        )

        AssistChip(
            onClick = { vm.toggleMultiSelect() },
            label = { Text(if (state.multiSelect) "Batal" else "Pilih", fontSize = 12.sp) },
            leadingIcon = {
                Icon(
                    if (state.multiSelect) Icons.Rounded.Close else Icons.Rounded.CheckBox,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
            }
        )

        IconButton(
            onClick = { vm.loadFiles() },
            modifier = Modifier.size(34.dp)
        ) {
            Icon(Icons.Rounded.Refresh, contentDescription = "Segarkan", modifier = Modifier.size(19.dp))
        }

        // View mode switcher
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
        ) {
            listOf(
                ViewMode.LIST to Icons.Rounded.ViewList,
                ViewMode.COMPACT to Icons.Rounded.DensitySmall,
                ViewMode.GRID to Icons.Rounded.GridView,
                ViewMode.DETAIL to Icons.Rounded.Article
            ).forEach { (mode, icon) ->
                val active = state.viewMode == mode
                Box(
                    modifier = Modifier
                        .background(if (active) MaterialTheme.colorScheme.onBackground else Color.Transparent)
                        .clickable { vm.setViewMode(mode) }
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        icon,
                        contentDescription = mode.label,
                        tint = if (active) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickCarousel(
    title: String,
    files: List<DriveFile>,
    vm: MainViewModel,
    onClick: (DriveFile, List<DriveFile>) -> Unit
) {
    Column(modifier = Modifier.padding(vertical = 4.dp)) {
        Text(
            text = title,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 6.dp, start = 2.dp)
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(files, key = { "${title}_${it.compositeKey}" }) { f ->
                val accent = Color(vm.accountColorHex(f.acc))
                Surface(
                    onClick = { onClick(f, files) },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .width(164.dp)
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FileTypeIcon(f.mimeType, accent, size = 20.dp)
                            Text(
                                text = vm.accountLabel(f.acc),
                                fontSize = 11.sp,
                                color = accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = f.name,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FileGridCard(
    file: DriveFile,
    accountLabel: String,
    accent: Color,
    isFav: Boolean,
    isPinned: Boolean,
    multiSelect: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier.border(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) XDriveColors.Accent1 else MaterialTheme.colorScheme.outline,
            shape = RoundedCornerShape(16.dp)
        )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    FileTypeIcon(file.mimeType, accent, size = 26.dp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (isPinned) Icon(Icons.Rounded.OfflinePin, null, tint = XDriveColors.Accent2, modifier = Modifier.size(16.dp))
                    if (isFav) Icon(Icons.Rounded.Star, null, tint = Color(0xFFFFB84D), modifier = Modifier.size(16.dp))
                    if (multiSelect && !file.isFolder) {
                        Icon(
                            if (selected) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                            contentDescription = null,
                            tint = if (selected) XDriveColors.Accent1 else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            Text(
                text = file.name,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                minLines = 2
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = accountLabel,
                    fontSize = 11.sp,
                    color = accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (!file.isFolder && file.displaySize > 0L) {
                    Text(
                        text = Formatters.bytes(file.displaySize),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun FileListRow(
    file: DriveFile,
    viewMode: ViewMode,
    accountLabel: String,
    accent: Color,
    isFav: Boolean,
    isPinned: Boolean,
    multiSelect: Boolean,
    selected: Boolean,
    onClick: () -> Unit
) {
    val compact = viewMode == ViewMode.COMPACT
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) XDriveColors.Accent1 else MaterialTheme.colorScheme.outline,
                shape = RoundedCornerShape(14.dp)
            )
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (compact) 10.dp else 12.dp,
                vertical = if (compact) 8.dp else 12.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (multiSelect && !file.isFolder) {
                Icon(
                    if (selected) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                    contentDescription = null,
                    tint = if (selected) XDriveColors.Accent1 else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            Box(
                modifier = Modifier
                    .size(if (compact) 30.dp else 40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                FileTypeIcon(file.mimeType, accent, size = if (compact) 18.dp else 22.dp)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.name,
                    fontSize = if (compact) 13.sp else 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = if (viewMode == ViewMode.DETAIL) 2 else 1,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = buildList {
                    add(accountLabel)
                    if (!file.isFolder && file.displaySize > 0L) add(Formatters.bytes(file.displaySize))
                    val dt = Formatters.shortDate(file.modifiedTime)
                    if (dt.isNotEmpty() && !compact) add(dt)
                }.joinToString(" • ")
                Text(
                    text = meta,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (viewMode == ViewMode.DETAIL) {
                    Text(
                        text = file.mimeType,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (isPinned) Icon(Icons.Rounded.OfflinePin, null, tint = XDriveColors.Accent2, modifier = Modifier.size(16.dp))
            if (isFav) Icon(Icons.Rounded.Star, null, tint = Color(0xFFFFB84D), modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
fun FileTypeIcon(mime: String, tint: Color, size: androidx.compose.ui.unit.Dp = 24.dp) {
    val icon = when {
        mime.contains("folder") -> Icons.Rounded.Folder
        mime.startsWith("video/") -> Icons.Rounded.Movie
        mime.startsWith("audio/") -> Icons.Rounded.Audiotrack
        mime.startsWith("image/") -> Icons.Rounded.Image
        mime == "application/pdf" -> Icons.Rounded.PictureAsPdf
        mime.contains("spreadsheet") || mime.contains("excel") -> Icons.Rounded.TableChart
        mime.contains("presentation") || mime.contains("powerpoint") -> Icons.Rounded.Slideshow
        mime.contains("zip") || mime.contains("compressed") -> Icons.Rounded.FolderZip
        mime.contains("document") || mime.startsWith("text/") -> Icons.Rounded.Description
        else -> Icons.Rounded.InsertDriveFile
    }
    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size))
}

@Composable
private fun MultiSelectBar(
    count: Int,
    onAll: () -> Unit,
    onDownload: () -> Unit,
    onPin: () -> Unit,
    onFav: () -> Unit,
    onDone: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("$count dipilih", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Spacer(Modifier.width(4.dp))
            OutlinedButton(onClick = onAll, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("Semua", fontSize = 12.sp) }
            OutlinedButton(onClick = onDownload, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("Unduh", fontSize = 12.sp) }
            OutlinedButton(onClick = onPin, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("Offline", fontSize = 12.sp) }
            OutlinedButton(onClick = onFav, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("Favorit", fontSize = 12.sp) }
            Button(onClick = onDone, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("Selesai", fontSize = 12.sp) }
        }
    }
}

@Composable
private fun BottomNavBar(selected: AppTab, onSelect: (AppTab) -> Unit) {
    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
        val items = listOf(
            AppTab.HOME to Icons.Rounded.Home,
            AppTab.STAR to Icons.Rounded.Star,
            AppTab.SHARED to Icons.Rounded.People,
            AppTab.FILES to Icons.Rounded.Folder
        )
        items.forEach { (tab, icon) ->
            NavigationBarItem(
                selected = selected == tab,
                onClick = { onSelect(tab) },
                icon = { Icon(icon, contentDescription = tab.label) },
                label = { Text(tab.label, fontSize = 11.sp, maxLines = 1) }
            )
        }
    }
}
