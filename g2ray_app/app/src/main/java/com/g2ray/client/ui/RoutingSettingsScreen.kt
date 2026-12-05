package com.g2ray.client.ui

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.g2ray.client.model.TunnelState
import com.g2ray.client.model.VpnStateRepository
import com.g2ray.client.vpn.RoutingPolicy
import com.g2ray.client.vpn.RoutingRule
import com.g2ray.client.vpn.RoutingRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class BypassApp(val packageName: String, val label: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RoutingSettingsScreen(vm: G2RayViewModel, onBack: () -> Unit) {
    val policy by vm.routingPolicy.collectAsStateWithLifecycle()
    val vpn by VpnStateRepository.state.collectAsStateWithLifecycle()
    val editable = vpn.tunnelState in setOf(TunnelState.Disabled, TunnelState.Disconnected, TunnelState.Error)
    val context = LocalContext.current
    var bypassIr by rememberSaveable { mutableStateOf(policy.bypassIranianDomains) }
    var domains by rememberSaveable { mutableStateOf(policy.bypassDomains.joinToString("\n")) }
    var excluded by rememberSaveable { mutableStateOf(ArrayList(policy.excludedPackages)) }
    var customRules by rememberSaveable(stateSaver = Saver<List<RoutingRule>, String>(
        save = { RoutingRules.format(it) },
        restore = { runCatching { RoutingRules.parse(it) }.getOrNull() }
    )) { mutableStateOf(policy.customRules) }
    var customRulesEnabled by rememberSaveable { mutableStateOf(policy.customRulesEnabled) }
    var editingRules by remember { mutableStateOf(false) }
    var search by rememberSaveable { mutableStateOf("") }
    var status by rememberSaveable { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    val apps by produceState<Result<List<BypassApp>>?>(null) {
        value = withContext(Dispatchers.IO) { runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .map { info -> BypassApp(info.activityInfo.packageName, info.loadLabel(context.packageManager).toString()) }
                .filter { it.packageName != context.packageName }.distinctBy { it.packageName }.sortedBy { it.label.lowercase() }
        } }
    }
    Scaffold(topBar = { TopAppBar(title = { Text("Bypass routing") }, navigationIcon = {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
    }) }, bottomBar = {
        Surface {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                if (status.isNotBlank()) Text(status)
                Button(onClick = {
                    val parsed = runCatching { RoutingPolicy.parseDomains(domains) }
                    if (parsed.isFailure) status = parsed.exceptionOrNull()?.message ?: "Invalid domains"
                    else {
                        saving = true
                        val draft = RoutingPolicy(bypassIr, parsed.getOrThrow(), excluded.toSet(), customRulesEnabled, customRules)
                        vm.saveRoutingPolicy(draft) { result ->
                            saving = false
                            status = if (result.isSuccess) "Saved for the next VPN connection." else result.exceptionOrNull()?.message ?: "Could not save routing."
                        }
                    }
                }, modifier = Modifier.fillMaxWidth(), enabled = editable && !saving) { Text(if (saving) "Saving..." else "Save routing") }
            }
        }
    }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text("Bypassed apps and domains use your real local IP and country. Keep every bypass off for a consistent VPN exit.", color = MaterialTheme.colorScheme.error)
                FeatureInfoButton(FeatureHelp.Bypass)
                if (!editable) Text("Disconnect VPN to change routing.")
                if (vpn.blockConnectionsWithoutVpn == true) Text("Android blocks non-VPN connections: excluded apps may have no Internet.")
                SettingSwitch("Bypass .ir domains", bypassIr, editable, FeatureHelp.Bypass) { bypassIr = it }
                OutlinedTextField(domains, { domains = it }, enabled = editable, label = { Text("Additional bypass domains") },
                    modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 5)
                Text("Custom rules", style = MaterialTheme.typography.titleMedium)
                SettingSwitch("Use custom rules", customRulesEnabled, editable && customRules.isNotEmpty(), FeatureHelp.Bypass) {
                    customRulesEnabled = it
                }
                OutlinedButton(onClick = { editingRules = true }, enabled = editable && !saving) {
                    Text(if (customRules.isEmpty()) "Import rules" else "Edit rules (${customRules.size})")
                }
                Text("Per-app bypass", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(search, { search = it }, label = { Text("Find an app") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                if (apps == null) CircularProgressIndicator()
                if (apps?.isFailure == true) Text("Could not load installed apps. Saved exclusions were not changed.")
            }
            val filtered = apps?.getOrNull().orEmpty().filter { search.isBlank() || it.label.contains(search, true) || it.packageName.contains(search, true) }
            items(filtered, key = { it.packageName }) { app ->
                val checked = app.packageName in excluded
                Row(Modifier.fillMaxWidth().clickable(enabled = editable) {
                    excluded = ArrayList(if (checked) excluded - app.packageName else excluded + app.packageName)
                }, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(app.label); Text(app.packageName, style = MaterialTheme.typography.bodySmall) }
                    Checkbox(checked, enabled = editable, modifier = Modifier.semantics {
                        contentDescription = "Bypass ${app.label} (${app.packageName})"
                    }, onCheckedChange = { selected ->
                        excluded = ArrayList(if (selected) excluded + app.packageName else excluded - app.packageName)
                    })
                }
            }
            if (apps?.isSuccess == true && filtered.isEmpty()) item { Text("No matching launchable apps.") }
        }
    }
    if (editingRules) {
        RoutingRuleEditor(customRules, onDismiss = { editingRules = false }) { next ->
            customRules = next
            if (next.isEmpty()) customRulesEnabled = false
            editingRules = false
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RoutingRuleEditor(
    rules: List<RoutingRule>,
    onDismiss: () -> Unit,
    onUse: (List<RoutingRule>) -> Unit
) {
    var json by remember { mutableStateOf(RoutingRules.format(rules)) }
    var preview by remember { mutableStateOf<List<RoutingRule>?>(null) }
    var expanded by remember { mutableStateOf(setOf<Int>()) }
    var error by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            modifier = Modifier.fillMaxSize().imePadding(),
            topBar = {
                TopAppBar(title = { Text("Routing rules") }, navigationIcon = {
                    IconButton(onClick = onDismiss) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Cancel") }
                })
            },
            bottomBar = {
                Surface {
                    Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val input = json
                                checking = true
                                error = null
                                scope.launch {
                                    val result = withContext(Dispatchers.Default) { runCatching { RoutingRules.parse(input) } }
                                    preview = result.getOrNull()
                                    expanded = emptySet()
                                    error = result.exceptionOrNull()?.message
                                    checking = false
                                }
                            },
                            modifier = Modifier.weight(1f),
                            enabled = !checking && json.isNotBlank()
                        ) { Text(if (checking) "Checking..." else "Preview") }
                        Button(
                            onClick = { preview?.let(onUse) },
                            modifier = Modifier.weight(1f),
                            enabled = preview != null && !checking
                        ) { Text("Use rules") }
                    }
                }
            }
        ) { padding ->
            LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    OutlinedTextField(
                        value = json,
                        onValueChange = { value ->
                            preview = null
                            if (value.length <= RoutingRules.MAX_TEXT_CHARS) {
                                json = value
                                error = null
                            } else error = "Routing rules are too large"
                        },
                        enabled = !checking,
                        label = { Text("Rules JSON") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3,
                        maxLines = 7
                    )
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
                preview?.let { entries ->
                    item { Text(if (entries.isEmpty()) "No custom rules" else "Rule preview", style = MaterialTheme.typography.titleMedium) }
                    items(entries.size) { index ->
                        val rule = entries[index]
                        val label = rule.remarks.ifBlank { "Rule ${index + 1}" }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).clickable {
                                expanded = if (index in expanded) expanded - index else expanded + index
                            }.padding(vertical = 6.dp)) {
                                Text("$label: ${rule.action.label}", style = MaterialTheme.typography.titleSmall)
                                Text(rule.matchSummary(), style = MaterialTheme.typography.bodySmall,
                                    maxLines = if (index in expanded) Int.MAX_VALUE else 2,
                                    overflow = TextOverflow.Ellipsis)
                            }
                            Checkbox(
                                checked = rule.enabled,
                                onCheckedChange = { checked ->
                                    preview = entries.mapIndexed { i, entry -> if (index == i) entry.copy(enabled = checked) else entry }
                                },
                                modifier = Modifier.semantics { contentDescription = "Enable $label" }
                            )
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}
