/*
 * SPDX-FileCopyrightText: 2026 Mazen-V500 and LinkFix contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This file is part of LinkFix.
 * LinkFix is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */

package com.linkfix.app.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.pullToRefreshIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

private const val TWO_PI = (2.0 * PI).toFloat()
private const val MORPH_SAMPLES = 96

// Harmonic weights (a4, a5, a6, a8) defining four smooth organic Material 3 Expressive
// silhouettes: 8-lobe soft burst, 4-leaf clover, 6-lobe scallop, and 5-lobe blossom.
private val MORPH_KEYFRAMES = arrayOf(
    floatArrayOf(0.00f, 0.00f, 0.00f, 0.13f),
    floatArrayOf(0.22f, 0.00f, 0.00f, -0.02f),
    floatArrayOf(0.00f, 0.00f, 0.16f, 0.00f),
    floatArrayOf(0.00f, 0.17f, 0.00f, 0.00f)
)
private const val MORPH_NORMALIZER = 1.24f

/**
 * Computes the normalized radial distance (strictly within `(0, 1]`) for a morphing
 * Material 3 Expressive shape at angle [theta] and continuous cycle position [morphProgress].
 */
internal fun expressiveMorphRadius(theta: Float, morphProgress: Float): Float {
    val count = MORPH_KEYFRAMES.size
    val wrapped = ((morphProgress % 1f) + 1f) % 1f
    val scaled = wrapped * count
    val idx = floor(scaled).toInt() % count
    val next = (idx + 1) % count
    val t = FastOutSlowInEasing.transform(scaled - floor(scaled))

    val k0 = MORPH_KEYFRAMES[idx]
    val k1 = MORPH_KEYFRAMES[next]
    val a4 = k0[0] + (k1[0] - k0[0]) * t
    val a5 = k0[1] + (k1[1] - k0[1]) * t
    val a6 = k0[2] + (k1[2] - k0[2]) * t
    val a8 = k0[3] + (k1[3] - k0[3]) * t

    val raw = 1f +
        a4 * cos(4f * theta) +
        a5 * cos(5f * theta) +
        a6 * cos(6f * theta) +
        a8 * cos(8f * theta)
    return (raw / MORPH_NORMALIZER).coerceIn(0.45f, 1f)
}

/**
 * Pure-Compose Material 3 Expressive morphing & rotating organic loading indicator.
 * Used in place of legacy [androidx.compose.material3.CircularProgressIndicator] so the
 * project stays on stable Compose BOM 2025.05.01 / Kotlin 2.0.21 with zero extra deps.
 *
 * When [progress] is non-null (such as during a pull-to-refresh gesture), morphing and
 * rotation are scrubbed directly by [progress].
 */
@Composable
fun ExpressiveLoadingIndicator(
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    progress: Float? = null
) {
    val morphPhase: Float
    val rotationDeg: Float
    if (progress != null) {
        val clamped = progress.coerceAtLeast(0f)
        morphPhase = clamped * 0.45f
        rotationDeg = clamped * 220f
    } else {
        val transition = rememberInfiniteTransition(label = "expressive_loading")
        val animatedMorph by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "morph_phase"
        )
        val animatedRotation by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "rotation_deg"
        )
        morphPhase = animatedMorph
        rotationDeg = animatedRotation
    }

    val path = remember { Path() }
    Canvas(modifier = modifier.size(size)) {
        val radius = this.size.minDimension / 2f
        val cx = center.x
        val cy = center.y
        path.reset()
        for (i in 0 until MORPH_SAMPLES) {
            val theta = TWO_PI * i / MORPH_SAMPLES
            val r = radius * expressiveMorphRadius(theta, morphPhase)
            val x = cx + r * cos(theta)
            val y = cy + r * sin(theta)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        rotate(degrees = rotationDeg, pivot = center) {
            drawPath(path = path, color = color, style = Fill)
        }
    }
}

/**
 * Contained Material 3 Expressive loading indicator matching Android 16/17's
 * `ContainedLoadingIndicator`: a morphing shape inside a subtle circular container.
 */
@Composable
fun ExpressiveContainedLoadingIndicator(
    modifier: Modifier = Modifier,
    containerSize: Dp = 52.dp,
    indicatorSize: Dp = 30.dp,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    indicatorColor: Color = MaterialTheme.colorScheme.onPrimaryContainer
) {
    Surface(
        shape = CircleShape,
        color = containerColor,
        modifier = modifier.size(containerSize)
    ) {
        Box(contentAlignment = Alignment.Center) {
            ExpressiveLoadingIndicator(
                size = indicatorSize,
                color = indicatorColor
            )
        }
    }
}

/**
 * Pure-Compose Material 3 Expressive wavy indeterminate linear progress indicator.
 * Replaces legacy flat [androidx.compose.material3.LinearProgressIndicator].
 */
@Composable
fun ExpressiveWavyLinearIndicator(
    modifier: Modifier = Modifier.fillMaxWidth(),
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    height: Dp = 8.dp,
    strokeWidth: Dp = 2.8.dp,
    wavelength: Dp = 22.dp
) {
    val transition = rememberInfiniteTransition(label = "expressive_wavy_linear")
    val travel by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_travel"
    )
    val wavePhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = TWO_PI,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 700, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )
    val path = remember { Path() }

    Canvas(modifier = modifier.height(height)) {
        val w = size.width
        val cy = size.height / 2f
        val strokePx = strokeWidth.toPx().coerceAtLeast(1f)
        val pad = strokePx / 2f
        val usableW = (w - strokePx).coerceAtLeast(1f)
        val maxAmp = ((size.height - strokePx) / 2f).coerceAtLeast(0.5f)
        val wlPx = wavelength.toPx().coerceAtLeast(8f)
        val isRtl = layoutDirection == LayoutDirection.Rtl

        // Subtle rounded baseline track
        drawLine(
            color = trackColor,
            start = Offset(pad, cy),
            end = Offset(w - pad, cy),
            strokeWidth = strokePx * 0.65f,
            cap = StrokeCap.Round
        )

        val strokeStyle = Stroke(
            width = strokePx,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )

        // Draw two staggered indeterminate traveling wave segments for continuous motion.
        for (seg in 0..1) {
            val local = (travel + seg * 0.5f) % 1f
            val headFrac = FastOutSlowInEasing.transform((local * 1.35f).coerceIn(0f, 1f))
            val tailFrac = FastOutSlowInEasing.transform(((local - 0.30f) / 0.70f).coerceIn(0f, 1f))
            val span = headFrac - tailFrac
            if (span <= 0.02f) continue

            val startX = if (isRtl) pad + (1f - headFrac) * usableW else pad + tailFrac * usableW
            val endX = if (isRtl) pad + (1f - tailFrac) * usableW else pad + headFrac * usableW
            val segLen = (endX - startX).coerceAtLeast(1f)
            val steps = (segLen / 3f).toInt().coerceIn(8, 140)
            val phaseSign = if (isRtl) 1f else -1f

            path.reset()
            for (i in 0..steps) {
                val u = i.toFloat() / steps
                val x = startX + u * segLen
                // Taper wave amplitude smoothly to 0 at both caps so ends rest on the centerline.
                val envelope = (u / 0.14f).coerceIn(0f, 1f) * ((1f - u) / 0.14f).coerceIn(0f, 1f)
                val y = cy + sin(TWO_PI * x / wlPx + phaseSign * wavePhase) * maxAmp * envelope
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path = path, color = color, style = strokeStyle)
        }
    }
}

/**
 * Pull-to-refresh indicator using [ExpressiveLoadingIndicator] inside M3's
 * [pullToRefreshIndicator] container modifier.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpressivePullToRefreshIndicator(
    state: PullToRefreshState,
    isRefreshing: Boolean,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    indicatorColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    threshold: Dp = PullToRefreshDefaults.PositionalThreshold
) {
    Box(
        modifier = modifier.pullToRefreshIndicator(
            state = state,
            isRefreshing = isRefreshing,
            containerColor = containerColor,
            shape = CircleShape,
            threshold = threshold
        ),
        contentAlignment = Alignment.Center
    ) {
        Crossfade(
            targetState = isRefreshing,
            animationSpec = tween(durationMillis = 150),
            label = "ptr_expressive_indicator"
        ) { refreshing ->
            if (refreshing) {
                ExpressiveLoadingIndicator(
                    size = 24.dp,
                    color = indicatorColor
                )
            } else {
                ExpressiveLoadingIndicator(
                    size = 24.dp,
                    color = indicatorColor,
                    progress = state.distanceFraction
                )
            }
        }
    }
}
