/*
 * SPDX-FileCopyrightText: Copyright (C) 2026 Mazen (Mazen-V500)
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This file is part of LinkFix.
 * LinkFix is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */

package com.linkfix.app.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.core.graphics.createBitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.linkfix.app.R
import com.linkfix.app.model.DomainEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private object AppIconCache {
    private val cache = object : LinkedHashMap<String, ImageBitmap>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean {
            return size > 240
        }
    }

    @Synchronized
    fun get(pkg: String): ImageBitmap? = cache[pkg]

    @Synchronized
    fun put(pkg: String, bitmap: ImageBitmap) {
        cache[pkg] = bitmap
    }
}

@Composable
fun AppIcon(
    packageName: String,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp
) {
    val context = LocalContext.current
    var bitmap by remember(packageName) { mutableStateOf(AppIconCache.get(packageName)) }

    LaunchedEffect(packageName) {
        if (bitmap == null) {
            val loaded = withContext(Dispatchers.IO) {
                try {
                    val drawable = context.packageManager.getApplicationIcon(packageName)
                    drawable.toImageBitmap(128)
                } catch (_: Throwable) {
                    null
                }
            }
            if (loaded != null) {
                AppIconCache.put(packageName, loaded)
                bitmap = loaded
            }
        }
    }

    val cornerShape = RoundedCornerShape(percent = 28)
    val current = bitmap
    if (current != null) {
        Image(
            bitmap = current,
            contentDescription = null,
            modifier = modifier
                .size(size)
                .clip(cornerShape)
        )
    } else {
        Box(
            modifier = modifier
                .size(size)
                .clip(cornerShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Android,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(size * 0.54f)
            )
        }
    }
}

/**
 * Standalone in-app LinkFix logo glyph (without the launcher background tile),
 * tinted to adapt cleanly to Light, Dark, and Dynamic Color themes.
 */
@Composable
fun LinkFixBrandMark(
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    tint: Color = MaterialTheme.colorScheme.primary
) {
    Icon(
        painter = painterResource(R.drawable.ic_linkfix_mark),
        contentDescription = null,
        tint = tint,
        modifier = modifier.size(size)
    )
}

/**
 * Creator personal brand emblem (`Mazen` / `Mazen-V500`), tinted dynamically
 * with Material 3 theme tokens so it stays crisp in Light, Dark, and Dynamic Color.
 */
@Composable
fun MazenBrandMark(
    modifier: Modifier = Modifier,
    size: Dp = 16.dp,
    tint: Color = LocalContentColor.current
) {
    Icon(
        painter = painterResource(R.drawable.ic_mazen_logo),
        contentDescription = null,
        tint = tint,
        modifier = modifier.size(size)
    )
}

@Composable
fun StatusPill(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    showWarning: Boolean = false
) {
    val icon = leadingIcon ?: if (showWarning) Icons.Rounded.WarningAmber else null
    Surface(
        shape = CircleShape,
        color = containerColor,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(13.dp)
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = contentColor,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Forces left-to-right directionality for technical strings such as Android
 * package names, domains, URLs, and shell output so they stay readable in RTL locales.
 */
@Composable
fun LtrContent(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        content()
    }
}

@Composable
fun DomainStatusPill(
    entry: DomainEntry,
    modifier: Modifier = Modifier,
    linkHandlingAllowed: Boolean = true
) {
    val label = when {
        !linkHandlingAllowed -> stringResource(R.string.domain_state_links_off)
        entry.verificationState == "verified" -> stringResource(R.string.domain_state_verified)
        entry.verificationState == "approved" -> stringResource(R.string.domain_state_approved)
        entry.verificationState == "system_configured" -> stringResource(R.string.domain_state_system)
        entry.isUserEnabled -> stringResource(R.string.domain_state_user_enabled)
        entry.isUserDisabled -> stringResource(R.string.domain_state_user_disabled)
        entry.verificationState.toIntOrNull()?.let { it >= 1024 } == true ->
            stringResource(R.string.domain_state_unverified_code, entry.verificationState)
        entry.verificationState == "none" -> stringResource(R.string.domain_state_none)
        else -> entry.verificationState
    }

    val (bg, fg) = when {
        !linkHandlingAllowed ->
            MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
        entry.isEffectivelyActive ->
            MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        entry.isNumericFailure ->
            MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
        else ->
            MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }

    StatusPill(
        text = label,
        containerColor = bg,
        contentColor = fg,
        modifier = modifier
    )
}

private fun Drawable.toImageBitmap(targetPx: Int): ImageBitmap {
    if (this is BitmapDrawable && bitmap != null && !bitmap.isRecycled) {
        return bitmap.asImageBitmap()
    }
    val bmp = createBitmap(targetPx, targetPx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    setBounds(0, 0, canvas.width, canvas.height)
    draw(canvas)
    return bmp.asImageBitmap()
}
