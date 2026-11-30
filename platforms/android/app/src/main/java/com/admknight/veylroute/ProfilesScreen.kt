package com.admknight.veylroute

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

private fun readPortable(context: Context, uri: Uri): String {
    val stream = requireNotNull(context.contentResolver.openInputStream(uri))
    return stream.use { input ->
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        while (true) {
            val n = input.read(buffer); if (n < 0) break
            check(out.size() + n <= SettingsCodec.MAX_BYTES) { "Settings file is too large." }
            out.write(buffer,0,n)
        }
        val data=out.toByteArray(); val text=data.toString(Charsets.UTF_8)
        check(text.toByteArray(Charsets.UTF_8).contentEquals(data))
        text
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun ProfilesScreen(active: Boolean, dirty: Boolean, onApplied: () -> Unit) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var names by remember { mutableStateOf(ProfileStore.names(context)) }
    var name by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<Pair<String,ConnectionPreferences>?>(null) }
    var delete by remember { mutableStateOf<String?>(null) }
    var exportData by remember { mutableStateOf<String?>(null) }
    val canEdit = !active && !dirty && !busy
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val data = exportData; exportData = null
        if(uri == null || data == null) { busy=false; return@rememberLauncherForActivityResult }
        scope.launch {
            try { withContext(Dispatchers.IO) { requireNotNull(context.contentResolver.openOutputStream(uri,"wt")).use { it.write(data.toByteArray(Charsets.UTF_8)) } }; notice="Settings exported without private bridge lines." }
            catch(_: Exception) { notice="Could not export settings." }
            finally { busy=false }
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri==null) { busy=false; return@rememberLauncherForActivityResult }
        scope.launch {
            try {
                val snapshot=withContext(Dispatchers.IO) { SettingsCodec.decode(readPortable(context,uri),BridgeStore.load(context).lines,context.packageName) }
                pending="Imported settings" to snapshot
            } catch(_:Exception) { notice="Import rejected. The file may be invalid or may require private bridges already saved on this device. No settings changed." }
            finally { busy=false }
        }
    }
    Text("Save separate connection profiles with encrypted private bridge details. Portable exports intentionally omit private bridge lines; they can reveal selected app names and website/DNS settings.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    if(active || dirty) Text(if(active) "Disconnect before changing profiles." else "Save pending connection changes first.",color=MaterialTheme.colorScheme.error)
    OutlinedTextField(value=name,onValueChange={name=it.take(40)},enabled=canEdit,label={Text("New profile name")},singleLine=true,modifier=Modifier.fillMaxWidth())
    Button(enabled=canEdit && name.isNotBlank(),onClick={
        busy=true
        scope.launch {
            try { withContext(Dispatchers.IO) { ProfileStore.save(context,name,ConnectionSettings.read(context)) }; names=ProfileStore.names(context); name=""; notice="Profile saved." }
            catch(_:Exception) { notice="Profile not saved. Check the name and saved connection configuration." }
            finally { busy=false }
        }
    },modifier=Modifier.fillMaxWidth()) { Text("Save current connection as profile") }
    names.forEach { n ->
        ElevatedCard(Modifier.fillMaxWidth().padding(vertical=4.dp)) {
            Column(Modifier.padding(12.dp)) {
                Text(n,style=MaterialTheme.typography.titleMedium)
                FlowRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End,verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    TextButton(enabled=canEdit,onClick={
                        busy=true
                        scope.launch { try { pending=n to withContext(Dispatchers.IO) { ProfileStore.load(context,n) } }
                        catch(_:Exception) { notice="Cannot decrypt or validate this profile." } finally { busy=false } }
                    }) { Text("Apply") }
                    TextButton(enabled=canEdit,onClick={delete=n}) { Text("Delete") }
                }
            }
        }
    }
    HorizontalDivider(Modifier.padding(vertical=16.dp))
    OutlinedButton(enabled=canEdit,onClick={
        busy=true
        scope.launch {
            try { exportData=withContext(Dispatchers.IO) { SettingsCodec.encode(ConnectionSettings.read(context)) }; create.launch("VeylRoute-settings.vrsettings") }
            catch(_:Exception) { exportData=null;busy=false;notice="Cannot export invalid saved settings." }
        }
    },modifier=Modifier.fillMaxWidth()) { Text("Export settings (without private bridges)") }
    OutlinedButton(enabled=canEdit,onClick={busy=true; try { open.launch(arrayOf("*/*")) } catch(_:Exception) {busy=false;notice="Document picker unavailable."}},modifier=Modifier.fillMaxWidth()) { Text("Import settings") }
    if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if(notice.isNotEmpty()) Text(notice,color=MaterialTheme.colorScheme.onSurfaceVariant)
    pending?.let { (title,snapshot) ->
        AlertDialog(onDismissRequest={pending=null},title={Text("Apply $title?")},text={DialogBody(snapshot.summary()+"\n\nThis replaces saved connection preferences. Private bridge lines are stored only in the encrypted local store.")},confirmButton={
            TextButton(enabled=!active && !busy,onClick={
                try { ConnectionSettings.apply(context,snapshot);pending=null;notice="Applied.";onApplied() }
                catch(_:Exception) { pending=null;notice="Apply failed. Verify saved settings, apps, bridges and routing policy before connecting." }
            }) { Text("Apply") }
        },dismissButton={TextButton(onClick={pending=null}){Text("Cancel")}})
    }
    delete?.let { n ->
        AlertDialog(onDismissRequest={delete=null},title={Text("Delete profile?")},text={DialogBody(n)},confirmButton={TextButton(enabled=!active,onClick={
            try { ProfileStore.remove(context,n);names=ProfileStore.names(context);notice="Profile deleted." } catch(_:Exception) {notice="Could not delete profile."};delete=null
        }){Text("Delete")}},dismissButton={TextButton(onClick={delete=null}){Text("Cancel")}})
    }
}
