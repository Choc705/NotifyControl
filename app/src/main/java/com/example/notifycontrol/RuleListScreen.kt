package com.example.notifycontrol


import android.Manifest
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteConstraintException
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
//UI File

//Helper for formatting time
fun formatTime(millis: Long): String =
    java.text.DateFormat.getDateTimeInstance().format(java.util.Date(millis))

//Returns set of package names that currently hold notification access
fun isListenerEnabled(context: Context): Boolean =
    NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

@Composable
fun SetupBanner(message: String, buttonText: String, onClick: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(message)
            Button(onClick = onClick, modifier = Modifier.padding(top = 8.dp)) {
                Text(buttonText)
            }
        }
    }
}

@Composable
fun SetupBanners() {
    val context = LocalContext.current
    var accessGranted by remember { mutableStateOf(isListenerEnabled(context)) }
    var notificationsAllowed by remember { mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled()) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        notificationsAllowed = NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationsAllowed) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        accessGranted = isListenerEnabled(context)
        notificationsAllowed = NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    if (!accessGranted) {
        SetupBanner(
            message = "NotifyControl needs notification access to see and manage your notifications.",
            buttonText = "Open Settings",
            onClick = {
                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
            }
        )
    }
    if (!notificationsAllowed) {
        SetupBanner(
            message = "Outgoing notifications are blocked, so throttle summaries can't be shown.",
            buttonText = "Open notification settings",
            onClick = {
                context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
            }
        )
    }
}

//Mute time slider presets
data class TimerPreset(val label: String, val durationMs: Long?) //null = forever
val timerPresets = listOf(
    TimerPreset("1 minute", 60_000L),
    TimerPreset("15 minutes", 15 * 60_000L),
    TimerPreset("30 minutes", 30 * 60_000L),
    TimerPreset("1 hour", 60 * 60_000L),
    TimerPreset("2 hours", 2 * 60 * 60_000L),
    TimerPreset("4 hours", 4 * 60 * 60_000L),
    TimerPreset("8 hours", 8 * 60 * 60_000L),
    TimerPreset("1 day", 24 * 60 * 60_000L),
    TimerPreset("2 days", 2 * 24 * 60 * 60_000L),
    TimerPreset("1 week", 7 * 24 * 60 * 60_000L),
    TimerPreset("Forever", null)
)

data class IntervalPreset(val label: String, val ms: Long) // Perhaps edit this later to enter a specific number and make a dropdown for units (seconds, hours, days)
val intervalPresets = listOf(
    IntervalPreset("5 seconds", 5_000L),
    IntervalPreset("10 seconds", 10_000L),
    IntervalPreset("30 seconds", 30_000L),
    IntervalPreset("1 minute", 60_000L),
    IntervalPreset("2 minutes", 2 * 60_000L),
    IntervalPreset("5 minutes", 5 * 60_000L),
    IntervalPreset("10 minutes", 10 * 60_000L),
    IntervalPreset("15 minutes", 15 * 60_000L),
    IntervalPreset("30 minutes", 30 * 60_000L),
    IntervalPreset("1 hour", 60 * 60_000L),
    IntervalPreset("2 hours", 2 * 60 * 60_000L),
    IntervalPreset("4 hours", 4 * 60 * 60_000L),
    IntervalPreset("8 hours", 8 * 60 * 60_000L),
    IntervalPreset("1 day", 24 * 60 * 60_000L)
)

//Sets up UI for a single row/rule
@Composable
fun RuleRow(rule: Rule, appLabel: String, conversationLabel: String?, icon: ImageBitmap?, onToggle: (Boolean) -> Unit, onDelete: () -> Unit, onEdit: () -> Unit) {
    OutlinedCard(
        onClick = onEdit,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        colors = CardDefaults.outlinedCardColors(containerColor = Color(0xFF1B2E4D)),
        border = BorderStroke(1.5.dp, Color(0xFF041229))
    ) {
        Row (
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Image(
                    bitmap = icon,
                    contentDescription = null,
                    modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp))
                )
            } else {
                Spacer(Modifier.size(40.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = rule.action.name, style = MaterialTheme.typography.titleMedium)
                Text(text = appLabel)
                if (rule.channelId != null) {Text(text = rule.channelId)}
                if (rule.conversationId != null) {Text(text = conversationLabel ?: "Unnamed chat")}
                if (rule.senderName != null) {Text(text = rule.senderName)}
                if (rule.intervalMs != null) {Text(text = "Every ${formatDuration(rule.intervalMs)} (${rule.overflowMode})")}
                if (rule.action == Action.MUTE || rule.action == Action.ALLOW) {
                    val now = System.currentTimeMillis()
                    val label = when {
                        isExpired(rule, now) -> "${actionName(rule.action, true)} expired"
                        rule.expiresAt != null -> "${actionName(rule.action, true)} until ${formatTime(rule.expiresAt)}"
                        else -> "Forever"
                    }
                    Text(text = label)
                }
            }
            Column(modifier = Modifier.weight(0.5f), horizontalAlignment = Alignment.CenterHorizontally) {
                Switch(checked = rule.enabled && !isExpired(rule, System.currentTimeMillis()), onCheckedChange = onToggle)
                Spacer(Modifier.size(15.dp))
                Button(
                    onClick = onDelete,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {Text("Delete")}
            }
        }
    }

}

//Sets up UI for the list of rules (main screen)
@Composable
fun RuleListScreen(rDao: RuleDao, seenDao: SeenSourceDao, modifier: Modifier = Modifier) {
    //remember(rDao) makes Compose keep the same Flow object across redraws (without it, observeAll() would be called every time and create a new Flow)
    val flow = remember(rDao) {rDao.observeAll()}
    val rules by flow.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()

    var showDialog by remember { mutableStateOf(false) }
    var ruleToDelete by remember { mutableStateOf<Rule?>(null) }
    var ruleToEdit by remember { mutableStateOf<Rule?>(null) }

    val context = LocalContext.current
    val labels = remember { getInstalledApps(context).associate { it.packageName to it.label } }

    //Map for labels
    val labelFlow = remember(seenDao) { seenDao.observeAllConversationLabels() }
    val labelRows by labelFlow.collectAsState(initial = emptyList())
    val conversationLabels = remember(labelRows) {
        labelRows.mapNotNull { row ->
            row.conversationLabel?.let { label -> row.conversationId to label}
        }.toMap()
    }

    //Loads app icons
    val icons by produceState(initialValue = emptyMap<String, ImageBitmap>(), rules) {
        value = withContext(Dispatchers.Default) {
            rules.map { it.packageName }.distinct()
                .mapNotNull { pkg -> loadAppIcon(context, pkg)?.let { pkg to it } }
                .toMap()
        }
    }

    Column(modifier = modifier) {
        //Set up banners for permissions
        SetupBanners()

        //Add Rule button
        Button(onClick = {showDialog = true}, modifier = Modifier.padding(16.dp)) { Text("Add Rule") }
        if (rules.isEmpty()) {
            Text(
                text = "No rules yet. Tap 'Add Rule' to get started!",
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                textAlign = TextAlign.Center
            )
        }
        LazyColumn(modifier = Modifier.weight(1f)) {
            //key = {it.id} is telling UI list which row is which using the id
            items(rules, key = {it.id}) { rule ->
                RuleRow(
                    rule = rule,
                    appLabel = labels[rule.packageName] ?: rule.packageName,
                    conversationLabel = rule.conversationId?.let { conversationLabels[it] },
                    icon = icons[rule.packageName],
                    //These set the RuleRow parameter functions
                    //They launch a coroutine that call DAO functions to update the DAO and therefore the database (DAO read/writes can't run on main thread)
                    onDelete = { ruleToDelete = rule },
                    onToggle = {checked -> scope.launch {
                        if (checked && rule.durationMs != null) {
                            rDao.update(rule.copy(enabled = true, expiresAt = System.currentTimeMillis() + rule.durationMs))
                        } else {
                            rDao.update(rule.copy(enabled = checked))}} //Rule is immutable, so it makes a copy with a different enabled value. scopeKey stays the same.
                        },
                    onEdit = { ruleToEdit = rule }
                )
            }
        }

        if (showDialog || ruleToEdit != null) {
            val editing = ruleToEdit
            RuleDialog(
                existing = editing,
                appLabel = editing?.let { labels[it.packageName] ?: it.packageName },
                conversationLabel = editing?.conversationId?.let { conversationLabels[it] },
                seenDao = AppDatabase.get(context).seenSourceDao(),
                onSave = {rule ->
                    try {
                        if (ruleToEdit != null) rDao.update(rule) else rDao.insert(rule)
                        null
                    } catch (e: SQLiteConstraintException) {
                        "A rule for that source already exists."
                    }
                },
                onDismiss = {showDialog = false; ruleToEdit = null}
            )
        }

        ruleToDelete?.let { rule ->
            AlertDialog(
                onDismissRequest = { ruleToDelete = null },
                title = { Text("Delete Rule?") },
                text = { Text("Delete the ${rule.action.name.lowercase()} rule for ${labels[rule.packageName] ?: rule.packageName}? This can't be undone.") },
                confirmButton = {
                    Button(
                        onClick = {
                            scope.launch {rDao.delete(rule)}
                            ruleToDelete = null
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        )
                    ) { Text("Delete") }
                },
                dismissButton = {
                    Button(onClick = { ruleToDelete = null }) { Text("Cancel") }
                }
            )
        }
    }

}

//Window for adding a rule that pops up
@Composable
fun RuleDialog(existing: Rule?, appLabel: String?, conversationLabel: String?, seenDao: SeenSourceDao, onSave: suspend (Rule) -> String?, onDismiss: () -> Unit) { //existing=null means new rule, else editing an old rules

    //Starting slider positions based on if rule is being edited or not
    val intervalStart = existing?.intervalMs
        ?.let { ms -> intervalPresets.indexOfFirst { it.ms == ms } }
        ?.coerceAtLeast(0)?.toFloat() ?: 3f //1 minute default start
    val timerStart = existing
        ?.takeIf { it.action == Action.MUTE || it.action == Action.ALLOW }
        ?.let { rule -> timerPresets.indexOfFirst { it.durationMs == rule.durationMs } }
        ?.coerceAtLeast(0)?.toFloat() ?: 2f //1 hour default start

    var packageName by remember { mutableStateOf(existing?.packageName ?: "") }
    var senderName by remember { mutableStateOf(existing?.senderName ?: "") }
    var conversationId by remember { mutableStateOf(existing?.conversationId ?: "") }
    var channelId by remember { mutableStateOf("") }
    var action by remember { mutableStateOf(existing?.action ?: Action.MUTE) }
    var intervalIndex by remember { mutableFloatStateOf(intervalStart) }
    var overflowMode by remember { mutableStateOf(existing?.overflowMode ?: OverflowMode.SUMMARIZE) }
    var timerIndex by remember { mutableFloatStateOf(timerStart) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    val conversationFlow = remember(packageName) { seenDao.observeConversations(packageName) }
    val conversations by conversationFlow.collectAsState(initial = emptyList())

    val activeConversation = conversationId.takeIf { it.isNotEmpty() }
    val senderFlow = remember(packageName, activeConversation) { seenDao.observeSenders(packageName, activeConversation) }
    val senders by senderFlow.collectAsState(initial = emptyList())

    val hasTimer = action == Action.MUTE || action == Action.ALLOW

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add Rule" else "Edit Rule") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                val context = LocalContext.current
                val apps = remember { getInstalledApps(context) }

                if (existing == null) {
                    AppPicker(
                        apps = apps,
                        selectedPackage = packageName,
                        onSelect = { packageName = it.packageName; conversationId = ""; senderName = ""; error = null }
                    )

                    if (packageName.isNotBlank()) {
                        val conversationText = conversations
                            .find { it.conversationId == conversationId }
                            ?.let { it.conversationLabel ?: it.conversationId }
                            ?: "Any"

                        OptionPicker(
                            label = "Conversation/Group Chat",
                            options = conversations,
                            selectedText = conversationText,
                            optionText = { it.conversationLabel ?: it.conversationId },
                            onSelect = { conversationId = it?.conversationId ?: ""; senderName = ""; error = null}
                        )

                        OptionPicker(
                            label = "Sender",
                            options = senders,
                            selectedText = senderName.ifEmpty { "Any" },
                            optionText = { it },
                            onSelect = { senderName = it ?: ""; error = null}
                        )

                        if (conversations.isEmpty() && senders.isEmpty()) {
                            Text("Nothing seen from this app yet. Once it sends a notification, its chats and senders will show up here.")
                        }
                    }
                } else {
                    Text("App: $appLabel")
                    if (conversationLabel != null) Text("Conversation: $conversationLabel")
                    if (existing.senderName != null) Text("Sender: ${existing.senderName}")
                }


                Text("Action", style = MaterialTheme.typography.titleMedium)
                Action.entries.forEach { a ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = action == a, onClick = {action = a})
                        Text(a.name)
                    }
                }

                if (action == Action.THROTTLE) {
                    Text("Allow one notification every:", style = MaterialTheme.typography.titleMedium)
                    PresetSlider(intervalPresets.map { it.label }, intervalIndex) { intervalIndex = it }

                    OverflowMode.entries.forEach { m ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = overflowMode == m, onClick = { overflowMode = m })
                            Text(m.name)
                        }
                    }
                } else if (hasTimer) {
                    Text("${if (action == Action.MUTE) "Mute" else if (action == Action.ALLOW) "Allow" else ""} for:", style = MaterialTheme.typography.titleMedium)
                    PresetSlider(timerPresets.map { it.label }, timerIndex) { timerIndex = it }
                }

                if (error != null) {
                    Text(text = error!!, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = { //Button functionality for saving a rule
            Button(onClick = {
                val rule = try {
                    require(packageName.isNotBlank()) { "Package name is required" }

                    val intervalMs: Long? = if (action == Action.THROTTLE) intervalPresets[intervalIndex.roundToInt()].ms else null

                    val expiresAt: Long? = if (hasTimer) {
                        timerPresets[timerIndex.roundToInt()].durationMs?.let { System.currentTimeMillis() + it }
                    } else null

                    Rule(
                        id = existing?.id ?: 0,
                        action = action,
                        packageName = packageName.trim(),
                        channelId = existing?.channelId,
                        conversationId = conversationId.trim().takeIf { it.isNotEmpty() },
                        senderName = senderName.trim().takeIf { it.isNotEmpty() },
                        intervalMs = intervalMs,
                        expiresAt = expiresAt,
                        overflowMode = if (action == Action.THROTTLE) overflowMode else null,
                        durationMs = if (hasTimer) timerPresets[timerIndex.roundToInt()].durationMs else null,
                        enabled = existing?.enabled ?: true
                    )
                } catch (e: IllegalArgumentException) {
                    error = e.message
                    null
                }

                if (rule != null) {
                    scope.launch {
                        val problem = onSave(rule)
                        if (problem == null) onDismiss() else error = problem
                    }
                }
            }) { Text("Save") }
        },
        dismissButton = {Button(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun PresetSlider(labels: List<String>, index: Float, onIndexChange: (Float) -> Unit) {
    Slider(
        value = index,
        onValueChange = onIndexChange,
        valueRange = 0f..(labels.size - 1).toFloat(),
        steps = labels.size - 2
    )
    Text(labels[index.roundToInt()])
}

fun formatDuration(ms: Long): String {
    val totalSeconds = ms / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return listOfNotNull(
        if (hours > 0) "$hours hr" else null,
        if (minutes > 0) "$minutes min" else null,
        if (seconds > 0) "$seconds sec" else null
    ).joinToString(" ")
}

//Dropdown for picking the app for rules
@OptIn(ExperimentalMaterial3Api::class) //Acknowledges to the compiler that these APIs are marked as experimental
@Composable
fun AppPicker(
    apps: List<InstalledApp>,
    selectedPackage: String,
    onSelect: (InstalledApp) -> Unit
) {
    var expanded by remember { mutableStateOf(false) } //Dropdown open/closed state
    var query by remember { mutableStateOf("") } // Search

    val selectedLabel = apps.find { it.packageName == selectedPackage }?.label ?: ""
    val filtered = apps.filter { it.label.contains(query, ignoreCase = true) } //Filtered based on search query

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it }
    ) {
        OutlinedTextField(
            value = if (expanded) query else selectedLabel,
            onValueChange = { query = it; expanded = true },
            label = { Text("App") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) }, //trailingIcon is the little arrow
            singleLine = true,
            modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable)
        )

        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false; query = "" }
        ) {
            filtered.forEach { app ->
                DropdownMenuItem(
                    text = { Text(app.label) },
                    onClick = {
                        onSelect(app)
                        expanded = false
                        query = ""
                    }
                )
            }
        }
    }
}

//Dropdown for picking conversation and sender
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> OptionPicker(
    label: String,
    options: List<T>,
    selectedText: String,
    optionText: (T) -> String,
    onSelect: (T?) -> Unit //null means "Any"
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = selectedText,
            onValueChange = {},
            readOnly = true, //User only picks, doesn't type
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(text = { Text("Any") }, onClick = { onSelect(null); expanded = false})
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionText(option)) },
                    onClick = { onSelect(option); expanded = false }
                )
            }
        }
    }
}

//Helper for displaying text based on rule action
fun actionName(action: Action, capitalized: Boolean, pastTense: Boolean = false): String {
    val text = when {
        action == Action.MUTE && capitalized -> "Mute"
        action == Action.MUTE && !capitalized -> "mute"
        action == Action.ALLOW && capitalized -> "Allow"
        action == Action.ALLOW && !capitalized -> "allow"
        else -> "Rule"
    }
    return text
}