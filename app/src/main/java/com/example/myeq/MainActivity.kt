
package com.example.myeq

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll

import androidx.compose.material3.*
import androidx.compose.runtime.*

import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.requiredSize

import androidx.core.content.ContextCompat

private val Background = Color(0xFF0B0D12)
private val Panel = Color(0xFF171B24)
private val PanelLight = Color(0xFF222936)
private val Accent = Color(0xFFB9F36B)
private val Muted = Color(0xFF929AAA)
private val White = Color.White

private val bands = listOf(
    "60", "150", "400", "1k", "2.4k", "6k", "12k"
)

private data class SoundProfile(
    val name: String,
    val description: String,
    val values: List<Float>
)

private val profiles = listOf(
    SoundProfile(
        "Neutral",
        "Balanced reference sound",
        listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f)
    ),
    SoundProfile(
        "Bass",
        "More low-frequency presence",
        listOf(4f, 3f, 1f, 0f, 0f, 0f, 0f)
    ),
    SoundProfile(
        "Vocals",
        "Bring voices forward",
        listOf(-2f, -1f, 1f, 3f, 3f, 1f, 0f)
    ),
    SoundProfile(
        "Acoustic",
        "Guitars and natural instruments",
        listOf(2f, 1f, 0f, 2f, 2f, 1f, 0f)
    ),
    SoundProfile(
        "Orchestral",
        "A little more space and detail",
        listOf(2f, 1f, 0f, 1f, 2f, 3f, 2f)
    ),
    SoundProfile(
        "Electronic",
        "Energetic electronic sound",
        listOf(3f, 2f, 0f, -1f, 1f, 2f, 3f)
    )
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            MyEQTheme {
                AudioLabScreen()
            }
        }
    }
}

@SuppressLint("MissingPermission")
private fun readConnectedAudioDevices(
    context: Context,
    onResult: (String) -> Unit
) {
    val manager = context.getSystemService(BluetoothManager::class.java)
    val adapter = manager?.adapter

    if (adapter == null) {
        onResult("Bluetooth is unavailable")
        return
    }
    if (!adapter.isEnabled) {
        onResult("Bluetooth is switched off")
        return
    }

    val names = linkedSetOf<String>()
    val completedProfiles = mutableSetOf<Int>()
    var resultSent = false
    val mainHandler = Handler(Looper.getMainLooper())
    lateinit var timeout: Runnable

    fun finishProfile(profile: Int) {
        if (resultSent || !completedProfiles.add(profile)) return
        if (completedProfiles.size == 2) {
            resultSent = true
            mainHandler.removeCallbacks(timeout)
            val result = if (names.isEmpty()) {
                "No connected audio device detected"
            } else {
                names.joinToString(", ")
            }
            mainHandler.post { onResult(result) }
        }
    }

    timeout = Runnable {
        if (!resultSent) {
            resultSent = true
            val result = if (names.isEmpty()) {
                "Bluetooth check timed out"
            } else {
                names.joinToString(", ")
            }
            onResult(result)
        }
    }
    mainHandler.postDelayed(timeout, 5_000L)

    val listener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (resultSent) {
                try {
                    adapter.closeProfileProxy(profile, proxy)
                } catch (_: Exception) {
                    // Ignore a late callback after timeout.
                }
                return
            }

            try {
                proxy.connectedDevices.forEach { device ->
                    val name = device.name
                    if (!name.isNullOrBlank()) names.add(name)
                }
            } catch (_: SecurityException) {
                // Permission may have been revoked while checking.
            } finally {
                try {
                    adapter.closeProfileProxy(profile, proxy)
                } catch (_: Exception) {
                    // Proxy may already have been released.
                }
                finishProfile(profile)
            }
        }

        override fun onServiceDisconnected(profile: Int) {
            finishProfile(profile)
        }
    }

    listOf(BluetoothProfile.A2DP, BluetoothProfile.HEADSET).forEach { profile ->
        try {
            if (!adapter.getProfileProxy(context, listener, profile)) {
                finishProfile(profile)
            }
        } catch (_: Exception) {
            finishProfile(profile)
        }
    }
}

@Composable
fun AudioLabScreen() {

    val context = LocalContext.current

    val values = remember {
        mutableStateListOf(
            0f, 0f, 0f, 0f, 0f, 0f, 0f
        )
    }

    var selectedProfile by remember {
        mutableStateOf("Neutral")
    }

    var deviceName by remember {
        mutableStateOf("Not checked yet")
    }

    var deviceConnected by remember {
        mutableStateOf(false)
    }

    var checkingBluetooth by remember {
        mutableStateOf(false)
    }

    fun applyProfile(profile: SoundProfile) {
        profile.values.forEachIndexed { index, value ->
            values[index] = value
        }
        selectedProfile = profile.name
    }

    fun resetEqualizer() {
        values.indices.forEach { index ->
            values[index] = 0f
        }
        selectedProfile = "Neutral"
    }

    fun refreshDevices() {
        checkingBluetooth = true
        deviceName = "Checking connected devices..."

        readConnectedAudioDevices(context) { result ->
            deviceName = result
            deviceConnected =
                result != "No connected audio device detected" &&
                        result != "Bluetooth is switched off" &&
                        result != "Bluetooth is unavailable"

            checkingBluetooth = false
        }
    }

    val permissionLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (granted) {
                refreshDevices()
            } else {
                deviceName = "Bluetooth permission denied"
                deviceConnected = false
                checkingBluetooth = false
            }
        }

    fun checkBluetooth() {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            permissionLauncher.launch(
                Manifest.permission.BLUETOOTH_CONNECT
            )
        } else {
            refreshDevices()
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Background
    ) {

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
        ) {

            Spacer(Modifier.height(16.dp))

            // HEADER

            Text(
                "T100 AUDIO LAB",
                color = Accent,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 3.sp
            )

            Spacer(Modifier.height(12.dp))

            Text(
                "Your sound.\nYour rules.",
                color = White,
                fontSize = 36.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 41.sp
            )

            Spacer(Modifier.height(7.dp))

            Text(
                "PERSONAL AUDIO CONTROL",
                color = Muted,
                fontSize = 10.sp,
                letterSpacing = 2.sp
            )

            Spacer(Modifier.height(25.dp))

            // DEVICE CARD

            Surface(
                color = Panel,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {

                Column(
                    modifier = Modifier.padding(16.dp)
                ) {

                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {

                        Column(
                            modifier = Modifier.weight(1f)
                        ) {

                            Text(
                                "CONNECTED DEVICE",
                                color = Muted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.5.sp
                            )

                            Spacer(Modifier.height(7.dp))

                            Text(
                                deviceName,
                                color = White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Surface(
                            color = if (deviceConnected)
                                Color(0xFF263A20)
                            else
                                PanelLight,
                            shape = CircleShape
                        ) {

                            Text(
                                if (deviceConnected) "CONNECTED" else "NOT VERIFIED",
                                color = if (deviceConnected) Accent else Muted,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(
                                    horizontal = 10.dp,
                                    vertical = 8.dp
                                )
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    Button(
                        onClick = { checkBluetooth() },
                        enabled = !checkingBluetooth,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Accent,
                            contentColor = Background,
                            disabledContainerColor = PanelLight,
                            disabledContentColor = Muted
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {

                        if (checkingBluetooth) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(17.dp),
                                color = Background,
                                strokeWidth = 2.dp
                            )

                            Spacer(Modifier.width(9.dp))
                        }

                        Text(
                            if (checkingBluetooth)
                                "Checking..."
                            else
                                "Identify connected earbuds",
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Spacer(Modifier.height(7.dp))

                    Text(
                        "Checks Android Bluetooth audio connections.",
                        color = Muted,
                        fontSize = 10.sp
                    )
                }
            }

            Spacer(Modifier.height(27.dp))

            // EQUALIZER HEADER

            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {

                Column(
                    modifier = Modifier.weight(1f)
                ) {

                    Text(
                        "EQUALIZER",
                        color = White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.sp
                    )

                    Spacer(Modifier.height(5.dp))

                    Text(
                        "7-band frequency adjustment",
                        color = Muted,
                        fontSize = 10.sp
                    )
                }

                TextButton(
                    onClick = { resetEqualizer() }
                ) {
                    Text(
                        "RESET",
                        color = Accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(Modifier.height(13.dp))

            // EQ SLIDERS

            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = Panel,
                shape = RoundedCornerShape(22.dp)
            ) {

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 5.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {

                    bands.forEachIndexed { index, band ->

                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {

                            // Increase

                            Surface(
                                onClick = {
                                    values[index] =
                                        (values[index] + 1f).coerceAtMost(12f)
                                    selectedProfile = "Custom"
                                },
                                color = PanelLight,
                                shape = CircleShape,
                                modifier = Modifier.size(27.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        "+",
                                        color = Accent,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            Spacer(Modifier.height(8.dp))

                            // Current value

                            Text(
                                "%+d".format(values[index].toInt()),
                                color = Accent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )

                            // Vertical slider

                            Box(
                                modifier = Modifier
                                    .width(42.dp)
                                    .height(165.dp),
                                contentAlignment = Alignment.Center
                            ) {

                                Slider(
                                    value = values[index],
                                    onValueChange = { newValue ->
                                        values[index] = newValue
                                        selectedProfile = "Custom"
                                    },
                                    valueRange = -12f..12f,
                                    modifier = Modifier
                                        .requiredSize(
                                            width = 165.dp,
                                            height = 42.dp
                                        )
                                        .graphicsLayer {
                                            rotationZ = -90f
                                        },
                                    colors = SliderDefaults.colors(
                                        thumbColor = Accent,
                                        activeTrackColor = Accent,
                                        inactiveTrackColor = Color(0xFF414957)
                                    )
                                )
                            }

                            // Decrease

                            Surface(
                                onClick = {
                                    values[index] =
                                        (values[index] - 1f).coerceAtLeast(-12f)
                                    selectedProfile = "Custom"
                                },
                                color = PanelLight,
                                shape = CircleShape,
                                modifier = Modifier.size(27.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        "−",
                                        color = Accent,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            Spacer(Modifier.height(9.dp))

                            Text(
                                band,
                                color = Muted,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(25.dp))

            // PROFILE HEADER

            Text(
                "SOUND PROFILES",
                color = White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp
            )

            Spacer(Modifier.height(5.dp))

            Text(
                "Choose a sound character.",
                color = Muted,
                fontSize = 10.sp
            )

            Spacer(Modifier.height(13.dp))

            // PROFILE CARDS

            profiles.chunked(2).forEach { profileRow ->

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {

                    profileRow.forEach { profile ->

                        val selected =
                            selectedProfile == profile.name

                        Surface(
                            onClick = {
                                applyProfile(profile)
                            },
                            color = if (selected) {
                                Color(0xFF29391F)
                            } else {
                                Panel
                            },
                            shape = RoundedCornerShape(16.dp),
                            border = if (selected) {
                                androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    Accent
                                )
                            } else {
                                null
                            },
                            modifier = Modifier.weight(1f)
                        ) {

                            Column(
                                modifier = Modifier.padding(14.dp)
                            ) {

                                Row(
                                    verticalAlignment = Alignment.CenterVertically
                                ) {

                                    Text(
                                        profile.name,
                                        color = if (selected) Accent else White,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f)
                                    )

                                    if (selected) {
                                        Text(
                                            "✓",
                                            color = Accent,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }

                                Spacer(Modifier.height(6.dp))

                                Text(
                                    profile.description,
                                    color = Muted,
                                    fontSize = 10.sp,
                                    lineHeight = 14.sp
                                )
                            }
                        }
                    }

                    if (profileRow.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }

                Spacer(Modifier.height(9.dp))
            }

            // CUSTOM PROFILE

            Surface(
                onClick = {
                    selectedProfile = "Custom"
                },
                color = if (selectedProfile == "Custom")
                    Color(0xFF29391F)
                else
                    Panel,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {

                Row(
                    modifier = Modifier.padding(15.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {

                    Column(
                        modifier = Modifier.weight(1f)
                    ) {

                        Text(
                            "Custom tuning",
                            color = if (selectedProfile == "Custom")
                                Accent
                            else
                                White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )

                        Text(
                            "Your own seven-band EQ configuration",
                            color = Muted,
                            fontSize = 10.sp
                        )
                    }

                    Text(
                        if (selectedProfile == "Custom") "ACTIVE" else "EDIT",
                        color = Accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(Modifier.height(25.dp))

            // AUDIO ENGINE

            Surface(
                color = Panel,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {

                Column(
                    modifier = Modifier.padding(16.dp)
                ) {

                    Text(
                        "AUDIO ENGINE",
                        color = Accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.sp
                    )

                    Spacer(Modifier.height(8.dp))

                    Text(
                        "Interface and preset controls are working. " +
                                "Actual audio processing and background operation " +
                                "are still under development.",
                        color = Muted,
                        fontSize = 11.sp,
                        lineHeight = 17.sp
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            Text(
                "T100 AUDIO LAB  •  BUILT FOR BETTER LISTENING",
                color = Muted,
                fontSize = 9.sp,
                letterSpacing = 1.sp,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )

            Spacer(Modifier.height(22.dp))
        }
    }
}
