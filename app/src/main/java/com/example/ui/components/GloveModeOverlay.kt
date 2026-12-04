package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.routing.NavigationRepository
import com.example.domain.model.ActiveRoute
import com.example.domain.model.BleConnectionState
import com.example.domain.model.PodDisplayState
import com.example.domain.model.TripperPreferences
import com.example.ui.theme.BarlowCondensedFamily
import com.example.ui.theme.CopperAmber
import com.example.ui.theme.GaugeIvory
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.PodMint
import com.example.ui.theme.SignalCrimson

/**
 * Full-screen Glove-Friendly Riding HUD with oversized 64dp+ touch targets and
 * an accidental-tap Lock mode (long-press to unlock) for wet weather or thick riding gloves.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GloveModeOverlay(
    podDisplay: PodDisplayState,
    bleState: BleConnectionState,
    activeRoute: ActiveRoute?,
    preferences: TripperPreferences,
    onToggleVoicePrompts: () -> Unit,
    onVoiceSearch: () -> Unit,
    onPrevStep: () -> Unit,
    onNextStep: () -> Unit,
    onStopNavigation: () -> Unit,
    onExitGloveMode: () -> Unit
) {
    var isTouchLocked by rememberSaveable { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current

    BackHandler(enabled = true) {
        if (!isTouchLocked) {
            onExitGloveMode()
        }
    }

    val (speedVal, speedUnit) = NavigationRepository.formatSpeed(
        podDisplay.speedMps,
        preferences.useImperialUnits
    )
    val isSpeeding = preferences.showSpeedLimit &&
        preferences.speedAlertEnabled &&
        podDisplay.isExceedingSpeedLimit(preferences.speedAlertToleranceKph)

    val speedColor by animateColorAsState(
        targetValue = if (isSpeeding) SignalCrimson else GaugeIvory,
        label = "glove_speed_color"
    )

    Surface(
        color = Color(0xFF07080A),
        modifier = Modifier
            .fillMaxSize()
            .testTag("glove_mode_overlay")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top bar: Pod link badge + Lock / Exit button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFF15181E))
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Icon(
                        imageVector = if (bleState.isConnected) Icons.Filled.BluetoothConnected else Icons.Filled.BluetoothDisabled,
                        contentDescription = "Pod Link",
                        tint = if (bleState.isConnected) PodMint else CopperAmber,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (bleState.isConnected) "POD SYNCED" else "PHONE HUD",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (bleState.isConnected) PodMint else CopperAmber
                    )
                }

                if (!isTouchLocked) {
                    OutlinedButton(
                        onClick = onExitGloveMode,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.height(52.dp).testTag("exit_glove_mode_button")
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Exit Glove Mode", tint = GaugeIvory)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Exit", color = GaugeIvory, fontSize = 15.sp)
                    }
                }
            }

            // Centerpiece: Large high-contrast Pod Dial + Speed & Instruction
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                TripperPodDial(
                    displayState = podDisplay,
                    isBleConnected = bleState.isConnected,
                    useImperialUnits = preferences.useImperialUnits,
                    dialTheme = preferences.dialTheme,
                    clockTheme = preferences.clockTheme,
                    etaDisplayMode = preferences.etaDisplayMode,
                    nightMode = preferences.nightDisplayMode,
                    showSpeedLimit = preferences.showSpeedLimit,
                    speedAlertEnabled = preferences.speedAlertEnabled,
                    speedAlertToleranceKph = preferences.speedAlertToleranceKph,
                    modifier = Modifier.size(292.dp)
                )

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = if (podDisplay.isNavigating) podDisplay.instruction else podDisplay.clockTimeText,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = GaugeIvory,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = speedVal,
                        fontFamily = BarlowCondensedFamily,
                        fontSize = 58.sp,
                        fontWeight = FontWeight.Bold,
                        color = speedColor
                    )
                    Text(
                        text = speedUnit.uppercase(),
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 15.sp,
                        color = CopperAmber,
                        modifier = Modifier.padding(bottom = 11.dp)
                    )
                }
            }

            // Bottom Oversized Controls (or Long-Press Unlock Bar when locked)
            if (isTouchLocked) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(72.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color(0xFF171A21))
                        .border(1.5.dp, CopperAmber.copy(alpha = 0.7f), RoundedCornerShape(22.dp))
                        .combinedClickable(
                            onClick = { /* Intentionally blocked to prevent accidental glove/rain taps */ },
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                isTouchLocked = false
                            }
                        )
                        .testTag("glove_unlock_bar")
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Lock, contentDescription = "Locked", tint = CopperAmber, modifier = Modifier.size(22.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "SCREEN LOCKED · HOLD TO UNLOCK",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = GaugeIvory
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (activeRoute != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onPrevStep,
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.weight(1f).height(64.dp).testTag("glove_prev_turn")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous Turn", tint = GaugeIvory, modifier = Modifier.size(28.dp))
                                Text("Prev", color = GaugeIvory, fontSize = 16.sp)
                            }
                            OutlinedButton(
                                onClick = onNextStep,
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.weight(1f).height(64.dp).testTag("glove_next_turn")
                            ) {
                                Text("Next", color = GaugeIvory, fontSize = 16.sp)
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next Turn", tint = GaugeIvory, modifier = Modifier.size(28.dp))
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onVoiceSearch,
                            shape = RoundedCornerShape(18.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CopperAmber,
                                contentColor = Color(0xFF140D05)
                            ),
                            modifier = Modifier.weight(1f).height(64.dp).testTag("glove_voice_button")
                        ) {
                            Icon(Icons.Filled.Mic, contentDescription = "Voice Search", modifier = Modifier.size(24.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Voice", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }

                        OutlinedButton(
                            onClick = onToggleVoicePrompts,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.weight(1f).height(64.dp).testTag("glove_audio_toggle")
                        ) {
                            Icon(
                                imageVector = if (preferences.voicePromptsEnabled) {
                                    Icons.AutoMirrored.Filled.VolumeUp
                                } else {
                                    Icons.AutoMirrored.Filled.VolumeOff
                                },
                                contentDescription = "Toggle Helmet Voice",
                                tint = if (preferences.voicePromptsEnabled) PodMint else CopperAmber,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (preferences.voicePromptsEnabled) "Audio On" else "Muted",
                                color = GaugeIvory,
                                fontSize = 15.sp
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { isTouchLocked = true },
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.weight(1f).height(64.dp).testTag("glove_lock_button")
                        ) {
                            Icon(Icons.Filled.LockOpen, contentDescription = "Lock Screen", tint = CopperAmber, modifier = Modifier.size(22.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Lock Taps", color = GaugeIvory, fontSize = 15.sp)
                        }

                        if (podDisplay.isNavigating) {
                            Button(
                                onClick = onStopNavigation,
                                shape = RoundedCornerShape(18.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = SignalCrimson, contentColor = GaugeIvory),
                                modifier = Modifier.weight(1f).height(64.dp).testTag("glove_end_ride_button")
                            ) {
                                Icon(Icons.Filled.Stop, contentDescription = "End Ride", modifier = Modifier.size(22.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("End Ride", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}
