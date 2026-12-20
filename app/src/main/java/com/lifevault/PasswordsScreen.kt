package com.lifevault

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.autofill.AutofillManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
fun PasswordsScreen(onBack: () -> Unit) {
    val context=LocalContext.current
    val clipboard=LocalClipboardManager.current
    val scope=rememberCoroutineScope()
    var entries by remember { mutableStateOf<List<VaultCredential>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var dialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<VaultCredential?>(null) }
    var title by remember { mutableStateOf("") }; var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }; var website by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }; var reveal by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Credentials are encrypted locally on this device.") }
    var busy by remember { mutableStateOf(false) }
    var autofillEnabled by remember { mutableStateOf(false) }
    fun refresh(){ scope.launch { entries=runCatching { EncryptedPasswordStore.list(context) }.getOrDefault(emptyList()) } }
    fun refreshAutofillStatus() {
        autofillEnabled = runCatching {
            context.getSystemService(AutofillManager::class.java)?.hasEnabledAutofillServices() == true
        }.getOrDefault(false)
    }
    LaunchedEffect(Unit){refresh();refreshAutofillStatus()}
    val lifecycleOwner = context as? LifecycleOwner
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshAutofillStatus()
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose { lifecycleOwner?.lifecycle?.removeObserver(observer) }
    }
    val visible=entries.filter { it.title.contains(query,true)||it.username.contains(query,true)||it.website.contains(query,true) }

    Column(Modifier.fillMaxSize().background(Color(0xFF090D18)).padding(18.dp),verticalArrangement=Arrangement.spacedBy(13.dp)){
        Row(verticalAlignment=Alignment.CenterVertically){
            IconButton(onClick=onBack){Icon(Icons.Rounded.ArrowBack,"Back",tint=Color.White)}
            Column(Modifier.weight(1f)){Text("Password Manager",color=Color.White,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold);Text("${entries.size} saved logins",color=Color(0xFFA6B2C8),style=MaterialTheme.typography.labelSmall)}
            FilledTonalIconButton(onClick={editing=null;title="";username="";password="";website="";note="";reveal=false;dialog=true}){Icon(Icons.Rounded.Add,"Add login")}
        }
        OutlinedTextField(value=query,onValueChange={query=it},modifier=Modifier.fillMaxWidth(),singleLine=true,placeholder={Text("Search saved logins")},leadingIcon={Icon(Icons.Rounded.Search,null)})
        if(visible.isEmpty()) Text(if(entries.isEmpty()) "No saved logins yet. Tap + to add one." else "No matching logins.",color=Color(0xFFA6B2C8))
        else LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(9.dp)){
            items(visible,key={it.id}){ item ->
                Card(shape=RoundedCornerShape(17.dp),colors=CardDefaults.cardColors(containerColor=Color(0xFF151D2E))){
                    Column(Modifier.fillMaxWidth().padding(14.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                        Row(verticalAlignment=Alignment.CenterVertically){
                            Column(Modifier.weight(1f).clickable{editing=item;title=item.title;username=item.username;password=item.password;website=item.website;note=item.note;reveal=false;dialog=true}){
                                Text(item.title,color=Color.White,fontWeight=FontWeight.SemiBold)
                                Text(item.username.ifBlank{"No username"},color=Color(0xFFA6B2C8),style=MaterialTheme.typography.bodySmall)
                                if(item.website.isNotBlank()) Text(item.website,color=Color(0xFF9EAEFF),style=MaterialTheme.typography.labelSmall)
                            }
                            IconButton(onClick={clipboard.setText(AnnotatedString(item.password));status="Password copied to the system clipboard."}){Icon(Icons.Rounded.ContentCopy,"Copy password",tint=Color(0xFFB9C7FF))}
                            IconButton(onClick = {
                                scope.launch {
                                    runCatching { EncryptedPasswordStore.delete(context, item.id) }
                                        .onSuccess { status = "Login deleted."; refresh() }
                                        .onFailure { status = it.message ?: "Delete failed." }
                                }
                            }) {
                                Icon(Icons.Rounded.DeleteOutline, "Delete", tint = Color(0xFFFF9B9B))
                            }
                        }
                        Text("••••••••••••",color=Color(0xFF8996AE),style=MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        Row(verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Autofill for Chrome and apps", color=Color.White, fontWeight=FontWeight.SemiBold)
                Text(if(autofillEnabled) "LifeVault is enabled as an Android autofill provider." else "LifeVault is not currently selected as your autofill provider.", color=if(autofillEnabled) Color(0xFF8FE0B0) else Color(0xFFFFC58A), style=MaterialTheme.typography.labelSmall)
            }
            TextButton(onClick={refreshAutofillStatus()}) { Text("Refresh") }
        }
        Button(onClick = {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE).setData(Uri.parse("package:" + context.packageName)))
            }.onFailure { status = "Open Android Settings > Passwords and accounts > Autofill service, then select LifeVault." }
        }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.AutoAwesome, null)
            Spacer(Modifier.width(8.dp))
            Text(if(autofillEnabled) "Autofill settings" else "Enable LifeVault Autofill")
        }
        Text("Once selected, LifeVault can offer saved usernames and passwords in Chrome websites and supported Android apps. Android displays the suggestion above the keyboard; tap a login to fill it. Compatible sign-in forms can also trigger Android's save-password prompt after login. Some apps and websites block or do not expose autofill fields, so no password manager can force autofill in every app.", color=Color(0xFFA6B2C8),style=MaterialTheme.typography.labelSmall)
        Text(status,color=Color(0xFFA6B2C8),style=MaterialTheme.typography.labelSmall)
        Text("Passwords are encrypted using the device-bound Android Keystore key. Clipboard contents may be visible to other apps; cloud sync and recovery are not enabled.",color=Color(0xFF8996AE),style=MaterialTheme.typography.labelSmall)
    }
    if(dialog) AlertDialog(
        onDismissRequest={dialog=false},
        title={Text(if(editing==null)"Add secure login" else "Edit secure login")},
        text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
            OutlinedTextField(title,{title=it.take(100)},label={Text("Account name")},singleLine=true)
            OutlinedTextField(username,{username=it.take(200)},label={Text("Username or email")},singleLine=true)
            OutlinedTextField(password,{password=it.take(2048)},label={Text("Password")},singleLine=true,visualTransformation=if(reveal)VisualTransformation.None else PasswordVisualTransformation(),trailingIcon={IconButton(onClick={reveal=!reveal}){Icon(if(reveal)Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,"Show or hide password")}})
            OutlinedTextField(website,{website=it.take(200)},label={Text("Website or app (optional)")},placeholder={Text("example.com or app://com.example.app")},singleLine=true)
            OutlinedTextField(note,{note=it.take(2000)},label={Text("Note (optional)")},minLines=2,maxLines=3)
        }},
        confirmButton={TextButton(enabled=!busy&&title.isNotBlank()&&password.isNotEmpty(),onClick={scope.launch{busy=true;runCatching{EncryptedPasswordStore.save(context,editing?.id,title,username,password,website,note)}.onSuccess{status="Login securely saved.";dialog=false;refresh()}.onFailure{status=it.message?:"Could not save login."};busy=false}}){Text(if(busy)"Saving…" else "Save")}},
        dismissButton={TextButton(onClick={dialog=false}){Text("Cancel")}}
    )
}
