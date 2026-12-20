package com.lifevault

import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Brush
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
    fun refresh(){ scope.launch { entries=runCatching { EncryptedPasswordStore.list(context) }.getOrDefault(emptyList()) } }
    LaunchedEffect(Unit){refresh()}
    val visible=entries.filter { it.title.contains(query,true)||it.username.contains(query,true)||it.website.contains(query,true) }

    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF080D1B), Color(0xFF111D35), Color(0xFF080D1B)))).padding(18.dp),verticalArrangement=Arrangement.spacedBy(13.dp)){
        Row(verticalAlignment=Alignment.CenterVertically){
            IconButton(onClick=onBack){Icon(Icons.Rounded.ArrowBack,"Back",tint=Color.White)}
            Column(Modifier.weight(1f)){Text("Password Manager",color=Color.White,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold);Text("${entries.size} saved logins",color=Color(0xFFA6B2C8),style=MaterialTheme.typography.labelSmall)}
            FilledTonalIconButton(onClick={editing=null;title="";username="";password="";website="";note="";reveal=false;dialog=true}){Icon(Icons.Rounded.Add,"Add login")}
        }
        Card(shape=RoundedCornerShape(18.dp),colors=CardDefaults.cardColors(containerColor=Color(0xFF182744))){Row(Modifier.fillMaxWidth().padding(14.dp),verticalAlignment=Alignment.CenterVertically){Icon(Icons.Rounded.Shield,null,tint=Color(0xFF9EAEFF),modifier=Modifier.size(28.dp));Spacer(Modifier.width(11.dp));Column{Text("Private credentials",color=Color.White,fontWeight=FontWeight.SemiBold);Text("Encrypted on this device. Never exposed in plain text.",color=Color(0xFFA6B2C8),style=MaterialTheme.typography.labelSmall)}}}\n        OutlinedTextField(value=query,onValueChange={query=it},modifier=Modifier.fillMaxWidth(),singleLine=true,placeholder={Text("Search saved logins")},leadingIcon={Icon(Icons.Rounded.Search,null)},shape=RoundedCornerShape(16.dp))
        if(visible.isEmpty()) Text(if(entries.isEmpty()) "No saved logins yet. Tap + to add one." else "No matching logins.",color=Color(0xFFA6B2C8))
        else LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(9.dp)){
            items(visible,key={it.id}){ item ->
                Card(shape=RoundedCornerShape(22.dp),colors=CardDefaults.cardColors(containerColor=Color(0xFF17233A))){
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
        Text(status,color=Color(0xFFA6B2C8),style=MaterialTheme.typography.labelSmall)
        Text("Passwords are encrypted using the device-bound Android Keystore key. Clipboard contents may be visible to other apps; cloud sync and recovery are not enabled.",color=Color(0xFF8996AE),style=MaterialTheme.typography.labelSmall)
    }
    if(dialog) AlertDialog(
        onDismissRequest={dialog=false},
        title={Text(if(editing==null)"Add secure login" else "Edit secure login")},
        text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
            OutlinedTextField(title,{title=it.take(100)},label={Text("Account name")},leadingIcon={Icon(Icons.Rounded.AccountCircle,null)},singleLine=true,shape=RoundedCornerShape(14.dp))
            OutlinedTextField(username,{username=it.take(200)},label={Text("Username or email")},leadingIcon={Icon(Icons.Rounded.Person,null)},singleLine=true,shape=RoundedCornerShape(14.dp))
            OutlinedTextField(password,{password=it.take(2048)},label={Text("Password")},leadingIcon={Icon(Icons.Rounded.Lock,null)},singleLine=true,visualTransformation=if(reveal)VisualTransformation.None else PasswordVisualTransformation(),trailingIcon={IconButton(onClick={reveal=!reveal}){Icon(if(reveal)Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,"Show or hide password")}},shape=RoundedCornerShape(14.dp))
            OutlinedTextField(website,{website=it.take(200)},label={Text("Website (optional)")},leadingIcon={Icon(Icons.Rounded.Language,null)},singleLine=true,shape=RoundedCornerShape(14.dp))
            OutlinedTextField(note,{note=it.take(2000)},label={Text("Note (optional)")},minLines=2,maxLines=3)
        }},
        confirmButton={TextButton(enabled=!busy&&title.isNotBlank()&&password.isNotEmpty(),onClick={scope.launch{busy=true;runCatching{EncryptedPasswordStore.save(context,editing?.id,title,username,password,website,note)}.onSuccess{status="Login securely saved.";dialog=false;refresh()}.onFailure{status=it.message?:"Could not save login."};busy=false}}){Text(if(busy)"Saving…" else "Save")}},
        dismissButton={TextButton(onClick={dialog=false}){Text("Cancel")}}
    )
}
