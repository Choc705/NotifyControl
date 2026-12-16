package com.example.notifycontrol


import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch

//UI File

//Helper for formatting time
fun formatTime(millis: Long): String =
    java.text.DateFormat.getDateTimeInstance().format(java.util.Date(millis))

//Sets up UI for a single row/rule
@Composable
fun RuleRow(rule: Rule, onToggle: (Boolean) -> Unit, onDelete: () -> Unit) {
    Row (
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = rule.action.name, style = MaterialTheme.typography.titleMedium)
            Text(text = rule.packageName)
            if (rule.channelId != null) {Text(text = rule.channelId)}
            if (rule.conversationId != null) {Text(text = rule.conversationId)}
            if (rule.senderName != null) {Text(text = rule.senderName)}
            if (rule.intervalMs != null) {Text(text = "Every ${rule.intervalMs / 1000}s (${rule.overflowMode})")}
            if (rule.action == Action.MUTE) {Text(text = if (rule.mutedUntil != null) formatTime(rule.mutedUntil) else "Forever")}
        }
        Switch(checked = rule.enabled, onCheckedChange = onToggle)
        Button(onClick = onDelete) {Text("Delete")}
    }
}

//Sets up UI for the list of rules (main screen)
@Composable
fun RuleListScreen(dao: RuleDao, modifier: Modifier = Modifier) {
    //remember(dao) makes Compose keep the same Flow object across redraws (without it, observeAll() would be called every time and create a new Flow)
    val flow = remember(dao) {dao.observeAll()}
    val rules by flow.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()

    LazyColumn(modifier = modifier) {
        //key = {it.id} is telling UI list which row is which using the id
        items(rules, key = {it.id}) { rule ->
            RuleRow(
                rule = rule,
                //These set the RuleRow parameter functions
                //They launch a coroutine that call DAO functions to update the DAO and therefore the database (DAO read/writes can't run on main thread)
                onDelete = {scope.launch {dao.delete(rule)}},
                onToggle = {checked -> scope.launch {dao.update(rule.copy(enabled = checked))}} //Rule is immutable, so it makes a copy with a different enabled value. scopeKey stays the same.
            )
        }
    }
}