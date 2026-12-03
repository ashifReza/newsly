package com.example.newsly.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.newsly.data.AppSettings
import com.example.newsly.data.Category
import com.example.newsly.data.LiveScope
import com.example.newsly.ui.components.PillToggle
import androidx.core.content.ContextCompat
import android.content.pm.PackageManager
import com.example.newsly.data.Settings
import com.example.newsly.live.LiveHeadlines
import com.example.newsly.ui.theme.Newsly

/** Settings for the live headline in the notification drawer: on/off, topics and keywords. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LiveHeadlinesSettings(appSettings: AppSettings, settings: Settings, modifier: Modifier = Modifier) {
    val c = Newsly.colors
    val context = LocalContext.current
    var permissionDenied by remember { mutableStateOf(false) }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionDenied = !granted
        if (granted) appSettings.setLiveHeadlines(true)
    }

    fun setEnabled(on: Boolean) {
        if (on && !LiveHeadlines.canPost(context) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            askPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            appSettings.setLiveHeadlines(on)
        }
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text("Live headline", style = MaterialTheme.typography.titleSmall, color = c.ink)
                Text(
                    "Keeps a story from your interests in the notification drawer, refreshed every half hour.",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.muted,
                )
            }
            Switch(
                checked = settings.liveHeadlines,
                onCheckedChange = ::setEnabled,
                colors = SwitchDefaults.colors(checkedTrackColor = c.accent, checkedThumbColor = c.surface),
            )
        }
        if (permissionDenied) {
            Text(
                "Newsly needs permission to show notifications. You can allow it in the phone's Settings → Apps → Newsly.",
                style = MaterialTheme.typography.bodySmall,
                color = c.accentText,
            )
        }

        if (settings.liveHeadlines) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Sound for a new top story", style = MaterialTheme.typography.titleSmall, color = c.ink)
                    Text("A short chime when the top story changes. Next and refreshes stay silent.", style = MaterialTheme.typography.bodySmall, color = c.muted)
                }
                Switch(
                    checked = settings.liveSound,
                    onCheckedChange = appSettings::setLiveSound,
                    colors = SwitchDefaults.colors(checkedTrackColor = c.accent, checkedThumbColor = c.surface),
                )
            }

            Text("Stories from", style = MaterialTheme.typography.titleSmall, color = c.ink)
            PillToggle(
                options = listOf("Worldwide", "Near me"),
                selected = if (settings.liveScope == LiveScope.NEAR_ME) 1 else 0,
                onSelect = { appSettings.setLiveScope(if (it == 1) LiveScope.NEAR_ME else LiveScope.WORLD) },
            )
            if (settings.liveScope == LiveScope.NEAR_ME) {
                val hasLocation = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                    PackageManager.PERMISSION_GRANTED
                Text(
                    if (hasLocation) "Only stories about your city and country, using the place from the Near you tab."
                    else "Only stories about your country. Allow location on the Near you tab to get your city's news too.",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.muted,
                )
            }

            Text("Your interests", style = MaterialTheme.typography.titleSmall, color = c.ink)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Category.entries.forEach { category ->
                    Pill(
                        label = if (category == Category.TOP) "Top stories" else category.label,
                        selected = category in settings.interests,
                        onClick = { appSettings.toggleInterest(category) },
                    )
                }
            }

            Text("Topics to follow", style = MaterialTheme.typography.titleSmall, color = c.ink)
            var draft by rememberSaveable { mutableStateOf("") }
            fun add() {
                appSettings.addKeyword(draft)
                draft = ""
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.take(40) },
                    placeholder = { Text("e.g. cricket, climate, AI") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { add() }),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = c.accent, unfocusedBorderColor = c.line),
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = ::add, enabled = draft.isNotBlank()) { Text("Add", color = if (draft.isNotBlank()) c.accentText else c.muted) }
            }
            if (settings.keywords.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    settings.keywords.forEach { keyword ->
                        Pill(label = "$keyword  ✕", selected = true, onClick = { appSettings.removeKeyword(keyword) })
                    }
                }
            }
            if (settings.interests.isEmpty() && settings.keywords.isEmpty()) {
                Text("Pick at least one interest or topic.", style = MaterialTheme.typography.bodySmall, color = c.accentText)
            }
        }
    }
}

@Composable
private fun Pill(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = Newsly.colors
    val shape = RoundedCornerShape(50)
    Text(
        label,
        style = MaterialTheme.typography.labelLarge,
        color = if (selected) c.onStrong else c.ink,
        modifier = Modifier
            .clip(shape)
            .background(if (selected) c.strong else c.surface)
            .border(1.dp, if (selected) c.strong else c.line, shape)
            .clickable(role = Role.Checkbox, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 16.dp, vertical = 9.dp),
    )
}
