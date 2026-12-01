package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.routing.NavigationRepository
import com.example.domain.model.ClockTheme
import com.example.domain.model.EtaDisplayMode
import com.example.domain.model.ExternalNavSource
import com.example.domain.model.ManeuverType
import com.example.domain.model.NightDisplayMode
import com.example.domain.model.PodDialTheme
import com.example.domain.model.PodDisplayState
import com.example.domain.model.PodMode
import com.example.ui.theme.BarlowCondensedFamily
import com.example.ui.theme.BrassDark
import com.example.ui.theme.BrassLight
import com.example.ui.theme.BrassMid
import com.example.ui.theme.ChromeDark
import com.example.ui.theme.ChromeLight
import com.example.ui.theme.ChromeMid
import com.example.ui.theme.CopperAmber
import com.example.ui.theme.CrimsonBezelDark
import com.example.ui.theme.CrimsonBezelLight
import com.example.ui.theme.DesertDark
import com.example.ui.theme.DesertLight
import com.example.ui.theme.DesertMid
import com.example.ui.theme.DesertOchre
import com.example.ui.theme.GaugeIvory
import com.example.ui.theme.HimalayanCyan
import com.example.ui.theme.HimalayanDark
import com.example.ui.theme.HimalayanLight
import com.example.ui.theme.HimalayanMid
import com.example.ui.theme.HunterDark
import com.example.ui.theme.HunterLight
import com.example.ui.theme.HunterMid
import com.example.ui.theme.HunterNeon
import com.example.ui.theme.InterceptorDark
import com.example.ui.theme.InterceptorGold
import com.example.ui.theme.InterceptorLight
import com.example.ui.theme.InterceptorMid
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.PodMint
import com.example.ui.theme.RacingCreamGold
import com.example.ui.theme.RacingGreenDark
import com.example.ui.theme.RacingGreenLight
import com.example.ui.theme.RacingGreenMid
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SteelDim
import com.example.ui.theme.SteelMuted
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Precision 1:1 circular mirror of the Royal Enfield Tripper Pod OLED instrument gauge.
 * Supports:
 *  - Turn-by-Turn Navigation Mode (Built-in / Google Maps / Mappls / Waze, customizable ETA)
 *  - Direction-Only Compass Mode (live rotating compass rose + glowing directional needle)
 *  - 4 Standby Clock Themes (Heritage Analog, Digital Chrono, Aviator Dial, Stealth Night)
 *  - Live Speed Limit Sign Badge on the gauge rim
 */
@Composable
fun TripperPodDial(
    displayState: PodDisplayState,
    isBleConnected: Boolean,
    useImperialUnits: Boolean,
    dialTheme: PodDialTheme,
    clockTheme: ClockTheme,
    etaDisplayMode: EtaDisplayMode,
    nightMode: NightDisplayMode,
    showSpeedLimit: Boolean,
    speedAlertEnabled: Boolean = true,
    speedAlertToleranceKph: Int = 3,
    modifier: Modifier = Modifier
) {
    val isStealthNight = nightMode == NightDisplayMode.STEALTH_NIGHT ||
        (displayState.podMode == PodMode.CLOCK && clockTheme == ClockTheme.STEALTH_NIGHT)

    val isOverspeeding = showSpeedLimit && speedAlertEnabled &&
        displayState.isExceedingSpeedLimit(speedAlertToleranceKph)

    val overspeedPulse = if (isOverspeeding) {
        val pulseTransition = rememberInfiniteTransition(label = "overspeed_pulse")
        pulseTransition.animateFloat(
            initialValue = 0.25f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 520, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "overspeed_alpha"
        ).value
    } else {
        0f
    }

    val animatedProgress by animateFloatAsState(
        targetValue = if (displayState.podMode == PodMode.NAVIGATION && displayState.isNavigating) {
            displayState.turnApproachProgress
        } else 0f,
        animationSpec = spring(stiffness = 180f, dampingRatio = 0.85f),
        label = "turn_progress_arc"
    )

    val bezelColors = when {
        isStealthNight -> listOf(CrimsonBezelDark, Color(0xFF421916), Color(0xFF1A0A09), Color(0xFF421916), CrimsonBezelDark)
        dialTheme == PodDialTheme.HERITAGE_BRASS -> listOf(BrassLight, BrassMid, BrassDark, BrassMid, BrassLight)
        dialTheme == PodDialTheme.CLASSIC_OBSIDIAN -> listOf(ChromeLight, ChromeMid, ChromeDark, ChromeMid, ChromeLight)
        dialTheme == PodDialTheme.NIGHT_CRIMSON -> listOf(CrimsonBezelLight, SignalCrimson, CrimsonBezelDark, SignalCrimson, CrimsonBezelLight)
        dialTheme == PodDialTheme.HIMALAYAN_SLATE -> listOf(HimalayanLight, HimalayanMid, HimalayanDark, HimalayanMid, HimalayanLight)
        dialTheme == PodDialTheme.INTERCEPTOR_GOLD -> listOf(InterceptorLight, InterceptorMid, InterceptorDark, InterceptorMid, InterceptorLight)
        dialTheme == PodDialTheme.HUNTER_NEON -> listOf(HunterLight, HunterMid, HunterDark, HunterMid, HunterLight)
        dialTheme == PodDialTheme.DESERT_SAND -> listOf(DesertLight, DesertMid, DesertDark, DesertMid, DesertLight)
        else -> listOf(RacingGreenLight, RacingGreenMid, RacingGreenDark, RacingGreenMid, RacingGreenLight)
    }

    val dialFaceCenterColor = when {
        isStealthNight -> Color(0xFF12090A)
        dialTheme == PodDialTheme.BRITISH_RACING -> Color(0xFF0E1B14)
        dialTheme == PodDialTheme.HIMALAYAN_SLATE -> Color(0xFF101B24)
        dialTheme == PodDialTheme.DESERT_SAND -> Color(0xFF1C1712)
        else -> Color(0xFF151A23)
    }

    val accentColor = when {
        isOverspeeding -> SignalCrimson
        displayState.isOffRoute || displayState.isRerouting -> SignalCrimson
        isStealthNight -> Color(0xFFD95B43)
        displayState.isArrived -> PodMint
        dialTheme == PodDialTheme.NIGHT_CRIMSON -> SignalCrimson
        dialTheme == PodDialTheme.HIMALAYAN_SLATE -> HimalayanCyan
        dialTheme == PodDialTheme.INTERCEPTOR_GOLD -> InterceptorGold
        dialTheme == PodDialTheme.HUNTER_NEON -> HunterNeon
        dialTheme == PodDialTheme.DESERT_SAND -> DesertOchre
        dialTheme == PodDialTheme.BRITISH_RACING -> RacingCreamGold
        else -> CopperAmber
    }

    val (distVal, distUnit) = NavigationRepository.formatTurnDistance(
        displayState.distanceToTurnMeters,
        useImperialUnits
    )

    val a11yDescription = when (displayState.podMode) {
        PodMode.NAVIGATION -> "Tripper Pod navigation: ${displayState.primaryManeuver.shortLabel} in $distVal $distUnit"
        PodMode.COMPASS -> "Tripper Pod compass mode heading ${displayState.compassAzimuthDegrees.roundToInt()} degrees ${displayState.compassCardinal}"
        PodMode.CLOCK -> "Tripper Pod ${clockTheme.displayName} clock showing ${displayState.clockTimeText}"
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .aspectRatio(1f)
            .semantics { contentDescription = a11yDescription }
            .testTag("tripper_pod_dial")
    ) {
        // Outer Bezel + Dial Face + Mode-Specific Canvas Graphics
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = size.minDimension / 2f
            val center = Offset(size.width / 2f, size.height / 2f)

            // Ambient halo (pulses crimson when exceeding GPS speed limit)
            val haloAlpha = if (isOverspeeding) 0.18f + 0.36f * overspeedPulse else if (isStealthNight) 0.10f else 0.18f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        (if (isOverspeeding) SignalCrimson else accentColor).copy(alpha = haloAlpha),
                        Color.Transparent
                    ),
                    center = center,
                    radius = radius
                ),
                radius = radius,
                center = center
            )

            // Machined metallic bezel
            val housingRadius = radius * 0.94f
            drawCircle(
                brush = Brush.sweepGradient(colors = bezelColors, center = center),
                radius = housingRadius,
                center = center
            )

            // Pulsing Overspeed Outer Warning Ring
            if (isOverspeeding) {
                drawCircle(
                    color = SignalCrimson.copy(alpha = overspeedPulse),
                    radius = housingRadius * 0.99f,
                    center = center,
                    style = Stroke(width = 4.5.dp.toPx())
                )
            }

            // Chamfer ring
            drawCircle(
                color = Color(0xFF07090C),
                radius = housingRadius * 0.91f,
                center = center
            )

            // Deep OLED Dial Surface
            val dialRadius = housingRadius * 0.87f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(dialFaceCenterColor, Color(0xFF06080B)),
                    center = Offset(center.x, center.y - dialRadius * 0.2f),
                    radius = dialRadius * 1.2f
                ),
                radius = dialRadius,
                center = center
            )

            // Mode-specific dial ring art
            when (displayState.podMode) {
                PodMode.COMPASS -> drawCompassRoseDial(
                    center = center,
                    dialRadius = dialRadius,
                    azimuth = displayState.compassAzimuthDegrees,
                    accent = accentColor
                )
                PodMode.CLOCK -> {
                    when (clockTheme) {
                        ClockTheme.HERITAGE_ANALOG -> drawHeritageAnalogClock(
                            center = center,
                            dialRadius = dialRadius,
                            hour = displayState.clockHour,
                            minute = displayState.clockMinute,
                            second = displayState.clockSecond,
                            accent = accentColor
                        )
                        ClockTheme.CLASSIC_ROMAN -> drawClassicRomanClock(
                            center = center,
                            dialRadius = dialRadius,
                            hour = displayState.clockHour,
                            minute = displayState.clockMinute,
                            second = displayState.clockSecond,
                            accent = accentColor
                        )
                        ClockTheme.MINIMALIST_AVIATOR -> drawAviatorIndexTicks(
                            center = center,
                            dialRadius = dialRadius,
                            accent = accentColor
                        )
                        ClockTheme.TACHOMETER_SPORT -> drawTachometerSportRing(
                            center = center,
                            dialRadius = dialRadius,
                            speedKph = displayState.speedMps * 3.6f,
                            accent = accentColor
                        )
                        ClockTheme.TOURING_TELEMETRY -> drawTouringTelemetryRings(
                            center = center,
                            dialRadius = dialRadius,
                            secondFraction = displayState.clockSecond / 60f,
                            speedKph = displayState.speedMps * 3.6f,
                            accent = accentColor
                        )
                        ClockTheme.DIGITAL_CHRONO, ClockTheme.STEALTH_NIGHT -> drawStandardInstrumentTicks(
                            center = center,
                            dialRadius = dialRadius,
                            accent = accentColor,
                            secondFraction = displayState.clockSecond / 60f
                        )
                    }
                }
                PodMode.NAVIGATION -> {
                    drawStandardInstrumentTicks(
                        center = center,
                        dialRadius = dialRadius,
                        accent = accentColor,
                        secondFraction = null
                    )
                    val arcRadius = dialRadius * 0.96f
                    val arcTopLeft = Offset(center.x - arcRadius, center.y - arcRadius)
                    val arcSize = Size(arcRadius * 2f, arcRadius * 2f)
                    drawArc(
                        color = SteelDim.copy(alpha = 0.2f),
                        startAngle = 135f,
                        sweepAngle = 270f,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = accentColor,
                        startAngle = 135f,
                        sweepAngle = 270f * animatedProgress.coerceIn(0.05f, 1f),
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }
        }

        // Center OLED Content Overlay
        when (displayState.podMode) {
            PodMode.NAVIGATION -> NavigationDialOverlay(
                displayState = displayState,
                isBleConnected = isBleConnected,
                useImperialUnits = useImperialUnits,
                etaDisplayMode = etaDisplayMode,
                distVal = distVal,
                distUnit = distUnit,
                accentColor = accentColor
            )
            PodMode.COMPASS -> CompassDialOverlay(
                displayState = displayState,
                isBleConnected = isBleConnected,
                useImperialUnits = useImperialUnits,
                accentColor = accentColor
            )
            PodMode.CLOCK -> ClockDialOverlay(
                displayState = displayState,
                clockTheme = clockTheme,
                isBleConnected = isBleConnected,
                useImperialUnits = useImperialUnits,
                accentColor = accentColor
            )
        }

        // Authentic Circular Speed Limit Sign Badge perched cleanly on the lower-right rim
        val limitKph = displayState.speedLimitKph
        if (showSpeedLimit && limitKph != null) {
            val displayLimit = if (useImperialUnits) (limitKph * 0.621371).roundToInt() else limitKph
            val exceeding = displayState.isExceedingSpeedLimit(speedAlertToleranceKph)
            val badgeScale = if (exceeding && speedAlertEnabled) 1f + 0.08f * overspeedPulse else 1f
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = (-8).dp, y = (-8).dp)
                    .scale(badgeScale)
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(if (exceeding) SignalCrimson else Color(0xFFF6F4EE))
                    .border(
                        width = 4.dp,
                        color = if (exceeding) GaugeIvory else SignalCrimson,
                        shape = CircleShape
                    )
                    .testTag("speed_limit_badge")
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = displayLimit.toString(),
                        fontFamily = BarlowCondensedFamily,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (exceeding) GaugeIvory else Color(0xFF111318),
                        lineHeight = 22.sp
                    )
                    Text(
                        text = if (useImperialUnits) "MPH" else "KM/H",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 7.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (exceeding) GaugeIvory else Color(0xFF3A404D)
                    )
                }
            }
        }
    }
}

@Composable
private fun NavigationDialOverlay(
    displayState: PodDisplayState,
    isBleConnected: Boolean,
    useImperialUnits: Boolean,
    etaDisplayMode: EtaDisplayMode,
    distVal: String,
    distUnit: String,
    accentColor: Color
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize(0.76f)
            .padding(6.dp)
    ) {
        // BLE / Source Badge
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(ObsidianBg.copy(alpha = 0.78f))
                .padding(horizontal = 8.dp, vertical = 3.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (isBleConnected) PodMint else SteelDim)
            )
            Spacer(modifier = Modifier.width(5.dp))
            val tag = when {
                displayState.navSource != ExternalNavSource.BUILT_IN ->
                    displayState.navSource.displayName.uppercase()
                displayState.isOfflineMode -> "OFFLINE GPS"
                isBleConnected -> "BLE SYNC"
                else -> "MIRROR"
            }
            Text(
                text = tag,
                fontFamily = JetBrainsMonoFamily,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                color = if (isBleConnected) PodMint else SteelMuted
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(82.dp)
        ) {
            ManeuverArrowCanvas(
                maneuver = displayState.primaryManeuver,
                roundaboutExit = displayState.roundaboutExit,
                tint = accentColor,
                modifier = Modifier.fillMaxSize()
            )
            if (displayState.primaryManeuver == ManeuverType.ROUNDABOUT && displayState.roundaboutExit > 0) {
                Text(
                    text = displayState.roundaboutExit.toString(),
                    fontFamily = BarlowCondensedFamily,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = GaugeIvory
                )
            }
        }

        // Primary Distance Readout
        val override = displayState.distanceLabelOverride
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.Center
        ) {
            if (displayState.isArrived) {
                Text(
                    text = "ARRIVED",
                    fontFamily = BarlowCondensedFamily,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                    color = PodMint
                )
            } else if (!override.isNullOrBlank()) {
                Text(
                    text = override,
                    fontFamily = BarlowCondensedFamily,
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Bold,
                    color = GaugeIvory,
                    lineHeight = 42.sp
                )
            } else {
                Text(
                    text = distVal,
                    fontFamily = BarlowCondensedFamily,
                    fontSize = 42.sp,
                    fontWeight = FontWeight.Bold,
                    color = GaugeIvory,
                    lineHeight = 42.sp
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = distUnit,
                    fontFamily = BarlowCondensedFamily,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = accentColor,
                    modifier = Modifier.padding(bottom = 5.dp)
                )
            }
        }

        Text(
            text = displayState.roadName.ifBlank { displayState.primaryManeuver.shortLabel },
            style = MaterialTheme.typography.titleSmall,
            color = SteelMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 10.dp)
        )

        Spacer(modifier = Modifier.height(6.dp))

        // Customizable ETA Mode Footer Pill
        val remDistText = NavigationRepository.formatTotalDistance(
            displayState.remainingDistanceMeters,
            useImperialUnits
        )
        val etaSummary = formatCustomEtaText(
            mode = etaDisplayMode,
            etaMinutes = displayState.etaMinutes,
            arrivalTimeText = displayState.arrivalTimeText,
            remainingDistText = remDistText
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Color(0xFF1B2029))
                .padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            val nextTurn = displayState.nextManeuver
            if (nextTurn != null && !displayState.isArrived) {
                ManeuverArrowCanvas(
                    maneuver = nextTurn,
                    roundaboutExit = 0,
                    tint = PodMint,
                    strokeScale = 0.65f,
                    modifier = Modifier.size(15.dp)
                )
            }
            Text(
                text = etaSummary,
                fontFamily = JetBrainsMonoFamily,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = GaugeIvory
            )
        }
    }
}

@Composable
private fun CompassDialOverlay(
    displayState: PodDisplayState,
    isBleConnected: Boolean,
    useImperialUnits: Boolean,
    accentColor: Color
) {
    val headingInt = ((displayState.compassAzimuthDegrees.roundToInt() % 360) + 360) % 360
    val (speedStr, speedUnit) = NavigationRepository.formatSpeed(displayState.speedMps, useImperialUnits)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize(0.72f)
            .padding(8.dp)
    ) {
        Text(
            text = if (isBleConnected) "COMPASS · BLE" else "COMPASS",
            fontFamily = JetBrainsMonoFamily,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.6.sp,
            color = if (isBleConnected) PodMint else accentColor
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = displayState.compassCardinal,
            fontFamily = BarlowCondensedFamily,
            fontSize = 54.sp,
            fontWeight = FontWeight.Bold,
            color = accentColor,
            lineHeight = 52.sp
        )
        Text(
            text = "${headingInt}°",
            fontFamily = JetBrainsMonoFamily,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = GaugeIvory
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "$speedStr $speedUnit",
            fontFamily = JetBrainsMonoFamily,
            fontSize = 11.sp,
            color = SteelMuted,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Color(0xFF191E27))
                .padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun ClockDialOverlay(
    displayState: PodDisplayState,
    clockTheme: ClockTheme,
    isBleConnected: Boolean,
    useImperialUnits: Boolean,
    accentColor: Color
) {
    val (speedStr, speedUnit) = NavigationRepository.formatSpeed(displayState.speedMps, useImperialUnits)

    when (clockTheme) {
        ClockTheme.HERITAGE_ANALOG -> {
            // Minimal centered branding + bottom digital date/BLE dot (hands drawn by Canvas!)
            Box(modifier = Modifier.fillMaxSize(0.72f)) {
                Text(
                    text = "TRIPPER",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 9.sp,
                    letterSpacing = 2.4.sp,
                    color = accentColor.copy(alpha = 0.85f),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 34.dp)
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 26.dp)
                ) {
                    Text(
                        text = displayState.dateLabel.uppercase(),
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 9.sp,
                        color = SteelMuted
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (isBleConnected) "BLE SYNCED" else displayState.clockTimeText,
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isBleConnected) PodMint else SteelDim
                    )
                }
            }
        }
        ClockTheme.MINIMALIST_AVIATOR -> {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxSize(0.72f)
            ) {
                Text(
                    text = displayState.dateLabel.uppercase(),
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    letterSpacing = 1.4.sp,
                    color = SteelMuted
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = displayState.clockTimeText,
                    fontFamily = BarlowCondensedFamily,
                    fontSize = 56.sp,
                    fontWeight = FontWeight.Bold,
                    color = GaugeIvory,
                    lineHeight = 56.sp
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "HDG ${displayState.compassAzimuthDegrees.roundToInt()}° ${displayState.compassCardinal}",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 11.sp,
                    color = accentColor
                )
            }
        }
        ClockTheme.CLASSIC_ROMAN -> {
            Box(modifier = Modifier.fillMaxSize(0.76f)) {
                Text(
                    text = "XII",
                    fontFamily = BarlowCondensedFamily,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = accentColor,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 6.dp)
                )
                Text(
                    text = "VI",
                    fontFamily = BarlowCondensedFamily,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = accentColor,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp)
                )
                Text(
                    text = "IX",
                    fontFamily = BarlowCondensedFamily,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = SteelMuted,
                    modifier = Modifier.align(Alignment.CenterStart).padding(start = 8.dp)
                )
                Text(
                    text = "III",
                    fontFamily = BarlowCondensedFamily,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = SteelMuted,
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 8.dp)
                )
                Text(
                    text = displayState.dateLabel.uppercase(),
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 9.sp,
                    color = SteelDim,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp)
                )
            }
        }
        ClockTheme.TACHOMETER_SPORT -> {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxSize(0.74f)
            ) {
                Text(
                    text = "SPORT TACH",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 9.sp,
                    letterSpacing = 1.8.sp,
                    color = accentColor
                )
                Text(
                    text = speedStr,
                    fontFamily = BarlowCondensedFamily,
                    fontSize = 62.sp,
                    fontWeight = FontWeight.Bold,
                    color = GaugeIvory,
                    lineHeight = 58.sp
                )
                Text(
                    text = speedUnit,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = accentColor
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = displayState.clockTimeText,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = SteelMuted,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFF191E27))
                        .padding(horizontal = 10.dp, vertical = 3.dp)
                )
            }
        }
        ClockTheme.TOURING_TELEMETRY -> {
            val tripDistStr = NavigationRepository.formatTotalDistance(
                displayState.liveTripDistanceMeters,
                useImperialUnits
            )
            val tripMins = (displayState.liveTripDurationSeconds / 60L).toInt()
            val tripTimeStr = if (tripMins >= 60) "${tripMins / 60}h ${tripMins % 60}m" else "${tripMins}m"
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxSize(0.74f)
            ) {
                Text(
                    text = if (isBleConnected) "TOURING · BLE" else "TOURING HUD",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 9.sp,
                    letterSpacing = 1.6.sp,
                    color = if (isBleConnected) PodMint else accentColor
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = displayState.clockTimeText,
                    fontFamily = BarlowCondensedFamily,
                    fontSize = 46.sp,
                    fontWeight = FontWeight.Bold,
                    color = GaugeIvory,
                    lineHeight = 46.sp
                )
                Text(
                    text = "$speedStr $speedUnit · ${displayState.compassCardinal}",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = accentColor
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFF191E27))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "TRIP $tripDistStr",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = GaugeIvory
                    )
                    Text("·", color = SteelDim, fontSize = 9.sp)
                    Text(
                        text = tripTimeStr,
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 9.sp,
                        color = SteelMuted
                    )
                }
            }
        }
        ClockTheme.DIGITAL_CHRONO, ClockTheme.STEALTH_NIGHT -> {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxSize(0.74f)
            ) {
                Text(
                    text = if (clockTheme == ClockTheme.STEALTH_NIGHT) "NIGHT MODE" else "TRIPPER",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 9.sp,
                    letterSpacing = 2.2.sp,
                    color = accentColor
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = displayState.clockTimeText,
                    fontFamily = BarlowCondensedFamily,
                    fontSize = 54.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (clockTheme == ClockTheme.STEALTH_NIGHT) Color(0xFFE0735E) else GaugeIvory,
                    lineHeight = 56.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFF191E27).copy(alpha = if (clockTheme == ClockTheme.STEALTH_NIGHT) 0.55f else 1f))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "$speedStr $speedUnit",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = GaugeIvory
                    )
                    Text(text = "•", color = SteelDim, fontSize = 11.sp)
                    Text(
                        text = displayState.compassCardinal,
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = accentColor
                    )
                }
            }
        }
    }
}

fun formatCustomEtaText(
    mode: EtaDisplayMode,
    etaMinutes: Int,
    arrivalTimeText: String,
    remainingDistText: String
): String {
    val timeText = if (etaMinutes >= 60) "${etaMinutes / 60}h ${etaMinutes % 60}m" else "$etaMinutes min"
    return when (mode) {
        EtaDisplayMode.TIME_AND_DISTANCE -> "$timeText · $remainingDistText"
        EtaDisplayMode.ARRIVAL_AND_DISTANCE -> "ETA $arrivalTimeText · $remainingDistText"
        EtaDisplayMode.TIME_ONLY -> timeText
        EtaDisplayMode.DISTANCE_ONLY -> remainingDistText
        EtaDisplayMode.ARRIVAL_TIME_ONLY -> "ETA $arrivalTimeText"
    }
}

private fun DrawScope.drawStandardInstrumentTicks(
    center: Offset,
    dialRadius: Float,
    accent: Color,
    secondFraction: Float?
) {
    val tickOuter = dialRadius * 0.94f
    for (i in 0 until 60) {
        val angleRad = (i * 6.0 - 90.0) * PI / 180.0
        val isMajor = i % 5 == 0
        val tickInner = if (isMajor) dialRadius * 0.86f else dialRadius * 0.90f
        drawLine(
            color = if (isMajor) SteelMuted.copy(alpha = 0.52f) else SteelDim.copy(alpha = 0.25f),
            start = Offset(center.x + (tickInner * cos(angleRad)).toFloat(), center.y + (tickInner * sin(angleRad)).toFloat()),
            end = Offset(center.x + (tickOuter * cos(angleRad)).toFloat(), center.y + (tickOuter * sin(angleRad)).toFloat()),
            strokeWidth = if (isMajor) 2.2f else 1.2f,
            cap = StrokeCap.Round
        )
    }
    if (secondFraction != null) {
        val arcR = dialRadius * 0.96f
        drawArc(
            color = accent.copy(alpha = 0.85f),
            startAngle = -90f,
            sweepAngle = 360f * secondFraction,
            useCenter = false,
            topLeft = Offset(center.x - arcR, center.y - arcR),
            size = Size(arcR * 2, arcR * 2),
            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}

private fun DrawScope.drawAviatorIndexTicks(
    center: Offset,
    dialRadius: Float,
    accent: Color
) {
    val outer = dialRadius * 0.93f
    for (i in 0 until 12) {
        val angleRad = (i * 30.0 - 90.0) * PI / 180.0
        val isCardinal = i % 3 == 0
        val inner = if (isCardinal) dialRadius * 0.78f else dialRadius * 0.86f
        drawLine(
            color = if (isCardinal) accent else SteelMuted.copy(alpha = 0.65f),
            start = Offset(center.x + (inner * cos(angleRad)).toFloat(), center.y + (inner * sin(angleRad)).toFloat()),
            end = Offset(center.x + (outer * cos(angleRad)).toFloat(), center.y + (outer * sin(angleRad)).toFloat()),
            strokeWidth = if (isCardinal) 5.5f else 2.5f,
            cap = StrokeCap.Round
        )
    }
}

private fun DrawScope.drawHeritageAnalogClock(
    center: Offset,
    dialRadius: Float,
    hour: Int,
    minute: Int,
    second: Int,
    accent: Color
) {
    drawAviatorIndexTicks(center, dialRadius, accent)

    val hourAngle = ((hour % 12) + minute / 60f) * 30f
    val minAngle = (minute + second / 60f) * 6f
    val secAngle = second * 6f

    // Hour hand
    rotate(hourAngle, pivot = center) {
        drawLine(
            color = GaugeIvory,
            start = Offset(center.x, center.y + dialRadius * 0.12f),
            end = Offset(center.x, center.y - dialRadius * 0.46f),
            strokeWidth = 6.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
    // Minute hand
    rotate(minAngle, pivot = center) {
        drawLine(
            color = accent,
            start = Offset(center.x, center.y + dialRadius * 0.15f),
            end = Offset(center.x, center.y - dialRadius * 0.70f),
            strokeWidth = 3.8.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
    // Second sweep needle
    rotate(secAngle, pivot = center) {
        drawLine(
            color = SignalCrimson,
            start = Offset(center.x, center.y + dialRadius * 0.20f),
            end = Offset(center.x, center.y - dialRadius * 0.76f),
            strokeWidth = 1.8.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
    drawCircle(color = accent, radius = 6.dp.toPx(), center = center)
    drawCircle(color = ObsidianBg, radius = 2.5.dp.toPx(), center = center)
}

private fun DrawScope.drawClassicRomanClock(
    center: Offset,
    dialRadius: Float,
    hour: Int,
    minute: Int,
    second: Int,
    accent: Color
) {
    // Classic railway minute chapter ring
    drawCircle(
        color = accent.copy(alpha = 0.25f),
        radius = dialRadius * 0.94f,
        center = center,
        style = Stroke(width = 1.5.dp.toPx())
    )
    drawCircle(
        color = SteelDim.copy(alpha = 0.3f),
        radius = dialRadius * 0.87f,
        center = center,
        style = Stroke(width = 1.dp.toPx())
    )
    for (i in 0 until 12) {
        if (i % 3 == 0) continue // Roman numerals drawn at 12/3/6/9
        val angleRad = (i * 30.0 - 90.0) * PI / 180.0
        val inner = dialRadius * 0.80f
        val outer = dialRadius * 0.91f
        drawLine(
            color = accent.copy(alpha = 0.72f),
            start = Offset(center.x + (inner * cos(angleRad)).toFloat(), center.y + (inner * sin(angleRad)).toFloat()),
            end = Offset(center.x + (outer * cos(angleRad)).toFloat(), center.y + (outer * sin(angleRad)).toFloat()),
            strokeWidth = 3.2f,
            cap = StrokeCap.Round
        )
    }

    val hourAngle = ((hour % 12) + minute / 60f) * 30f
    val minAngle = (minute + second / 60f) * 6f
    val secAngle = second * 6f

    rotate(hourAngle, pivot = center) {
        drawLine(
            color = GaugeIvory,
            start = Offset(center.x, center.y + dialRadius * 0.10f),
            end = Offset(center.x, center.y - dialRadius * 0.44f),
            strokeWidth = 5.5.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
    rotate(minAngle, pivot = center) {
        drawLine(
            color = accent,
            start = Offset(center.x, center.y + dialRadius * 0.14f),
            end = Offset(center.x, center.y - dialRadius * 0.64f),
            strokeWidth = 3.2.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
    rotate(secAngle, pivot = center) {
        drawLine(
            color = SignalCrimson,
            start = Offset(center.x, center.y + dialRadius * 0.18f),
            end = Offset(center.x, center.y - dialRadius * 0.72f),
            strokeWidth = 1.5.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
    drawCircle(color = accent, radius = 5.5.dp.toPx(), center = center)
    drawCircle(color = ObsidianBg, radius = 2.dp.toPx(), center = center)
}

private fun DrawScope.drawTachometerSportRing(
    center: Offset,
    dialRadius: Float,
    speedKph: Float,
    accent: Color
) {
    val totalSegments = 24
    val startDeg = 135.0
    val sweepTotal = 270.0
    val activeSegments = ((speedKph.coerceIn(0f, 160f) / 160f) * totalSegments).roundToInt()

    for (i in 0 until totalSegments) {
        val deg = startDeg + (i.toDouble() / (totalSegments - 1)) * sweepTotal
        val rad = deg * PI / 180.0
        val inner = dialRadius * 0.80f
        val outer = dialRadius * 0.94f
        val isRedline = i >= totalSegments - 4
        val color = when {
            i < activeSegments && isRedline -> SignalCrimson
            i < activeSegments -> accent
            isRedline -> SignalCrimson.copy(alpha = 0.28f)
            else -> SteelDim.copy(alpha = 0.26f)
        }
        drawLine(
            color = color,
            start = Offset(center.x + (inner * cos(rad)).toFloat(), center.y + (inner * sin(rad)).toFloat()),
            end = Offset(center.x + (outer * cos(rad)).toFloat(), center.y + (outer * sin(rad)).toFloat()),
            strokeWidth = 4.5.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}

private fun DrawScope.drawTouringTelemetryRings(
    center: Offset,
    dialRadius: Float,
    secondFraction: Float,
    speedKph: Float,
    accent: Color
) {
    val outerR = dialRadius * 0.94f
    val innerR = dialRadius * 0.84f
    // Upper speed gauge arc
    drawArc(
        color = SteelDim.copy(alpha = 0.22f),
        startAngle = 160f,
        sweepAngle = 220f,
        useCenter = false,
        topLeft = Offset(center.x - outerR, center.y - outerR),
        size = Size(outerR * 2, outerR * 2),
        style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round)
    )
    drawArc(
        color = accent,
        startAngle = 160f,
        sweepAngle = 220f * (speedKph.coerceIn(0f, 140f) / 140f).coerceAtLeast(0.04f),
        useCenter = false,
        topLeft = Offset(center.x - outerR, center.y - outerR),
        size = Size(outerR * 2, outerR * 2),
        style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round)
    )
    // Lower seconds heartbeat arc
    drawArc(
        color = PodMint.copy(alpha = 0.65f),
        startAngle = 35f,
        sweepAngle = 110f * secondFraction.coerceAtLeast(0.05f),
        useCenter = false,
        topLeft = Offset(center.x - innerR, center.y - innerR),
        size = Size(innerR * 2, innerR * 2),
        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
    )
}

private fun DrawScope.drawCompassRoseDial(
    center: Offset,
    dialRadius: Float,
    azimuth: Float,
    accent: Color
) {
    // Rotating compass ring aligned to Magnetic North
    rotate(degrees = -azimuth, pivot = center) {
        val outer = dialRadius * 0.94f
        for (deg in 0 until 360 step 10) {
            val rad = (deg - 90.0) * PI / 180.0
            val isCardinal = deg % 90 == 0
            val isMajor = deg % 30 == 0
            val inner = when {
                isCardinal -> dialRadius * 0.78f
                isMajor -> dialRadius * 0.85f
                else -> dialRadius * 0.90f
            }
            drawLine(
                color = when {
                    deg == 0 -> SignalCrimson
                    isCardinal -> accent
                    isMajor -> SteelMuted.copy(alpha = 0.65f)
                    else -> SteelDim.copy(alpha = 0.3f)
                },
                start = Offset(center.x + (inner * cos(rad)).toFloat(), center.y + (inner * sin(rad)).toFloat()),
                end = Offset(center.x + (outer * cos(rad)).toFloat(), center.y + (outer * sin(rad)).toFloat()),
                strokeWidth = if (isCardinal) 4.5f else if (isMajor) 2.5f else 1.2f,
                cap = StrokeCap.Round
            )
        }
        // Bold North Triangle Pointer
        val northTip = Offset(center.x, center.y - dialRadius * 0.92f)
        val triangle = Path().apply {
            moveTo(northTip.x, northTip.y)
            lineTo(northTip.x - 9.dp.toPx(), northTip.y + 16.dp.toPx())
            lineTo(northTip.x + 9.dp.toPx(), northTip.y + 16.dp.toPx())
            close()
        }
        drawPath(triangle, color = SignalCrimson)
    }

    // Fixed forward bike heading lubber mark at 12 o'clock
    drawLine(
        color = PodMint,
        start = Offset(center.x, center.y - dialRadius * 1.01f),
        end = Offset(center.x, center.y - dialRadius * 0.86f),
        strokeWidth = 3.5.dp.toPx(),
        cap = StrokeCap.Round
    )
}

@Composable
fun ManeuverArrowCanvas(
    maneuver: ManeuverType,
    roundaboutExit: Int,
    tint: Color,
    modifier: Modifier = Modifier,
    strokeScale: Float = 1f
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = (size.minDimension * 0.12f * strokeScale).coerceAtLeast(2.5f)
        val headSize = size.minDimension * 0.24f

        when (maneuver) {
            ManeuverType.STRAIGHT, ManeuverType.DEPART, ManeuverType.IDLE_CLOCK -> {
                drawLine(tint, Offset(w * 0.5f, h * 0.86f), Offset(w * 0.5f, h * 0.22f), stroke, StrokeCap.Round)
                drawArrowHead(Offset(w * 0.5f, h * 0.16f), -90f, headSize, tint, stroke)
            }
            ManeuverType.RIGHT -> {
                val p = Path().apply {
                    moveTo(w * 0.30f, h * 0.86f)
                    lineTo(w * 0.30f, h * 0.44f)
                    quadraticTo(w * 0.30f, h * 0.32f, w * 0.44f, h * 0.32f)
                    lineTo(w * 0.78f, h * 0.32f)
                }
                drawPath(p, tint, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawArrowHead(Offset(w * 0.84f, h * 0.32f), 0f, headSize, tint, stroke)
            }
            ManeuverType.LEFT -> {
                val p = Path().apply {
                    moveTo(w * 0.70f, h * 0.86f)
                    lineTo(w * 0.70f, h * 0.44f)
                    quadraticTo(w * 0.70f, h * 0.32f, w * 0.56f, h * 0.32f)
                    lineTo(w * 0.22f, h * 0.32f)
                }
                drawPath(p, tint, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawArrowHead(Offset(w * 0.16f, h * 0.32f), 180f, headSize, tint, stroke)
            }
            ManeuverType.SLIGHT_RIGHT, ManeuverType.FORK_RIGHT -> {
                val p = Path().apply {
                    moveTo(w * 0.36f, h * 0.86f)
                    lineTo(w * 0.36f, h * 0.54f)
                    lineTo(w * 0.72f, h * 0.22f)
                }
                drawPath(p, tint, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawArrowHead(Offset(w * 0.76f, h * 0.18f), -42f, headSize, tint, stroke)
            }
            ManeuverType.SLIGHT_LEFT, ManeuverType.FORK_LEFT -> {
                val p = Path().apply {
                    moveTo(w * 0.64f, h * 0.86f)
                    lineTo(w * 0.64f, h * 0.54f)
                    lineTo(w * 0.28f, h * 0.22f)
                }
                drawPath(p, tint, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawArrowHead(Offset(w * 0.24f, h * 0.18f), -138f, headSize, tint, stroke)
            }
            ManeuverType.SHARP_RIGHT -> {
                val p = Path().apply {
                    moveTo(w * 0.28f, h * 0.84f)
                    lineTo(w * 0.28f, h * 0.26f)
                    lineTo(w * 0.74f, h * 0.64f)
                }
                drawPath(p, tint, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawArrowHead(Offset(w * 0.78f, h * 0.68f), 40f, headSize, tint, stroke)
            }
            ManeuverType.SHARP_LEFT -> {
                val p = Path().apply {
                    moveTo(w * 0.72f, h * 0.84f)
                    lineTo(w * 0.72f, h * 0.26f)
                    lineTo(w * 0.26f, h * 0.64f)
                }
                drawPath(p, tint, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawArrowHead(Offset(w * 0.22f, h * 0.68f), 140f, headSize, tint, stroke)
            }
            ManeuverType.U_TURN_LEFT, ManeuverType.U_TURN_RIGHT -> {
                val isLeft = maneuver == ManeuverType.U_TURN_LEFT
                val startX = if (isLeft) w * 0.70f else w * 0.30f
                val endX = if (isLeft) w * 0.30f else w * 0.70f
                val p = Path().apply {
                    moveTo(startX, h * 0.84f)
                    lineTo(startX, h * 0.38f)
                    arcTo(
                        rect = Rect(w * 0.30f, h * 0.18f, w * 0.70f, h * 0.58f),
                        startAngleDegrees = if (isLeft) 0f else 180f,
                        sweepAngleDegrees = if (isLeft) -180f else 180f,
                        forceMoveTo = false
                    )
                    lineTo(endX, h * 0.72f)
                }
                drawPath(p, tint, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawArrowHead(Offset(endX, h * 0.78f), 90f, headSize, tint, stroke)
            }
            ManeuverType.ROUNDABOUT -> {
                val center = Offset(w * 0.5f, h * 0.50f)
                val ringR = size.minDimension * 0.26f
                drawCircle(tint.copy(alpha = 0.35f), ringR, center, style = Stroke(stroke * 0.85f))
                drawLine(tint, Offset(w * 0.5f, h * 0.90f), Offset(w * 0.5f, center.y + ringR), stroke * 0.85f, StrokeCap.Round)
                val sweep = when (roundaboutExit) {
                    1 -> 90f
                    2 -> 180f
                    3 -> 270f
                    else -> 180f
                }
                drawArc(
                    color = tint,
                    startAngle = 90f,
                    sweepAngle = -sweep,
                    useCenter = false,
                    topLeft = Offset(center.x - ringR, center.y - ringR),
                    size = Size(ringR * 2, ringR * 2),
                    style = Stroke(stroke, cap = StrokeCap.Round)
                )
                val exitAngleDeg = 90f - sweep
                val rad = exitAngleDeg * PI / 180.0
                val exitStart = Offset(center.x + (ringR * cos(rad)).toFloat(), center.y + (ringR * sin(rad)).toFloat())
                val exitEnd = Offset(center.x + ((ringR + size.minDimension * 0.18f) * cos(rad)).toFloat(), center.y + ((ringR + size.minDimension * 0.18f) * sin(rad)).toFloat())
                drawLine(tint, exitStart, exitEnd, stroke, StrokeCap.Round)
                drawArrowHead(exitEnd, exitAngleDeg, headSize * 0.85f, tint, stroke)
            }
            ManeuverType.MERGE -> {
                val p1 = Path().apply {
                    moveTo(w * 0.28f, h * 0.84f)
                    lineTo(w * 0.5f, h * 0.50f)
                    lineTo(w * 0.5f, h * 0.22f)
                }
                val p2 = Path().apply {
                    moveTo(w * 0.72f, h * 0.84f)
                    lineTo(w * 0.5f, h * 0.50f)
                }
                drawPath(p1, tint, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawPath(p2, tint.copy(alpha = 0.55f), style = Stroke(stroke * 0.85f, cap = StrokeCap.Round))
                drawArrowHead(Offset(w * 0.5f, h * 0.16f), -90f, headSize, tint, stroke)
            }
            ManeuverType.ARRIVE -> {
                val pinCenter = Offset(w * 0.5f, h * 0.42f)
                drawCircle(tint, size.minDimension * 0.22f, pinCenter, style = Stroke(stroke))
                drawCircle(tint, size.minDimension * 0.08f, pinCenter)
                drawLine(tint, Offset(w * 0.5f, h * 0.64f), Offset(w * 0.5f, h * 0.86f), stroke, StrokeCap.Round)
                drawLine(tint.copy(alpha = 0.5f), Offset(w * 0.28f, h * 0.86f), Offset(w * 0.72f, h * 0.86f), stroke * 0.8f, StrokeCap.Round)
            }
            ManeuverType.REROUTING -> {
                val r = size.minDimension * 0.30f
                val c = Offset(w * 0.5f, h * 0.5f)
                drawArc(
                    color = tint,
                    startAngle = -45f,
                    sweepAngle = 260f,
                    useCenter = false,
                    topLeft = Offset(c.x - r, c.y - r),
                    size = Size(r * 2, r * 2),
                    style = Stroke(stroke, cap = StrokeCap.Round)
                )
                val tipRad = 215.0 * PI / 180.0
                drawArrowHead(
                    Offset(c.x + (r * cos(tipRad)).toFloat(), c.y + (r * sin(tipRad)).toFloat()),
                    130f, headSize * 0.8f, tint, stroke
                )
            }
        }
    }
}

private fun DrawScope.drawArrowHead(
    tip: Offset,
    directionDegrees: Float,
    headSize: Float,
    tint: Color,
    strokeWidth: Float
) {
    val rad1 = (directionDegrees + 142f) * PI / 180.0
    val rad2 = (directionDegrees - 142f) * PI / 180.0
    val wing1 = Offset(tip.x + (headSize * cos(rad1)).toFloat(), tip.y + (headSize * sin(rad1)).toFloat())
    val wing2 = Offset(tip.x + (headSize * cos(rad2)).toFloat(), tip.y + (headSize * sin(rad2)).toFloat())
    val headPath = Path().apply {
        moveTo(wing1.x, wing1.y)
        lineTo(tip.x, tip.y)
        lineTo(wing2.x, wing2.y)
    }
    drawPath(headPath, tint, style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
}
