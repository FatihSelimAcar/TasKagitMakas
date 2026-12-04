package com.okul.taskagitmakas

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.*
import kotlinx.coroutines.delay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

// ---------- RENKLER (sade koyu tema) ----------
val BgColor = Color(0xFF0B1020)
val SurfaceColor = Color(0xFF182036)
val Night1 = Color(0xFF0B1020)
val Night2 = Color(0xFF1B1646)
val Panel = Color(0xFF182036)
val PanelBorder = Color(0xFF2E3A59)
val TextHi = Color(0xFFF8FAFC)
val TextLo = Color(0xFF94A3B8)
val Gold = Color(0xFFFBBF24)
val Indigo = Color(0xFF6366F1)
val WinGreen = Color(0xFF22C55E)
val LoseRed = Color(0xFFEF4444)
val DrawAmber = Color(0xFFF59E0B)

const val ROUND_SECONDS = 8

enum class Move(val emoji: String, val label: String) {
    ROCK("✊", "Taş"),
    PAPER("✋", "Kağıt"),
    SCISSORS("✌️", "Makas")
}

enum class ScreenState {
    NAME_SETUP, MENU, SOLO, LOBBY, GROUP_GAME
}

data class RoomPlayer(
    val id: String,
    val name: String,
    val move: Move? = null,
    val score: Int = 0
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(background = BgColor, surface = SurfaceColor)) {
                Surface(modifier = Modifier.fillMaxSize(), color = Color.Transparent) {
                    SimpleRpsApp()
                }
            }
        }
    }
}

@Composable
fun SimpleRpsApp() {
    val context = LocalContext.current
    var screen by remember { mutableStateOf(ScreenState.NAME_SETUP) }
    var playerName by remember { mutableStateOf("") }

    val connectionsClient = remember { Nearby.getConnectionsClient(context) }
    val serviceId = "com.okul.taskagitmakas.sade.v6"

    var isHost by remember { mutableStateOf(false) }
    var roomCode by remember { mutableStateOf("") }
    var statusMessage by remember { mutableStateOf("Oda kur veya yakındaki odaya katıl.") }
    var logMessage by remember { mutableStateOf("Hazır") }

    val peers = remember { mutableStateMapOf<String, RoomPlayer>() }
    var myScore by remember { mutableIntStateOf(0) }
    var myMove by remember { mutableStateOf<Move?>(null) }
    var roster by remember { mutableStateOf<List<RoomPlayer>>(emptyList()) }

    val requiredPermissions = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_ADVERTISE,
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.NEARBY_WIFI_DEVICES
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_ADVERTISE,
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.ACCESS_FINE_LOCATION
            )
        } else {
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        }
    }

    fun isBluetoothOn(): Boolean {
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter: BluetoothAdapter? = manager?.adapter
        return adapter?.isEnabled == true
    }

    fun isLocationOn(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return true
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        return lm?.isLocationEnabled == true
    }

    val btLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (isBluetoothOn()) {
            statusMessage = "Bluetooth açık. Oda kurabilir veya katılabilirsin."
            logMessage = "Bluetooth aktif"
        } else {
            statusMessage = "Bluetooth kapalı. Lütfen Bluetooth'u aç."
            logMessage = "Bluetooth kapalı"
        }
    }

    fun checkSensorsAndGo(onOk: () -> Unit) {
        if (!isBluetoothOn()) {
            logMessage = "Bluetooth açma istendi"
            btLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            return
        }
        if (!isLocationOn()) {
            logMessage = "Konum kapalı"
            statusMessage = "Yakın cihazları bulmak için Konum (GPS) açık olmalı."
            context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            return
        }
        onOk()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grantedMap ->
        if (grantedMap.values.all { it }) {
            checkSensorsAndGo {
                statusMessage = "İzinler tamam. Oda kur veya katıl."
                screen = ScreenState.LOBBY
            }
        } else {
            val missing = grantedMap.filterValues { !it }.keys.joinToString(", ")
            statusMessage = "Eksik izin: $missing"
            logMessage = "İzin eksik: $missing"
            Toast.makeText(context, "Bağlantı için gerekli izinleri ver.", Toast.LENGTH_LONG).show()
        }
    }

    fun syncRoster() {
        if (!isHost) return
        val all = mutableListOf<RoomPlayer>()
        all.add(RoomPlayer("HOST", playerName, myMove, myScore))
        all.addAll(peers.values)
        roster = all

        val encoded = all.joinToString(";") { p ->
            val safeName = p.name.replace(":", "").replace(";", "").replace("|", "")
            "${p.id}:$safeName:${p.move?.name ?: "NONE"}:${p.score}"
        }
        val payload = Payload.fromBytes("ROSTER|$encoded".toByteArray(Charsets.UTF_8))
        peers.keys.forEach { endpointId ->
            connectionsClient.sendPayload(endpointId, payload)
        }
    }

    val payloadCallback = remember {
        object : PayloadCallback() {
            override fun onPayloadReceived(endpointId: String, payload: Payload) {
                val msg = payload.asBytes()?.toString(Charsets.UTF_8) ?: return
                when {
                    msg.startsWith("HELLO:") -> {
                        val name = msg.removePrefix("HELLO:").ifBlank { "Oyuncu" }
                        val prev = peers[endpointId]
                        peers[endpointId] = RoomPlayer(endpointId, name, prev?.move, prev?.score ?: 0)
                        if (isHost) syncRoster()
                    }
                    msg.startsWith("MOVE:") -> {
                        val move = runCatching { Move.valueOf(msg.removePrefix("MOVE:")) }.getOrNull() ?: return
                        if (isHost) {
                            peers[endpointId]?.let { peers[endpointId] = it.copy(move = move) }
                            syncRoster()
                        }
                    }
                    msg == "START_GAME" -> {
                        myMove = null
                        screen = ScreenState.GROUP_GAME
                    }
                    msg == "RESET_ROUND" -> {
                        myMove = null
                        if (isHost) {
                            peers.keys.forEach { k ->
                                peers[k]?.let { peers[k] = it.copy(move = null) }
                            }
                            syncRoster()
                        }
                    }
                    msg.startsWith("ROSTER|") -> {
                        val raw = msg.removePrefix("ROSTER|")
                        if (raw.isNotBlank()) {
                            roster = raw.split(";").mapNotNull { item ->
                                val parts = item.split(":")
                                if (parts.size == 4) {
                                    val pId = parts[0]
                                    val pName = parts[1]
                                    val pMove = if (parts[2] == "NONE") null else runCatching { Move.valueOf(parts[2]) }.getOrNull()
                                    val pScore = parts[3].toIntOrNull() ?: 0
                                    if (pName == playerName) myScore = pScore
                                    RoomPlayer(pId, pName, pMove, pScore)
                                } else null
                            }
                        }
                    }
                }
            }

            override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) {}
        }
    }

    val lifecycleCallback = remember {
        object : ConnectionLifecycleCallback() {
            override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
                logMessage = "İstek: ${info.endpointName}"
                connectionsClient.acceptConnection(endpointId, payloadCallback)
                peers[endpointId] = RoomPlayer(endpointId, info.endpointName)
                statusMessage = "${info.endpointName} bağlanıyor..."
            }

            override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
                when (result.status.statusCode) {
                    ConnectionsStatusCodes.STATUS_OK -> {
                        logMessage = "Bağlandı: $endpointId"
                        val hello = Payload.fromBytes("HELLO:$playerName".toByteArray(Charsets.UTF_8))
                        connectionsClient.sendPayload(endpointId, hello)
                        if (isHost) {
                            statusMessage = "Oda Kodu: $roomCode • ${peers.size + 1} Oyuncu"
                            syncRoster()
                        } else {
                            connectionsClient.stopDiscovery()
                            statusMessage = "Odaya bağlandın. Kurucunun başlatmasını bekle."
                        }
                    }
                    ConnectionsStatusCodes.STATUS_CONNECTION_REJECTED -> {
                        peers.remove(endpointId)
                        statusMessage = "Bağlantı reddedildi."
                        logMessage = "Reddedildi"
                    }
                    else -> {
                        peers.remove(endpointId)
                        statusMessage = "Bağlantı hatası (${result.status.statusCode})"
                        logMessage = "Hata: ${result.status.statusCode}"
                    }
                }
            }

            override fun onDisconnected(endpointId: String) {
                peers.remove(endpointId)
                logMessage = "Ayrıldı: $endpointId"
                if (isHost) {
                    syncRoster()
                    statusMessage = "Bir oyuncu ayrıldı • ${peers.size + 1} Oyuncu"
                } else {
                    statusMessage = "Bağlantı koptu."
                    screen = ScreenState.MENU
                }
            }
        }
    }

    fun hostRoom() {
        checkSensorsAndGo {
            connectionsClient.stopAdvertising()
            connectionsClient.stopDiscovery()
            connectionsClient.stopAllEndpoints()
            peers.clear()
            myScore = 0
            myMove = null
            isHost = true
            roomCode = Random.nextInt(1000, 9999).toString()
            statusMessage = "Oda açıldı (Kod: $roomCode)\nArkadaşların 'Odaya Katıl'a bassın."
            logMessage = "Yayın açık: $roomCode"
            roster = listOf(RoomPlayer("HOST", playerName, null, 0))

            val opts = AdvertisingOptions.Builder().setStrategy(Strategy.P2P_CLUSTER).build()
            connectionsClient.startAdvertising("$playerName-$roomCode", serviceId, lifecycleCallback, opts)
                .addOnSuccessListener { logMessage = "Oda aktif: $roomCode" }
                .addOnFailureListener { e ->
                    statusMessage = "Oda açılamadı: ${e.localizedMessage ?: "Hata"}"
                    logMessage = "Hata: ${e.message}"
                }
        }
    }

    fun joinRoom() {
        checkSensorsAndGo {
            connectionsClient.stopAdvertising()
            connectionsClient.stopDiscovery()
            connectionsClient.stopAllEndpoints()
            peers.clear()
            myScore = 0
            myMove = null
            isHost = false
            statusMessage = "Yakındaki odalar aranıyor..."
            logMessage = "Aranıyor"

            val opts = DiscoveryOptions.Builder().setStrategy(Strategy.P2P_CLUSTER).build()
            connectionsClient.startDiscovery(serviceId, object : EndpointDiscoveryCallback() {
                override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
                    statusMessage = "Oda bulundu: ${info.endpointName}\nBağlanılıyor..."
                    logMessage = "Bulundu: ${info.endpointName}"
                    connectionsClient.requestConnection(playerName, endpointId, lifecycleCallback)
                        .addOnFailureListener { err -> logMessage = "İstek hatası: ${err.message}" }
                }

                override fun onEndpointLost(endpointId: String) {
                    logMessage = "Oda kayboldu: $endpointId"
                }
            }, opts).addOnFailureListener { e ->
                statusMessage = "Arama başlatılamadı: ${e.localizedMessage ?: "Hata"}"
                logMessage = "Hata: ${e.message}"
            }
        }
    }

    fun closeConnections() {
        connectionsClient.stopAdvertising()
        connectionsClient.stopDiscovery()
        connectionsClient.stopAllEndpoints()
        peers.clear()
        roster = emptyList()
        myMove = null
        logMessage = "Bağlantı kapalı"
    }

    GameBackground {
        when (screen) {
            ScreenState.NAME_SETUP -> NameSetupScreen(
                initialName = playerName,
                onSave = { name ->
                    playerName = name.trim()
                    screen = ScreenState.MENU
                }
            )

            ScreenState.MENU -> SimpleMenuScreen(
                playerName = playerName,
                onEditName = { screen = ScreenState.NAME_SETUP },
                onSolo = { screen = ScreenState.SOLO },
                onMultiplayer = {
                    val hasAll = requiredPermissions.all {
                        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
                    }
                    if (hasAll) {
                        checkSensorsAndGo {
                            statusMessage = "Oda kurabilir veya yakındaki bir odaya katılabilirsin."
                            screen = ScreenState.LOBBY
                        }
                    } else {
                        permissionLauncher.launch(requiredPermissions)
                    }
                }
            )

            ScreenState.SOLO -> SimpleSoloScreen(
                playerName = playerName,
                onBack = { screen = ScreenState.MENU }
            )

            ScreenState.LOBBY -> SimpleLobbyScreen(
                playerName = playerName,
                isHost = isHost,
                statusText = statusMessage,
                logText = logMessage,
                peers = peers.values.toList(),
                onHost = { hostRoom() },
                onJoin = { joinRoom() },
                onStartGame = {
                    connectionsClient.stopAdvertising()
                    myMove = null
                    syncRoster()
                    val start = Payload.fromBytes("START_GAME".toByteArray(Charsets.UTF_8))
                    peers.keys.forEach { connectionsClient.sendPayload(it, start) }
                    screen = ScreenState.GROUP_GAME
                },
                onBack = {
                    closeConnections()
                    screen = ScreenState.MENU
                }
            )

            ScreenState.GROUP_GAME -> SimpleGroupGameScreen(
                playerName = playerName,
                isHost = isHost,
                myMove = myMove,
                roster = roster,
                onPickMove = { move ->
                    myMove = move
                    if (isHost) {
                        syncRoster()
                    } else {
                        peers.keys.firstOrNull()?.let { hostId ->
                            val p = Payload.fromBytes("MOVE:${move.name}".toByteArray(Charsets.UTF_8))
                            connectionsClient.sendPayload(hostId, p)
                        }
                    }
                },
                onNextRound = { winners ->
                    if (isHost) {
                        if (winners.contains(playerName)) myScore++
                        peers.forEach { (id, peer) ->
                            val updated = if (winners.contains(peer.name)) peer.score + 1 else peer.score
                            peers[id] = peer.copy(move = null, score = updated)
                        }
                        myMove = null
                        syncRoster()
                        val reset = Payload.fromBytes("RESET_ROUND".toByteArray(Charsets.UTF_8))
                        peers.keys.forEach { connectionsClient.sendPayload(it, reset) }
                    }
                },
                onBack = {
                    closeConnections()
                    screen = ScreenState.MENU
                }
            )
        }
    }
}

// =====================================================================
//                       TASARIM BİLEŞENLERİ
// =====================================================================

@Composable
fun GameBackground(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Night1, Night2)))
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = (-120).dp)
                .size(420.dp)
                .background(
                    Brush.radialGradient(listOf(Color(0x33818CF8), Color.Transparent)),
                    CircleShape
                )
        )
        content()
    }
}

@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    if (onClick != null) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(18.dp),
            color = Panel,
            border = BorderStroke(1.5.dp, PanelBorder),
            modifier = modifier,
            content = content
        )
    } else {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = Panel,
            border = BorderStroke(1.5.dp, PanelBorder),
            modifier = modifier,
            content = content
        )
    }
}

@Composable
fun Avatar(name: String, color: Color, size: Int = 38) {
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(color),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = name.trim().take(1).uppercase().ifBlank { "?" },
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = (size * 0.45f).sp
        )
    }
}

@Composable
fun PrimaryButton(
    text: String,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = color,
            disabledContainerColor = Panel
        ),
        modifier = modifier.height(52.dp)
    ) {
        Text(
            text,
            color = if (enabled) Color.White else TextLo,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp
        )
    }
}

@Composable
fun CountdownBar(secondsLeft: Int, total: Int) {
    val frac by animateFloatAsState(
        targetValue = secondsLeft.coerceAtLeast(0).toFloat() / total.toFloat(),
        animationSpec = tween(900, easing = LinearEasing),
        label = "bar"
    )
    val barColor = if (secondsLeft <= 3) LoseRed else Gold
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = "⏱ $secondsLeft sn • seçmezsen rastgele seçilir",
            fontSize = 13.sp,
            color = TextLo
        )
        Spacer(modifier = Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(PanelBorder)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(frac)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(4.dp))
                    .background(barColor)
            )
        }
    }
}

@Composable
fun ResultBanner(text: String, color: Color) {
    val scale = remember { Animatable(0.6f) }
    LaunchedEffect(text) {
        scale.snapTo(0.6f)
        scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = color,
        modifier = Modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value }
    ) {
        Text(
            text = text,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 10.dp)
        )
    }
}

// ---------- Yandan kayarak çıkan el ----------
@Composable
fun SlideHand(move: Move?, waiting: Boolean, fromLeft: Boolean, modifier: Modifier = Modifier) {
    val visible = move != null || waiting
    val hidden = if (fromLeft) (-220).dp else 220.dp
    val x by animateDpAsState(
        targetValue = if (visible) 0.dp else hidden,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "slide"
    )
    val infinite = rememberInfiniteTransition(label = "shake")
    val shake by infinite.animateFloat(
        initialValue = -12f,
        targetValue = 12f,
        animationSpec = infiniteRepeatable(tween(130, easing = LinearEasing), RepeatMode.Reverse),
        label = "shakeVal"
    )
    val base = if (fromLeft) 90f else -90f
    val face = if (waiting || move == null) "✊" else move.emoji

    Text(
        text = face,
        fontSize = 104.sp,
        modifier = modifier
            .offset(x = x)
            .graphicsLayer {
                rotationZ = base + (if (waiting) shake else 0f)
                alpha = if (visible) 1f else 0f
            }
    )
}

// ---------- Havai fişek ----------
private class Burst(
    val cx: Float,
    val cy: Float,
    val delay: Float,
    val color: Color,
    val angles: List<Float>,
    val speed: Float
)

@Composable
fun Fireworks(trigger: Int) {
    val progress = remember { Animatable(0f) }
    val bursts = remember(trigger) {
        val palette = listOf(
            Gold, Color(0xFFF472B6), Color(0xFF38BDF8), Color(0xFF4ADE80), Color(0xFFFB923C)
        )
        List(4) { i ->
            Burst(
                cx = 0.2f + 0.6f * Random.nextFloat(),
                cy = 0.10f + 0.22f * Random.nextFloat(),
                delay = i * 0.14f,
                color = palette[Random.nextInt(palette.size)],
                angles = List(22) { k -> (k * (2 * PI / 22)).toFloat() + Random.nextFloat() * 0.2f },
                speed = 110f + Random.nextFloat() * 90f
            )
        }
    }
    LaunchedEffect(trigger) {
        if (trigger > 0) {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(1900, easing = LinearEasing))
        }
    }
    val p = progress.value
    if (p > 0f && p < 1f) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            bursts.forEach { b ->
                val t = ((p - b.delay) / (1f - b.delay)).coerceIn(0f, 1f)
                if (t > 0f && t < 1f) {
                    val ease = 1f - (1f - t) * (1f - t)
                    val alpha = (1f - t).coerceIn(0f, 1f)
                    b.angles.forEach { a ->
                        val dist = b.speed * density * ease
                        val x = size.width * b.cx + cos(a) * dist
                        val y = size.height * b.cy + sin(a) * dist + 90f * density * t * t
                        drawCircle(
                            color = b.color.copy(alpha = alpha),
                            radius = 4.5f * density * (1f - 0.5f * t),
                            center = Offset(x, y)
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = alpha * 0.8f),
                            radius = 2.2f * density,
                            center = Offset(
                                size.width * b.cx + cos(a) * dist * 0.55f,
                                size.height * b.cy + sin(a) * dist * 0.55f + 50f * density * t * t
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun NameSetupScreen(initialName: String, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(initialName) }
    val infinite = rememberInfiniteTransition(label = "logo")
    val wobble by infinite.animateFloat(
        initialValue = -8f,
        targetValue = 8f,
        animationSpec = infiniteRepeatable(tween(800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "wobble"
    )

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(top = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("✊", fontSize = 52.sp, modifier = Modifier.graphicsLayer { rotationZ = wobble })
                Text("✋", fontSize = 52.sp, modifier = Modifier.graphicsLayer { rotationZ = -wobble })
                Text("✌️", fontSize = 52.sp, modifier = Modifier.graphicsLayer { rotationZ = wobble })
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "Taş Kağıt Makas",
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                color = TextHi,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Oyuncu adını gir ve başla.",
                fontSize = 15.sp,
                color = TextLo
            )
            Spacer(modifier = Modifier.height(28.dp))
            OutlinedTextField(
                value = text,
                onValueChange = { if (it.length <= 16) text = it },
                singleLine = true,
                placeholder = { Text("Adın", color = TextLo) },
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Panel,
                    unfocusedContainerColor = Panel,
                    focusedBorderColor = Indigo,
                    unfocusedBorderColor = PanelBorder,
                    focusedTextColor = TextHi,
                    unfocusedTextColor = TextHi,
                    cursorColor = Indigo
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }

        PrimaryButton(
            text = "Devam Et",
            color = Indigo,
            enabled = text.trim().length >= 2,
            onClick = { onSave(text) },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
fun SimpleMenuScreen(
    playerName: String,
    onEditName: () -> Unit,
    onSolo: () -> Unit,
    onMultiplayer: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(playerName, Indigo, 44)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text("Oyuncu", fontSize = 12.sp, color = TextLo)
                        Text(playerName, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextHi)
                    }
                }
                TextButton(onClick = onEditName) {
                    Text("Adı Değiştir", color = Indigo, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Mod Seç", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TextHi)

            AppCard(onClick = onSolo, modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)).background(WinGreen.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) { Text("🤖", fontSize = 28.sp) }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column {
                        Text("Tek Kişilik (Bot)", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = TextHi)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text("Bota karşı oyna, skor yap, seri yakala.", fontSize = 13.sp, color = TextLo)
                    }
                }
            }

            AppCard(onClick = onMultiplayer, modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)).background(Indigo.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) { Text("👥", fontSize = 28.sp) }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column {
                        Text("Çok Oyunculu", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = TextHi)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text("Yakındaki telefonlarla oda kur, yarış.", fontSize = 13.sp, color = TextLo)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
fun SimpleLobbyScreen(
    playerName: String,
    isHost: Boolean,
    statusText: String,
    logText: String,
    peers: List<RoomPlayer>,
    onHost: () -> Unit,
    onJoin: () -> Unit,
    onStartGame: () -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column {
            SimpleTopBar(title = "Oda Ekranı", onBack = onBack)
            Spacer(modifier = Modifier.height(16.dp))

            AppCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(statusText, fontSize = 15.sp, color = TextHi)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(logText, fontSize = 12.sp, color = TextLo)
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton("Oda Kur", Indigo, onHost, Modifier.weight(1f))
                OutlinedButton(
                    onClick = onJoin,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.5.dp, Indigo),
                    modifier = Modifier.weight(1f).height(52.dp)
                ) {
                    Text("Odaya Katıl", color = Indigo, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
            Text(
                "Oyuncular (${peers.size + 1})",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextLo
            )
            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    SimplePlayerRow(
                        name = "$playerName (Sen)",
                        rightText = if (isHost) "👑 Kurucu" else "Hazır",
                        rightColor = Gold
                    )
                }
                items(peers) { p ->
                    SimplePlayerRow(name = p.name, rightText = "Bağlı", rightColor = WinGreen)
                }
            }
        }

        if (isHost && peers.isNotEmpty()) {
            PrimaryButton(
                text = "Oyunu Başlat",
                color = WinGreen,
                onClick = onStartGame,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

// ---------- TEK KİŞİLİK: modlar, zorluk, seviye ----------
enum class SoloMode(val emoji: String, val label: String, val desc: String) {
    CLASSIC("🎮", "Klasik", "Sınırsız oyna, skor ve seri yap."),
    TOURNAMENT("🏆", "Turnuva", "Çeyrek, yarı, final: 3 botu yen, şampiyon ol."),
    SURVIVAL("❤️", "Hayatta Kal", "3 canın var. Kaybedersen bir can gider.")
}

enum class Difficulty(val label: String, val emoji: String, val xp: Int, val desc: String) {
    EASY("Kolay", "🙂", 10, "Bot rastgele oynar."),
    MEDIUM("Orta", "😎", 15, "Bot son hamlene göre tahmin eder."),
    HARD("Zor", "😈", 25, "Bot en çok seçtiğin hamleyi öğrenir.")
}

enum class SoloPhase { PICK, COUNT, REVEAL }
enum class EndKind { STAGE_CLEAR, CHAMPION, ELIMINATED, GAME_OVER }

val StageNames = listOf("Çeyrek Final", "Yarı Final", "Final")

fun stageDifficulty(stage: Int): Difficulty = when (stage) {
    0 -> Difficulty.EASY
    1 -> Difficulty.MEDIUM
    else -> Difficulty.HARD
}

// Verilen hamleyi yenen hamle
fun counterOf(m: Move): Move = when (m) {
    Move.ROCK -> Move.PAPER
    Move.PAPER -> Move.SCISSORS
    Move.SCISSORS -> Move.ROCK
}

// 1 = ben kazandım, 0 = berabere, -1 = bot kazandı
fun outcomeOf(me: Move, bot: Move): Int = when {
    me == bot -> 0
    counterOf(bot) == me -> 1
    else -> -1
}

fun xpNeeded(level: Int): Int = 40 + level * 20

fun botChoose(diff: Difficulty, history: List<Move>): Move {
    val r = Random.nextFloat()
    return when (diff) {
        Difficulty.EASY -> Move.entries.random()
        Difficulty.MEDIUM ->
            if (history.isNotEmpty() && r < 0.45f) counterOf(history.last()) else Move.entries.random()
        Difficulty.HARD -> {
            if (history.size >= 2) {
                val favorite = history.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
                when {
                    r < 0.5f && favorite != null -> counterOf(favorite)
                    r < 0.75f -> counterOf(history.last())
                    else -> Move.entries.random()
                }
            } else Move.entries.random()
        }
    }
}

// ---------- Ateş efekti (3 seri) ----------
private class FireParticle(
    val fx: Float,
    val spd: Float,
    val rad: Float,
    val dly: Float,
    val col: Color,
    val sway: Float
)

@Composable
fun FireOverlay(trigger: Int, label: String) {
    val progress = remember { Animatable(0f) }
    val particles = remember(trigger) {
        val palette = listOf(Color(0xFFFF4500), Color(0xFFFF8C00), Color(0xFFFFD700), Color(0xFFEF4444))
        List(80) {
            FireParticle(
                fx = Random.nextFloat(),
                spd = 0.6f + Random.nextFloat() * 0.7f,
                rad = 6f + Random.nextFloat() * 14f,
                dly = Random.nextFloat() * 0.35f,
                col = palette[Random.nextInt(palette.size)],
                sway = Random.nextFloat() * 2f - 1f
            )
        }
    }
    LaunchedEffect(trigger) {
        if (trigger > 0) {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(2400, easing = LinearEasing))
        }
    }
    val p = progress.value
    if (p > 0f && p < 1f) {
        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRect(
                    brush = Brush.verticalGradient(
                        listOf(Color.Transparent, Color(0xAAFF4500)),
                        startY = size.height * 0.4f,
                        endY = size.height
                    ),
                    alpha = (1f - p).coerceIn(0f, 1f)
                )
                particles.forEach { f ->
                    val t = ((p - f.dly) / (1f - f.dly)).coerceIn(0f, 1f)
                    if (t > 0f && t < 1f) {
                        val x = size.width * f.fx + sin(t * 8f) * 30f * density * f.sway
                        val y = size.height * (1.05f - t * f.spd * 1.1f)
                        drawCircle(
                            color = f.col.copy(alpha = (1f - t).coerceIn(0f, 1f)),
                            radius = f.rad * density * (1f - 0.6f * t),
                            center = Offset(x, y)
                        )
                    }
                }
            }
            val pulse = 1f + 0.08f * sin(p * 30f)
            val fade = if (p > 0.8f) (1f - p) * 5f else 1f
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFFB91C1C),
                modifier = Modifier
                    .align(Alignment.Center)
                    .graphicsLayer { scaleX = pulse; scaleY = pulse; alpha = fade.coerceIn(0f, 1f) }
            ) {
                Text(
                    text = label,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                )
            }
        }
    }
}

@Composable
fun CountNumber(n: Int, modifier: Modifier = Modifier) {
    val scale = remember { Animatable(1.7f) }
    LaunchedEffect(n) {
        scale.snapTo(1.7f)
        scale.animateTo(1f, tween(550, easing = FastOutSlowInEasing))
    }
    Text(
        text = "$n",
        fontSize = 72.sp,
        fontWeight = FontWeight.ExtraBold,
        color = Gold,
        modifier = modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value }
    )
}

@Composable
fun XpBar(level: Int, xp: Int) {
    val need = xpNeeded(level)
    val frac by animateFloatAsState(
        targetValue = (xp.toFloat() / need.toFloat()).coerceIn(0f, 1f),
        animationSpec = tween(600),
        label = "xp"
    )
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("⭐ Seviye $level", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Gold)
            Text("$xp / $need XP", fontSize = 12.sp, color = TextLo)
        }
        Spacer(modifier = Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(PanelBorder)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(frac)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(4.dp))
                    .background(Gold)
            )
        }
    }
}

@Composable
fun SelectCard(selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = Panel,
        border = BorderStroke(if (selected) 2.dp else 1.5.dp, if (selected) Gold else PanelBorder),
        modifier = modifier,
        content = content
    )
}

@Composable
fun SoloSetupScreen(
    level: Int,
    xp: Int,
    bestStreak: Int,
    totalWins: Int,
    mode: SoloMode,
    onMode: (SoloMode) -> Unit,
    difficulty: Difficulty,
    onDifficulty: (Difficulty) -> Unit,
    onStart: () -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())
        ) {
            SimpleTopBar(title = "Tek Kişilik", onBack = onBack)
            Spacer(modifier = Modifier.height(8.dp))

            AppCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    XpBar(level, xp)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        "🏆 Toplam galibiyet: $totalWins   •   🔥 En iyi seri: $bestStreak",
                        fontSize = 12.sp,
                        color = TextLo
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))
            Text("Mod", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextHi)
            Spacer(modifier = Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SoloMode.entries.forEach { m ->
                    SelectCard(selected = m == mode, onClick = { onMode(m) }, modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(m.emoji, fontSize = 28.sp)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(m.label, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextHi)
                                Text(m.desc, fontSize = 12.sp, color = TextLo)
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))
            Text("Zorluk", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextHi)
            Spacer(modifier = Modifier.height(8.dp))
            if (mode == SoloMode.TOURNAMENT) {
                Text(
                    "Turnuvada botlar aşama aşama zorlaşır: Kolay → Orta → Zor.",
                    fontSize = 13.sp,
                    color = TextLo
                )
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Difficulty.entries.forEach { d ->
                        SelectCard(selected = d == difficulty, onClick = { onDifficulty(d) }, modifier = Modifier.weight(1f)) {
                            Column(
                                modifier = Modifier.padding(vertical = 12.dp).fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(d.emoji, fontSize = 24.sp)
                                Text(d.label, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextHi)
                                Text("+${d.xp} XP", fontSize = 11.sp, color = Gold)
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(difficulty.desc, fontSize = 13.sp, color = TextLo)
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        PrimaryButton(text = "Başla ▶", color = Indigo, onClick = onStart, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
fun SimpleSoloScreen(playerName: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("rps_prefs", Context.MODE_PRIVATE) }

    // Kalıcı ilerleme
    var level by remember { mutableIntStateOf(prefs.getInt("level", 1)) }
    var xp by remember { mutableIntStateOf(prefs.getInt("xp", 0)) }
    var bestStreak by remember { mutableIntStateOf(prefs.getInt("best", 0)) }
    var totalWins by remember { mutableIntStateOf(prefs.getInt("wins", 0)) }

    // Menü seçimleri
    var inSetup by remember { mutableStateOf(true) }
    var mode by remember { mutableStateOf(SoloMode.CLASSIC) }
    var difficulty by remember { mutableStateOf(Difficulty.EASY) }

    // Maç durumu
    var matchId by remember { mutableIntStateOf(0) }
    var roundNo by remember { mutableIntStateOf(1) }
    var myScore by remember { mutableIntStateOf(0) }
    var botScore by remember { mutableIntStateOf(0) }
    var streak by remember { mutableIntStateOf(0) }
    var lives by remember { mutableIntStateOf(3) }
    var stage by remember { mutableIntStateOf(0) }
    var stageMy by remember { mutableIntStateOf(0) }
    var stageBot by remember { mutableIntStateOf(0) }
    var history by remember { mutableStateOf(listOf<Move>()) }
    var myMove by remember { mutableStateOf<Move?>(null) }
    var botMove by remember { mutableStateOf<Move?>(null) }
    var phase by remember { mutableStateOf(SoloPhase.PICK) }
    var countNum by remember { mutableIntStateOf(3) }
    var timeLeft by remember { mutableIntStateOf(ROUND_SECONDS) }

    // Efekt tetikleyicileri
    var celebrate by remember { mutableIntStateOf(0) }
    var fireTrigger by remember { mutableIntStateOf(0) }
    var shakeTrigger by remember { mutableIntStateOf(0) }
    var levelBanner by remember { mutableStateOf<Int?>(null) }
    var pendingEnd by remember { mutableStateOf<EndKind?>(null) }
    var endKind by remember { mutableStateOf<EndKind?>(null) }

    fun saveProgress() {
        prefs.edit()
            .putInt("level", level)
            .putInt("xp", xp)
            .putInt("best", bestStreak)
            .putInt("wins", totalWins)
            .apply()
    }

    fun addXp(amount: Int) {
        xp += amount
        var leveled = false
        while (xp >= xpNeeded(level)) {
            xp -= xpNeeded(level)
            level++
            leveled = true
        }
        if (leveled) {
            levelBanner = level
            celebrate++
        }
    }

    fun currentDifficulty(): Difficulty =
        if (mode == SoloMode.TOURNAMENT) stageDifficulty(stage) else difficulty

    fun startMatch() {
        myScore = 0
        botScore = 0
        streak = 0
        lives = 3
        stage = 0
        stageMy = 0
        stageBot = 0
        history = emptyList()
        myMove = null
        botMove = null
        phase = SoloPhase.PICK
        roundNo = 1
        matchId++
        endKind = null
        pendingEnd = null
        inSetup = false
    }

    fun nextRound() {
        myMove = null
        botMove = null
        phase = SoloPhase.PICK
        roundNo++
    }

    fun pick(m: Move) {
        if (phase != SoloPhase.PICK) return
        myMove = m
        botMove = botChoose(currentDifficulty(), history)
        history = history + m
        phase = SoloPhase.COUNT
    }

    fun resolveRound() {
        val mm = myMove ?: return
        val bm = botMove ?: return
        when (outcomeOf(mm, bm)) {
            1 -> {
                myScore++
                streak++
                totalWins++
                if (streak > bestStreak) bestStreak = streak
                celebrate++
                shakeTrigger++
                var gain = currentDifficulty().xp
                if (streak % 3 == 0) {
                    fireTrigger++
                    gain += 10
                }
                addXp(gain)
                if (mode == SoloMode.TOURNAMENT) {
                    stageMy++
                    if (stageMy >= 2) {
                        if (stage >= 2) {
                            addXp(100)
                            celebrate++
                            pendingEnd = EndKind.CHAMPION
                        } else {
                            pendingEnd = EndKind.STAGE_CLEAR
                        }
                    }
                }
            }
            -1 -> {
                botScore++
                streak = 0
                shakeTrigger++
                if (mode == SoloMode.SURVIVAL) {
                    lives--
                    if (lives <= 0) pendingEnd = EndKind.GAME_OVER
                }
                if (mode == SoloMode.TOURNAMENT) {
                    stageBot++
                    if (stageBot >= 2) pendingEnd = EndKind.ELIMINATED
                }
            }
            else -> addXp(3)
        }
        saveProgress()
    }

    // 3-2-1 geri sayım, sonra eller gelir
    LaunchedEffect(phase) {
        if (phase == SoloPhase.COUNT) {
            for (i in 3 downTo 1) {
                countNum = i
                delay(1000)
            }
            phase = SoloPhase.REVEAL
        }
    }

    // Eller geldiğinde sonucu işle
    LaunchedEffect(phase) {
        if (phase == SoloPhase.REVEAL) resolveRound()
    }

    // Maç bitişini sonucu gördükten sonra göster
    LaunchedEffect(pendingEnd) {
        if (pendingEnd != null) {
            delay(1800)
            endKind = pendingEnd
            pendingEnd = null
        }
    }

    // Seviye bildirimi
    LaunchedEffect(levelBanner) {
        if (levelBanner != null) {
            delay(2200)
            levelBanner = null
        }
    }

    // Süre dolarsa rastgele (sallama) seçim
    LaunchedEffect(roundNo, matchId, inSetup) {
        if (!inSetup) {
            timeLeft = ROUND_SECONDS
            while (timeLeft > 0 && phase == SoloPhase.PICK && endKind == null) {
                delay(1000)
                timeLeft--
            }
            if (phase == SoloPhase.PICK && endKind == null && timeLeft <= 0) {
                pick(Move.entries.random())
            }
        }
    }

    // Skor tablosu sallanması
    val shake = remember { Animatable(0f) }
    LaunchedEffect(shakeTrigger) {
        if (shakeTrigger > 0) {
            repeat(6) { i ->
                shake.animateTo(if (i % 2 == 0) 14f else -14f, tween(45))
            }
            shake.animateTo(0f, tween(45))
        }
    }

    if (inSetup) {
        SoloSetupScreen(
            level = level,
            xp = xp,
            bestStreak = bestStreak,
            totalWins = totalWins,
            mode = mode,
            onMode = { mode = it },
            difficulty = difficulty,
            onDifficulty = { difficulty = it },
            onStart = { startMatch() },
            onBack = onBack
        )
        return
    }

    val mm = myMove
    val bm = botMove
    val result: Int? =
        if (phase == SoloPhase.REVEAL && mm != null && bm != null) outcomeOf(mm, bm) else null
    val canPick = phase == SoloPhase.PICK && endKind == null && pendingEnd == null
    val pop by animateFloatAsState(
        targetValue = if (result == 1) 1.4f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "pop"
    )

    val leftScore = if (mode == SoloMode.TOURNAMENT) stageMy else myScore
    val rightScore = if (mode == SoloMode.TOURNAMENT) stageBot else botScore
    val centerTop = when (mode) {
        SoloMode.CLASSIC -> "Tur"
        SoloMode.TOURNAMENT -> "Tur $roundNo"
        SoloMode.SURVIVAL -> "Can"
    }
    val centerBottom = when (mode) {
        SoloMode.CLASSIC -> "$roundNo"
        SoloMode.TOURNAMENT -> StageNames[stage]
        SoloMode.SURVIVAL -> "❤️".repeat(lives.coerceAtLeast(0)) + "🖤".repeat((3 - lives).coerceIn(0, 3))
    }
    val botLabel = if (mode == SoloMode.TOURNAMENT) "🤖 Bot ${stage + 1}" else "🤖 Bot"

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().padding(20.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                SimpleTopBar(title = "${mode.emoji} ${mode.label}", onBack = { inSetup = true })
                Spacer(modifier = Modifier.height(8.dp))
                AppCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer { translationX = shake.value * density }
                ) {
                    Column(modifier = Modifier.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                                Text(playerName, fontSize = 13.sp, color = TextLo, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "$leftScore",
                                    fontSize = 34.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Gold,
                                    modifier = Modifier.graphicsLayer { scaleX = pop; scaleY = pop }
                                )
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(centerTop, fontSize = 11.sp, color = TextLo)
                                Text(centerBottom, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextHi)
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                                Text(botLabel, fontSize = 13.sp, color = TextLo)
                                Text("$rightScore", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = TextHi)
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "🔥 Seri: $streak   •   En iyi: $bestStreak   •   ${currentDifficulty().emoji} ${currentDifficulty().label}",
                            fontSize = 12.sp,
                            color = TextLo
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        XpBar(level, xp)
                    }
                }
            }

            // Arena: geri sayımdan sonra eller yandan kayarak gelir
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .clipToBounds()
                ) {
                    SlideHand(
                        move = if (phase == SoloPhase.REVEAL) myMove else null,
                        waiting = false,
                        fromLeft = true,
                        modifier = Modifier.align(Alignment.CenterStart)
                    )
                    SlideHand(
                        move = if (phase == SoloPhase.REVEAL) botMove else null,
                        waiting = false,
                        fromLeft = false,
                        modifier = Modifier.align(Alignment.CenterEnd)
                    )
                    if (phase == SoloPhase.COUNT) {
                        CountNumber(countNum, Modifier.align(Alignment.Center))
                    } else {
                        Text(
                            "VS",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextLo,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                    Text(
                        playerName,
                        fontSize = 13.sp,
                        color = TextLo,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.BottomStart).padding(start = 8.dp).widthIn(max = 120.dp)
                    )
                    Text(
                        "Bot",
                        fontSize = 13.sp,
                        color = TextLo,
                        modifier = Modifier.align(Alignment.BottomEnd).padding(end = 8.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                when (result) {
                    1 -> ResultBanner("🎉 Kazandın!", WinGreen)
                    0 -> ResultBanner("🤝 Berabere", DrawAmber)
                    -1 -> ResultBanner("Bot Kazandı", LoseRed)
                    else -> Text(
                        text = when (phase) {
                            SoloPhase.PICK -> "Hamleni seç!"
                            SoloPhase.COUNT -> "Hazır ol..."
                            SoloPhase.REVEAL -> ""
                        },
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextHi
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (result != null && endKind == null && pendingEnd == null) {
                    PrimaryButton(text = "Yeni Tur", color = Indigo, onClick = { nextRound() })
                } else if (canPick) {
                    CountdownBar(secondsLeft = timeLeft, total = ROUND_SECONDS)
                }
            }

            MoveButtonsRow(
                enabled = canPick,
                onChoose = { picked -> pick(picked) },
                onRandom = { pick(Move.entries.random()) }
            )
        }

        Fireworks(trigger = celebrate)
        FireOverlay(trigger = fireTrigger, label = "🔥 ATEŞ SERİSİ! x$streak 🔥")

        val lb = levelBanner
        if (lb != null) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Indigo,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 70.dp)
            ) {
                Text(
                    "⬆️ SEVİYE $lb!",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                )
            }
        }

        val ek = endKind
        if (ek != null) {
            Surface(
                onClick = {},
                color = Color(0xCC000000),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(28.dp)) {
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            val title = when (ek) {
                                EndKind.STAGE_CLEAR -> "✅ ${StageNames[stage]} bitti!"
                                EndKind.CHAMPION -> "🏆 ŞAMPİYON!"
                                EndKind.ELIMINATED -> "😵 Elendin"
                                EndKind.GAME_OVER -> "💔 Oyun Bitti"
                            }
                            val sub = when (ek) {
                                EndKind.STAGE_CLEAR -> "Sıradaki: ${StageNames[(stage + 1).coerceAtMost(2)]}"
                                EndKind.CHAMPION -> "Turnuvayı kazandın! +100 XP"
                                EndKind.ELIMINATED -> "${StageNames[stage]} aşamasında elendin."
                                EndKind.GAME_OVER -> "$myScore tur kazandın."
                            }
                            Text(title, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = Gold, textAlign = TextAlign.Center)
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(sub, fontSize = 15.sp, color = TextHi, textAlign = TextAlign.Center)
                            Spacer(modifier = Modifier.height(18.dp))
                            if (ek == EndKind.STAGE_CLEAR) {
                                PrimaryButton(
                                    text = "Sonraki Maç ▶",
                                    color = Indigo,
                                    onClick = {
                                        stage++
                                        stageMy = 0
                                        stageBot = 0
                                        endKind = null
                                        nextRound()
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                PrimaryButton(
                                    text = "Tekrar Oyna",
                                    color = Indigo,
                                    onClick = { startMatch() },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                OutlinedButton(
                                    onClick = {
                                        endKind = null
                                        inSetup = true
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.5.dp, PanelBorder),
                                    modifier = Modifier.fillMaxWidth().height(48.dp)
                                ) {
                                    Text("Menüye Dön", color = TextHi, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SimpleGroupGameScreen(
    playerName: String,
    isHost: Boolean,
    myMove: Move?,
    roster: List<RoomPlayer>,
    onPickMove: (Move) -> Unit,
    onNextRound: (List<String>) -> Unit,
    onBack: () -> Unit
) {
    val allPicked = roster.isNotEmpty() && roster.all { it.move != null }
    var timeLeft by remember { mutableIntStateOf(ROUND_SECONDS + 2) }
    var winBursts by remember { mutableIntStateOf(0) }

    val resultPair = remember(allPicked, roster) {
        if (!allPicked) null
        else {
            val distinct = roster.mapNotNull { it.move }.toSet()
            if (distinct.size != 2) {
                Pair("Berabere", emptyList<String>())
            } else {
                val winMove = when {
                    distinct.contains(Move.ROCK) && distinct.contains(Move.SCISSORS) -> Move.ROCK
                    distinct.contains(Move.PAPER) && distinct.contains(Move.ROCK) -> Move.PAPER
                    else -> Move.SCISSORS
                }
                val winners = roster.filter { it.move == winMove }.map { it.name }
                Pair("Kazanan: ${winners.joinToString(", ")}", winners)
            }
        }
    }

    // Kazandıysan havai fişek
    LaunchedEffect(allPicked, resultPair?.first) {
        if (resultPair != null && resultPair.second.contains(playerName)) winBursts++
    }

    // Süre dolarsa otomatik rastgele hamle (sallama)
    LaunchedEffect(myMove, allPicked) {
        if (myMove == null && !allPicked) {
            timeLeft = ROUND_SECONDS + 2
            while (timeLeft > 0) {
                delay(1000)
                timeLeft--
            }
            onPickMove(Move.entries.random())
        }
    }

    val avatarColors = listOf(Indigo, Color(0xFF0EA5E9), Color(0xFF14B8A6), Color(0xFFF97316), Color(0xFFEC4899))
    val sorted = roster.sortedByDescending { it.score }
    val topScore = sorted.firstOrNull()?.score ?: 0

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().padding(20.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            SimpleTopBar(title = "Grup Oyunu (${roster.size})", onBack = onBack)

            // Senin elin soldan kayarak gelir
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(130.dp)
                    .clipToBounds()
            ) {
                SlideHand(
                    move = myMove,
                    waiting = false,
                    fromLeft = true,
                    modifier = Modifier.align(Alignment.CenterStart)
                )
                Text(
                    text = if (myMove == null) "Hamleni seç!" else "Seçtin: ${myMove.label}",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextHi,
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 12.dp)
                )
            }

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f).padding(vertical = 8.dp)
            ) {
                items(sorted) { player ->
                    val stateLabel = when {
                        allPicked && player.move != null -> "${player.move.emoji} ${player.move.label}"
                        player.move != null -> "Seçti ✔"
                        else -> "Düşünüyor..."
                    }
                    val stateColor = when {
                        allPicked -> Gold
                        player.move != null -> WinGreen
                        else -> TextLo
                    }
                    val crown = if (player.score > 0 && player.score == topScore) "👑 " else ""
                    val idx = (player.name.hashCode().let { if (it < 0) -it else it }) % avatarColors.size
                    SimplePlayerRow(
                        name = if (player.name == playerName) "$crown${player.name} (Sen) • ${player.score}p" else "$crown${player.name} • ${player.score}p",
                        rightText = stateLabel,
                        rightColor = stateColor,
                        avatarColor = avatarColors[idx]
                    )
                }
            }

            if (resultPair != null) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                ) {
                    ResultBanner(
                        text = if (resultPair.second.isEmpty()) "🤝 Berabere" else resultPair.first,
                        color = if (resultPair.second.contains(playerName)) WinGreen
                        else if (resultPair.second.isEmpty()) DrawAmber else LoseRed
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    if (isHost) {
                        PrimaryButton("Yeni Tur", Indigo, { onNextRound(resultPair.second) })
                    } else {
                        Text("Kurucu yeni turu başlatacak...", fontSize = 13.sp, color = TextLo)
                    }
                }
            } else if (myMove == null) {
                Box(modifier = Modifier.padding(bottom = 12.dp)) {
                    CountdownBar(secondsLeft = timeLeft, total = ROUND_SECONDS + 2)
                }
            } else {
                Text(
                    "Diğer oyuncular bekleniyor...",
                    fontSize = 14.sp,
                    color = TextLo,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    textAlign = TextAlign.Center
                )
            }

            MoveButtonsRow(
                enabled = myMove == null && !allPicked,
                onChoose = onPickMove,
                onRandom = { onPickMove(Move.entries.random()) }
            )
        }

        Fireworks(trigger = winBursts)
    }
}

@Composable
fun MoveButtonsRow(enabled: Boolean, onChoose: (Move) -> Unit, onRandom: () -> Unit) {
    val accents = mapOf(
        Move.ROCK to Color(0xFFF87171),
        Move.PAPER to Color(0xFF60A5FA),
        Move.SCISSORS to Color(0xFFFBBF24)
    )
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Move.entries.forEach { move ->
                val accent = accents[move] ?: Indigo
                Button(
                    onClick = { onChoose(move) },
                    enabled = enabled,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Panel,
                        disabledContainerColor = Panel.copy(alpha = 0.5f)
                    ),
                    border = BorderStroke(2.dp, if (enabled) accent else PanelBorder),
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.weight(1f).height(80.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(move.emoji, fontSize = 28.sp)
                        Text(
                            move.label,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (enabled) TextHi else TextLo
                        )
                    }
                }
            }
        }
        OutlinedButton(
            onClick = onRandom,
            enabled = enabled,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.5.dp, if (enabled) Gold else PanelBorder),
            modifier = Modifier.fillMaxWidth().height(48.dp)
        ) {
            Text(
                "🎲 Sallama (Rastgele Seç)",
                color = if (enabled) Gold else TextLo,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
        }
    }
}

@Composable
fun SimplePlayerRow(name: String, rightText: String, rightColor: Color, avatarColor: Color = Indigo) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Avatar(name, avatarColor, 34)
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    name,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextHi,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(rightText, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = rightColor)
        }
    }
}

@Composable
fun SimpleTopBar(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        TextButton(onClick = onBack) {
            Text("← Geri", color = Indigo, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = TextHi)
        Spacer(modifier = Modifier.width(64.dp))
    }
}