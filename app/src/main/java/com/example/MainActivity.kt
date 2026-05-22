package com.example

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.ripple
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.VpnProfile
import com.example.service.LogEntry
import com.example.service.LogLevel
import com.example.service.VpnState
import com.example.ui.VpnViewModel
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.launch

import android.content.ContextWrapper
import android.os.Process

class SafeVpnContextWrapper(base: Context) : ContextWrapper(base) {
    private val wrappedApplicationContext: Context by lazy {
        val appCtx = base.applicationContext
        if (appCtx == base) this else SafeVpnContextWrapper(appCtx)
    }

    override fun getApplicationContext(): Context {
        return wrappedApplicationContext
    }

    override fun getPackageName(): String {
        try {
            val pm = packageManager
            val packages = pm.getPackagesForUid(Process.myUid())
            if (!packages.isNullOrEmpty()) {
                val basePackageName = super.getPackageName()
                if (packages.contains(basePackageName)) {
                    return basePackageName
                }
                return packages[0]
            }
        } catch (e: Exception) {
            // fallback
        }
        return super.getPackageName()
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme(darkTheme = false, dynamicColor = false) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color(0xFFFEF7FF) // Custom Professional Polish light background
                ) {
                    VpnDashboardScreen()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VpnDashboardScreen() {
    val rawContext = LocalContext.current
    val context = remember(rawContext) { SafeVpnContextWrapper(rawContext) }
    val viewModel: VpnViewModel = viewModel(factory = VpnViewModel.Factory(context))

    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val selectedProfile by viewModel.selectedProfile.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val autoReconnect by viewModel.autoReconnect.collectAsStateWithLifecycle()
    val bytesReceived by viewModel.bytesReceived.collectAsStateWithLifecycle()
    val bytesTransmitted by viewModel.bytesTransmitted.collectAsStateWithLifecycle()
    val uptimeSeconds by viewModel.uptimeSeconds.collectAsStateWithLifecycle()

    var showAddProfileDialog by remember { mutableStateOf(false) }
    var showProfileListSheet by remember { mutableStateOf(false) }
    var editingProfile by remember { mutableStateOf<VpnProfile?>(null) }

    // Android VpnService permission launcher
    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.toggleConnection(context)
        } else {
            Toast.makeText(context, "VPN Permission rejected by user", Toast.LENGTH_SHORT).show()
        }
    }

    val scaffoldState = rememberBottomSheetScaffoldState()
    val scope = rememberCoroutineScope()

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = Color(0xFFFEF7FF),
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Secure Lock",
                            tint = if (connectionState == VpnState.CONNECTED) Color(0xFF10B981) else Color(0xFF6750A4),
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "AuraVPN",
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp,
                            color = Color(0xFF1D1B20),
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = Color(0xFFFEF7FF),
                    titleContentColor = Color(0xFF1D1B20)
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 20.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // State Display Card
            ConnectionStateHeader(connectionState, uptimeSeconds)

            // Dynamic Interactive Central Circle Button
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                ConnectionRingButton(
                    state = connectionState,
                    onClick = {
                        val prepareIntent = VpnService.prepare(context)
                        if (prepareIntent != null) {
                            vpnPermissionLauncher.launch(prepareIntent)
                        } else {
                            viewModel.toggleConnection(context)
                        }
                    }
                )
            }

            // Realtime Traffic Speed Metrics Card
            AnimatedVisibility(
                visible = connectionState == VpnState.CONNECTED,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                LiveNetworkMetricsCard(bytesReceived, bytesTransmitted)
            }

            // Profile Card Selection Row
            ActiveProfileCard(
                selectedProfile = selectedProfile,
                onProfileSelectClick = { showProfileListSheet = true },
                onAddProfileClick = {
                    editingProfile = null
                    showAddProfileDialog = true
                }
            )

            // Auto-Reconnect Switch Control Panel
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color(0xFFE7E0EC))
                    .border(1.dp, Color(0xFFCAC4D0).copy(alpha = 0.5f), RoundedCornerShape(24.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Auto Reconnect",
                        tint = if (autoReconnect) Color(0xFF6750A4) else Color(0xFF49454F),
                        modifier = Modifier.size(24.dp)
                    )
                    Column {
                        Text(
                            text = "Auto-reconnect",
                            color = Color(0xFF1D1B20),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp
                        )
                        Text(
                            text = "Auto-reconnect on socket disconnect",
                            color = Color(0xFF49454F),
                            fontSize = 12.sp
                        )
                    }
                }
                Switch(
                    checked = autoReconnect,
                    onCheckedChange = { viewModel.setAutoReconnect(it) },
                    modifier = Modifier.testTag("auto_reconnect_switch"),
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = Color(0xFF6750A4),
                        uncheckedThumbColor = Color(0xFF49454F),
                        uncheckedTrackColor = Color(0xFFCAC4D0),
                        uncheckedBorderColor = Color.Transparent
                    )
                )
            }

            // Live Scrolling PPP/GRE Control Console Log
            VpnLogConsole(
                logs = logs,
                onClearClick = { viewModel.clearLogs() },
                onCopyClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val logText = logs.joinToString("\n") { "[${it.tag}] ${it.message}" }
                    val clip = ClipData.newPlainText("PPTP Tunnel Logs", logText)
                    clipboard.setPrimaryClip(clip)
                    Toast.makeText(context, "Logs copied to clipboard!", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.weight(1f)
            )
        }
    }

    // Modal List Sheet of VPN Servers
    if (showProfileListSheet) {
        ProfileSelectionDialog(
            profiles = profiles,
            selectedId = selectedProfile?.id ?: -1,
            onDismiss = { showProfileListSheet = false },
            onSelect = {
                viewModel.selectProfile(it)
                showProfileListSheet = false
            },
            onDelete = { viewModel.deleteProfile(it) },
            onEdit = {
                editingProfile = it
                showAddProfileDialog = true
                showProfileListSheet = false
            },
            onAddClick = {
                editingProfile = null
                showAddProfileDialog = true
                showProfileListSheet = false
            }
        )
    }

    // Modal Dialog to Add/Edit Profile credentials
    if (showAddProfileDialog) {
        AddEditProfileDialog(
            profile = editingProfile,
            onDismiss = { showAddProfileDialog = false },
            onSave = { name, server, username, password, mppe, dns ->
                viewModel.saveProfile(
                    VpnProfile(
                        id = editingProfile?.id ?: 0,
                        name = name,
                        server = server,
                        username = username,
                        password = password,
                        mppeEnabled = mppe,
                        dnsServer = dns,
                        lastUsed = System.currentTimeMillis()
                    )
                )
                showAddProfileDialog = false
            }
        )
    }
}

@Composable
fun ConnectionStateHeader(state: VpnState, uptimeSeconds: Long) {
    val statusText = when (state) {
        VpnState.DISCONNECTED -> "Disconnected"
        VpnState.CONNECTING -> "Handshake..."
        VpnState.CONNECTED -> "Connected"
        VpnState.RECONNECTING -> "Reconnecting..."
        VpnState.DISCONNECTING -> "Disconnecting..."
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = "STATUS",
            color = Color(0xFF6750A4),
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            letterSpacing = 2.sp,
            textAlign = TextAlign.Center
        )
        Text(
            text = statusText,
            color = Color(0xFF49454F),
            fontWeight = FontWeight.Light,
            fontSize = 32.sp,
            letterSpacing = (-0.5).sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(vertical = 4.dp)
        )
        if (state == VpnState.CONNECTED) {
            val h = uptimeSeconds / 3600
            val m = (uptimeSeconds % 3600) / 60
            val s = uptimeSeconds % 60
            val uptimeStr = String.format("%02d:%02d:%02d", h, m, s)
            Text(
                text = "UPTIME: $uptimeStr",
                color = Color(0xFF6750A4),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace
            )
        } else {
            Text(
                text = "Secure PPTP Generic Routing Protocol",
                color = Color(0xFF64748B),
                fontSize = 13.sp
            )
        }
    }
}

@Suppress("DEPRECATION")
@Composable
fun ConnectionRingButton(state: VpnState, onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }

    // Pulsing animations for connected & connecting state
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scale"
    )

    val spinRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "spin"
    )

    val scaleMultiplier = if (state == VpnState.CONNECTING || state == VpnState.RECONNECTING) pulseScale else 1f

    Box(
        modifier = Modifier
            .size(260.dp)
            .clickable(
                onClick = onClick,
                interactionSource = interactionSource,
                indication = ripple(bounded = false, radius = 130.dp)
            )
            .testTag("vpn_toggle_button"),
        contentAlignment = Alignment.Center
    ) {
        // Glowing Background Halo Layer 1: bg-[#EADDFF] opacity-30
        Box(
            modifier = Modifier
                .size(256.dp)
                .background(Color(0xFFEADDFF).copy(alpha = 0.35f), CircleShape)
        )

        // Glowing Background Halo Layer 2: bg-[#EADDFF] opacity-60
        Box(
            modifier = Modifier
                .size(208.dp)
                .background(Color(0xFFEADDFF).copy(alpha = 0.70f), CircleShape)
        )

        // Button Container: relative w-40 h-40 bg-white rounded-full shadow-lg border-8 border-[#FEF7FF]
        Box(
            modifier = Modifier
                .size(160.dp)
                .background(Color.White, CircleShape)
                .border(8.dp, Color(0xFFFEF7FF), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                // Inner action node: w-16 h-16 rounded-full bg-[#6750A4]
                Box(
                    modifier = Modifier
                        .size((64 * scaleMultiplier).dp)
                        .background(
                            color = if (state == VpnState.CONNECTED) Color(0xFF10B981) else Color(0xFF6750A4),
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = when (state) {
                            VpnState.CONNECTED -> Icons.Default.Lock
                            VpnState.CONNECTING, VpnState.RECONNECTING -> Icons.Default.Refresh
                            else -> Icons.Default.PlayArrow
                        },
                        contentDescription = "Status Action Icon",
                        tint = Color.White,
                        modifier = Modifier
                            .size(32.dp)
                            .then(
                                if (state == VpnState.CONNECTING || state == VpnState.RECONNECTING) {
                                    Modifier.rotate(spinRotation)
                                } else Modifier
                            )
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Text under icon
                Text(
                    text = when (state) {
                        VpnState.CONNECTED -> "CONNECTED"
                        VpnState.CONNECTING -> "VERIFYING"
                        VpnState.RECONNECTING -> "RETRYING"
                        VpnState.DISCONNECTING -> "EXITING"
                        else -> "Tap to Connect"
                    },
                    color = Color(0xFF6750A4),
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    letterSpacing = 1.2.sp
                )
            }
        }
    }
}

@Composable
fun LiveNetworkMetricsCard(rx: Long, tx: Long) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Color(0xFFE7E0EC))
            .border(1.dp, Color(0xFFCAC4D0).copy(alpha = 0.5f), RoundedCornerShape(24.dp))
            .padding(16.dp),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = "Download State",
                    tint = Color(0xFF10B981),
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "DOWNLOAD",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF6750A4),
                    letterSpacing = 0.5.sp
                )
            }
            Text(
                text = formatBytes(rx),
                color = Color(0xFF1D1B20),
                fontWeight = FontWeight.ExtraBold,
                fontSize = 18.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        VerticalDivider(
            color = Color(0xFFCAC4D0),
            modifier = Modifier.height(36.dp)
        )

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.KeyboardArrowUp,
                    contentDescription = "Upload State",
                    tint = Color(0xFF6750A4),
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "UPLOAD",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF6750A4),
                    letterSpacing = 0.5.sp
                )
            }
            Text(
                text = formatBytes(tx),
                color = Color(0xFF1D1B20),
                fontWeight = FontWeight.ExtraBold,
                fontSize = 18.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

@Composable
fun ActiveProfileCard(
    selectedProfile: VpnProfile?,
    onProfileSelectClick: () -> Unit,
    onAddProfileClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Color(0xFFE7E0EC))
            .border(1.dp, Color(0xFFCAC4D0).copy(alpha = 0.5f), RoundedCornerShape(24.dp))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .clickable { onProfileSelectClick() },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "Profile icon",
                    tint = Color(0xFF6750A4),
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "CURRENT SERVER",
                    color = Color(0xFF49454F),
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    letterSpacing = 0.5.sp
                )
                Text(
                    text = selectedProfile?.name ?: "No Profile Selected",
                    color = Color(0xFF1D1B20),
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
                Text(
                    text = selectedProfile?.let { "${it.username}@${it.server}" } ?: "Create custom configurations to connect",
                    color = Color(0xFF49454F),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Icon(
                imageVector = Icons.Default.KeyboardArrowDown,
                contentDescription = "Expand menu",
                tint = Color(0xFF49454F),
                modifier = Modifier.size(24.dp)
            )
        }

        IconButton(
            onClick = onAddProfileClick,
            modifier = Modifier
                .padding(start = 8.dp)
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF6750A4))
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = "Add new server profile",
                tint = Color.White
            )
        }
    }
}

@Composable
fun VpnLogConsole(
    logs: List<LogEntry>,
    onClearClick: () -> Unit,
    onCopyClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()

    // Automatically scroll to the bottom when new logs are emitted
    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty()) {
            listState.animateScrollToItem(logs.size - 1)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Color(0xFFEADDFF).copy(alpha = 0.15f))
            .border(1.dp, Color(0xFFCAC4D0).copy(alpha = 0.3f), RoundedCornerShape(24.dp))
    ) {
        // Log Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFFE7E0EC))
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF10B981))
                )
                Text(
                    text = "DIAGNOSTIC TUNNEL LOGGER",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF49454F),
                    letterSpacing = 1.sp
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(onClick = onCopyClick, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = "Copy logs icon",
                        tint = Color(0xFF49454F),
                        modifier = Modifier.size(16.dp)
                    )
                }
                IconButton(onClick = onClearClick, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Clear logs icon",
                        tint = Color(0xFF49454F),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        // Log Console List
        if (logs.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Logger inactive. Toggle connection to view full handshakes...",
                    color = Color(0xFF49454F),
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(logs, key = { it.id }) { log ->
                    val color = when (log.level) {
                        LogLevel.ERROR -> Color(0xFFB3261E)
                        LogLevel.WARN -> Color(0xFFF59E0B)
                        LogLevel.INFO -> Color(0xFF6750A4)
                        LogLevel.DEBUG -> Color(0xFF49454F)
                    }
                    val formattedTime = remember(log.timestamp) {
                        val sdf = java.text.SimpleDateFormat("HH:mm:ss.SSS", java.util.Locale.getDefault())
                        sdf.format(java.util.Date(log.timestamp))
                    }
                    Text(
                        text = "$formattedTime [${log.tag}] ${log.message}",
                        color = color,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 15.sp,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
fun ProfileSelectionDialog(
    profiles: List<VpnProfile>,
    selectedId: Int,
    onDismiss: () -> Unit,
    onSelect: (VpnProfile) -> Unit,
    onDelete: (VpnProfile) -> Unit,
    onEdit: (VpnProfile) -> Unit,
    onAddClick: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Select Server",
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = Color(0xFF1D1B20)
                )
                IconButton(onClick = onAddClick) {
                    Icon(imageVector = Icons.Default.Add, contentDescription = "Add New", tint = Color(0xFF6750A4))
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 300.dp)
            ) {
                if (profiles.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No custom PPTP servers configured.",
                            textAlign = TextAlign.Center,
                            color = Color(0xFF49454F)
                        )
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(profiles) { profile ->
                            val isSelected = profile.id == selectedId
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isSelected) Color(0xFFEADDFF) else Color(0xFFE7E0EC))
                                    .border(
                                        1.dp,
                                        if (isSelected) Color(0xFF6750A4) else Color(0xFFCAC4D0).copy(alpha = 0.5f),
                                        RoundedCornerShape(12.dp)
                                    )
                                    .clickable { onSelect(profile) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(if (isSelected) Color(0xFF10B981) else Color(0xFF49454F))
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = profile.name,
                                        color = Color(0xFF1D1B20),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        text = profile.server,
                                        color = Color(0xFF49454F),
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                
                                IconButton(onClick = { onEdit(profile) }, modifier = Modifier.size(32.dp)) {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = "Edit Profile",
                                        tint = Color(0xFF49454F),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                IconButton(onClick = { onDelete(profile) }, modifier = Modifier.size(32.dp)) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = "Delete Profile",
                                        tint = Color(0xFFB3261E),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = Color(0xFF6750A4), fontWeight = FontWeight.Bold)
            }
        },
        containerColor = Color(0xFFFEF7FF),
        shape = RoundedCornerShape(20.dp)
    )
}

@Composable
fun AddEditProfileDialog(
    profile: VpnProfile?,
    onDismiss: () -> Unit,
    onSave: (name: String, server: String, username: String, password: String, mppe: Boolean, dns: String) -> Unit
) {
    var name by remember { mutableStateOf(profile?.name ?: "") }
    var server by remember { mutableStateOf(profile?.server ?: "") }
    var username by remember { mutableStateOf(profile?.username ?: "") }
    var password by remember { mutableStateOf(profile?.password ?: "") }
    var mppeEnabled by remember { mutableStateOf(profile?.mppeEnabled ?: true) }
    var dnsServer by remember { mutableStateOf(profile?.dnsServer ?: "8.8.8.8") }

    var errors by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (profile == null) "Configure Client" else "Edit PPTP Credentials",
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = Color(0xFF1D1B20)
            )
        },
        text = {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    if (errors != null) {
                        Text(
                            text = errors ?: "",
                            color = Color(0xFFB3261E),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                item {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Profile Name") },
                        placeholder = { Text("e.g. Work VPN") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("profile_name_input"),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color(0xFF6750A4),
                            unfocusedBorderColor = Color(0xFFCAC4D0),
                            focusedLabelColor = Color(0xFF6750A4),
                            unfocusedLabelColor = Color(0xFF49454F),
                            focusedTextColor = Color(0xFF1D1B20),
                            unfocusedTextColor = Color(0xFF1D1B20),
                            cursorColor = Color(0xFF6750A4)
                        )
                    )
                }

                item {
                    OutlinedTextField(
                        value = server,
                        onValueChange = { server = it },
                        label = { Text("PPTP Gateway Server") },
                        placeholder = { Text("vpn.example.com") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("vpn_server_input"),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color(0xFF6750A4),
                            unfocusedBorderColor = Color(0xFFCAC4D0),
                            focusedLabelColor = Color(0xFF6750A4),
                            unfocusedLabelColor = Color(0xFF49454F),
                            focusedTextColor = Color(0xFF1D1B20),
                            unfocusedTextColor = Color(0xFF1D1B20),
                            cursorColor = Color(0xFF6750A4)
                        )
                    )
                }

                item {
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Username") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("username_input"),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color(0xFF6750A4),
                            unfocusedBorderColor = Color(0xFFCAC4D0),
                            focusedLabelColor = Color(0xFF6750A4),
                            unfocusedLabelColor = Color(0xFF49454F),
                            focusedTextColor = Color(0xFF1D1B20),
                            unfocusedTextColor = Color(0xFF1D1B20),
                            cursorColor = Color(0xFF6750A4)
                        )
                    )
                }

                item {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("password_input"),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color(0xFF6750A4),
                            unfocusedBorderColor = Color(0xFFCAC4D0),
                            focusedLabelColor = Color(0xFF6750A4),
                            unfocusedLabelColor = Color(0xFF49454F),
                            focusedTextColor = Color(0xFF1D1B20),
                            unfocusedTextColor = Color(0xFF1D1B20),
                            cursorColor = Color(0xFF6750A4)
                        )
                    )
                }

                item {
                    OutlinedTextField(
                        value = dnsServer,
                        onValueChange = { dnsServer = it },
                        label = { Text("Preferred DNS Server IP") },
                        placeholder = { Text("8.8.8.8") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color(0xFF6750A4),
                            unfocusedBorderColor = Color(0xFFCAC4D0),
                            focusedLabelColor = Color(0xFF6750A4),
                            unfocusedLabelColor = Color(0xFF49454F),
                            focusedTextColor = Color(0xFF1D1B20),
                            unfocusedTextColor = Color(0xFF1D1B20),
                            cursorColor = Color(0xFF6750A4)
                        )
                    )
                }

                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { mppeEnabled = !mppeEnabled },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Require MPPE Cipher (128-bit)",
                            color = Color(0xFF1D1B20),
                            fontSize = 14.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Checkbox(
                            checked = mppeEnabled,
                            onCheckedChange = { mppeEnabled = it },
                            colors = CheckboxDefaults.colors(
                                checkedColor = Color(0xFF6750A4),
                                uncheckedColor = Color(0xFF49454F)
                            )
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isBlank() || server.isBlank() || username.isBlank() || password.isBlank()) {
                        errors = "All profile credential fields must be filled!"
                    } else {
                        onSave(name, server, username, password, mppeEnabled, dnsServer)
                    }
                },
                modifier = Modifier.testTag("save_profile_button"),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6750A4))
            ) {
                Text("Save Server", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = Color(0xFF6750A4))
            }
        },
        containerColor = Color(0xFFFEF7FF),
        shape = RoundedCornerShape(20.dp)
    )
}

fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val exp = (Math.log(bytes.toDouble()) / Math.log(1024.0)).toInt()
    val pre = "KMGTPE"[exp - 1] + ""
    return String.format("%.2f %sB", bytes / Math.pow(1024.0, exp.toDouble()), pre)
}
