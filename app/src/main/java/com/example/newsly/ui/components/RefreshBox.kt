package com.example.newsly.ui.components

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView

/**
 * Pull to refresh with a light tick at the point where letting go will refresh. One tick per
 * pull, and none when the app refreshes by itself. Follows the phone's touch feedback setting.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RefreshBox(refreshing: Boolean, onRefresh: () -> Unit, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val state = rememberPullToRefreshState()
    val view = LocalView.current
    val busy by rememberUpdatedState(refreshing)
    LaunchedEffect(state) {
        var armed = true
        snapshotFlow { state.distanceFraction }.collect { pulled ->
            if (pulled >= 1f && armed) {
                armed = false
                if (!busy) view.performHapticFeedback(TICK)
            } else if (pulled < 0.5f) {
                armed = true
            }
        }
    }
    PullToRefreshBox(isRefreshing = refreshing, onRefresh = onRefresh, modifier = modifier, state = state, content = content)
}

private val TICK =
    if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE else HapticFeedbackConstants.CONTEXT_CLICK
