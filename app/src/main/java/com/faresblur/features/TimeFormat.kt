package com.faresblur.features

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.faresblur.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Locale-aware, resource-backed relative timestamp for event rows. */
@Composable
fun relativeTime(timestamp: Long): String {
    val minutes = ((System.currentTimeMillis() - timestamp) / 60_000L).toInt().coerceAtLeast(0)
    return when {
        minutes < 1 -> SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timestamp))
        minutes < 60 -> stringResource(R.string.common_minutes_ago, minutes)
        minutes < 1_440 -> stringResource(R.string.common_hours_ago, minutes / 60)
        else -> stringResource(R.string.common_days_ago, minutes / 1_440)
    }
}

fun formatTimestamp(timestamp: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(timestamp))
