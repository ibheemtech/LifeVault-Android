package com.lifevault

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.FragmentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.core.content.ContextCompat
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun DiaryScreen(onBack:()->Unit, secretMode:Boolean=false){
    val context= LocalContext.current
    val scope= rememberCoroutineScope()
    var entries by remember{mutableStateOf<List<DiaryEntry>>(emptyList())}
    var editingId by remember{mutableStateOf<String?>(null)}
    var editorOpen by remember{mutableStateOf(false)}
    var title by remember{mutableStateOf("")}
    var body by remember{mutableStateOf("")}
    var photos by remember{mutableStateOf<List<ByteArray>>(emptyList())}
    var voice by remember{mutableStateOf<ByteArray?>(null)}
    var voicePlayer by remember{mutableStateOf<MediaPlayer?>(null)}
    var voicePlaybackFile by remember{mutableStateOf<File?>(null)}
    var voicePlaying by remember{mutableStateOf(false)}
    var recorder by remember{mutableStateOf<MediaRecorder?>(null)}
    var recordingFile by remember{mutableStateOf<File?>(null)}
    var recording by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    var status by remember{mutableStateOf("Your personal life story, kept private and encrypted.")}
    var activeSecret by remember { mutableStateOf(secretMode) }
    var showSecretGame by remember { mutableStateOf(false) }
    var puzzleIndex by remember { mutableIntStateOf(0) }
    var showSecretPin by remember { mutableStateOf(false) }
    var secretPin by remember { mutableStateOf("") }
    var secretPinConfirm by remember { mutableStateOf("") }
    var secretPinError by remember { mutableStateOf("") }
    var showSecretSecurity by remember { mutableStateOf(false) }
    var currentSecretPin by remember { mutableStateOf("") }
    var newSecretPin by remember { mutableStateOf("") }
    var confirmSecretPin by remember { mutableStateOf("") }
    var showRecoveryDialog by remember { mutableStateOf(false) }
    var recoveryInput by remember { mutableStateOf("") }
    var recoveryNewPin by remember { mutableStateOf("") }
    var recoveryConfirmPin by remember { mutableStateOf("") }
    var recoveryCodeDialog by remember { mutableStateOf(false) }
    var recoveryCodeDisplay by remember { mutableStateOf("") }
    val dateFormat=remember{SimpleDateFormat("EEEE, d MMMM yyyy • h:mm a",Locale.getDefault())}

    fun refresh(){scope.launch{runCatching{EncryptedDiaryStore.list(context,activeSecret)}.onSuccess{entries=it}.onFailure{status=it.message?:"Could not load diary."}}}
    BackHandler {
        when {
            editorOpen -> { editorOpen=false; editingId=null; refresh() }
            activeSecret -> { activeSecret=false; refresh() }
            else -> onBack()
        }
    }
    fun newEntry(){editingId=null;title="";body="";photos=emptyList();voice=null;editorOpen=true}
    fun openEntry(id:String){scope.launch{busy=true;runCatching{EncryptedDiaryStore.load(context,id,activeSecret)}.onSuccess{content->editingId=id;title=content.entry.title;body=content.entry.body;photos=content.photos;voice=content.voiceNote;editorOpen=true}.onFailure{status=it.message?:"Could not open entry."};busy=false}}
    val photoPicker=rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()){uris->
        if(uris.isNotEmpty())scope.launch{
            busy=true
            runCatching{
                val added=uris.map{uri->withContext(Dispatchers.IO){
                    val bytes=context.contentResolver.openInputStream(uri)?.use{input->
                        val out=ByteArrayOutputStream();val buffer=ByteArray(8192);var total=0
                        while(true){val n=input.read(buffer);if(n<0)break;total+=n;require(total<=5*1024*1024){"Each picture must be 5 MB or smaller."};out.write(buffer,0,n)}
                        out.toByteArray()
                    }?:error("Could not read selected picture.")
                    require(bytes.isNotEmpty());bytes
                }}
                require(photos.size+added.size<=8){"You can attach up to 8 pictures to one entry."}
                require((photos+added).sumOf{it.size.toLong()}+(voice?.size?:0).toLong()<=20L*1024*1024){"Keep all pictures and voice notes together under 20 MB per diary entry."}
                photos=photos+added
                status="${added.size} picture(s) added to this diary entry."
            }.onFailure{status=it.message?:"Could not add picture."}
            busy=false
        }
    }
    val microphone=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){granted->
        if(granted)beginDiaryRecording(context,{recorder=it},{recordingFile=it},{recording=true},{status=it})
        else status="Microphone permission is needed to record a diary voice note."
    }
    fun startVoice(){
        if(ContextCompat.checkSelfPermission(context,Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED)
            beginDiaryRecording(context,{recorder=it},{recordingFile=it},{recording=true},{status=it})
        else microphone.launch(Manifest.permission.RECORD_AUDIO)
    }
    fun stopVoice(){
        val active=recorder;val temp=recordingFile
        recorder=null;recording=false
        runCatching{active?.stop()}.onFailure{status="The recording was too short or could not be saved."}
        runCatching{active?.release()}
        if(temp!=null)scope.launch{
            runCatching{withContext(Dispatchers.IO){
                require(temp.exists() && temp.length() in 1..(10L*1024*1024)){"Voice notes must be 10 MB or smaller."}
                temp.readBytes()
            }}.mapCatching{bytes->
                require(photos.sumOf{photo->photo.size.toLong()}+bytes.size.toLong()<=20L*1024*1024){"Keep all pictures and voice notes together under 20 MB per diary entry."}
                bytes
            }.onSuccess{bytes->
                voice=bytes
                status="Voice note attached. It will be encrypted with this diary entry."
            }.onFailure{error->
                status=error.message?:"Could not attach voice note."
            }
            temp.delete();recordingFile=null
        }
    }
    LaunchedEffect(activeSecret){refresh()}
    DisposableEffect(Unit){onDispose{runCatching{recorder?.stop()};runCatching{recorder?.release()};recordingFile?.delete();runCatching{voicePlayer?.stop()};runCatching{voicePlayer?.release()};voicePlaybackFile?.delete()}}
    Column(Modifier.fillMaxSize().background(Color(0xFF090D18)).padding(18.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        Row(verticalAlignment=Alignment.CenterVertically){
            IconButton(onClick={if(activeSecret){activeSecret=false;editorOpen=false;refresh()}else onBack()}){Icon(Icons.Rounded.ArrowBack,"Back",tint=Color.White)}
            Column(Modifier.weight(1f)){Text(if(activeSecret)"Secret Diary" else "My Diary",color=Color.White,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold,modifier=Modifier.pointerInput(activeSecret){detectTapGestures(onLongPress={if(!activeSecret){puzzleIndex=0;showSecretGame=true}})});Text(if(activeSecret)"Private space • separately encrypted" else "Your life story, one day at a time",color=Color(0xFFA6B2C8),style=MaterialTheme.typography.labelSmall)}
            if(activeSecret) IconButton(onClick={showSecretSecurity=true}){Icon(Icons.Rounded.Security,"Secret Diary security",tint=Color(0xFFB9C7FF))}
            IconButton(onClick={newEntry()}){Icon(Icons.Rounded.EditNote,"New diary entry",tint=Color(0xFFB9C7FF))}
        }
        if(!editorOpen){
            Card(shape=RoundedCornerShape(22.dp),colors=CardDefaults.cardColors(containerColor=Color(0xFF151D2E))){
                Column(Modifier.fillMaxWidth().padding(17.dp),verticalArrangement=Arrangement.spacedBy(9.dp)){
                    Text(if(activeSecret)"Your private space" else "A place for your memories",color=Color.White,fontWeight=FontWeight.SemiBold,style=MaterialTheme.typography.titleMedium)
                    Text("Write what happened, add pictures, or record your own voice. You can come back and update an entry whenever you want.",color=Color(0xFFA6B2C8),style=MaterialTheme.typography.bodySmall)
                    Button(onClick={newEntry()},modifier=Modifier.fillMaxWidth()){Icon(Icons.Rounded.Add,null);Spacer(Modifier.width(7.dp));Text("Write today's story")}
                }
            }
            Text("Your entries",color=Color.White,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
            if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
            if(entries.isEmpty())Text("Your diary is waiting for its first story.",color=Color(0xFFA6B2C8))
            else LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(9.dp)){
                items(entries,key={it.id}){entry->
                    Card(onClick={openEntry(entry.id)},shape=RoundedCornerShape(17.dp),colors=CardDefaults.cardColors(containerColor=Color(0xFF151D2E))){
                        Column(Modifier.fillMaxWidth().padding(14.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                            Text(entry.title,color=Color.White,fontWeight=FontWeight.SemiBold,style=MaterialTheme.typography.titleMedium)
                            Text(dateFormat.format(Date(entry.updatedAt)),color=Color(0xFFA6B2C8),style=MaterialTheme.typography.labelSmall)
                            if(entry.body.isNotBlank())Text(entry.body,color=Color(0xFFD7DEED),maxLines=3,style=MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement=Arrangement.spacedBy(12.dp)){
                                if(entry.photoCount>0)LabelWithIcon(Icons.Rounded.Photo," ${entry.photoCount} photo(s)")
                                if(entry.hasVoiceNote)LabelWithIcon(Icons.Rounded.Mic," Voice note")
                            }
                        }
                    }
                }
            }
        }else{
            Row(verticalAlignment=Alignment.CenterVertically){
                TextButton(onClick={editorOpen=false;editingId=null;refresh()}){Text("Cancel")}
                Spacer(Modifier.weight(1f))
                Text("Diary entry",color=Color(0xFFA6B2C8),style=MaterialTheme.typography.labelMedium)
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)){
                OutlinedTextField(title,{title=it.take(120)},label={Text("Give this memory a title")},modifier=Modifier.fillMaxWidth(),singleLine=true)
                OutlinedTextField(body,{body=it},label={Text("Write your story…")},modifier=Modifier.fillMaxWidth().heightIn(min=180.dp),minLines=7)
                Card(shape=RoundedCornerShape(18.dp),colors=CardDefaults.cardColors(containerColor=Color(0xFF151D2E))){
                    Column(Modifier.fillMaxWidth().padding(14.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                        Text("Add to your story",color=Color.White,fontWeight=FontWeight.SemiBold)
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
                            OutlinedButton(onClick={photoPicker.launch("image/*")},enabled=!busy&&!recording){Icon(Icons.Rounded.AddPhotoAlternate,null);Spacer(Modifier.width(5.dp));Text("Pictures")}
                            Button(onClick={if(recording)stopVoice() else startVoice()},enabled=!busy){Icon(if(recording)Icons.Rounded.Stop else Icons.Rounded.Mic,null);Spacer(Modifier.width(5.dp));Text(if(recording)"Stop voice note" else "Record voice")}
                        }
                        if(recording)Text("Recording… tap Stop voice note when finished.",color=Color(0xFFFFA2A2))
                        if(photos.isNotEmpty()){
                            Text("${photos.size} picture(s) attached",color=Color(0xFFA6B2C8),style=MaterialTheme.typography.labelSmall)
                            Row(horizontalArrangement=Arrangement.spacedBy(7.dp)){
                                photos.take(4).forEachIndexed{index,bytes->
                                    val bitmap=remember(bytes){BitmapFactory.decodeByteArray(bytes,0,bytes.size)}
                                    if(bitmap!=null)Image(bitmap.asImageBitmap(),contentDescription="Diary picture ${index+1}",modifier=Modifier.size(66.dp))
                                }
                            }
                            TextButton(onClick={photos=emptyList()}){Text("Remove all pictures")}
                        }
                        if(voice!=null)Row(verticalAlignment=Alignment.CenterVertically){
                            Icon(Icons.Rounded.AudioFile,null,tint=Color(0xFF9EAEFF))
                            Text("Voice note (${voice!!.size/1024} KB)",color=Color(0xFFA6B2C8),modifier=Modifier.weight(1f))
                            IconButton(onClick={
                                if(voicePlaying){runCatching{voicePlayer?.stop()};runCatching{voicePlayer?.release()};voicePlayer=null;voicePlaybackFile?.delete();voicePlaybackFile=null;voicePlaying=false}
                                else scope.launch{
                                    runCatching{
                                        val temp=withContext(Dispatchers.IO){File(context.cacheDir,"diary_preview_${System.currentTimeMillis()}.m4a").apply{writeBytes(voice!!)}}
                                        voicePlaybackFile=temp
                                        val mp=MediaPlayer().apply{setDataSource(temp.absolutePath);prepare();start();setOnCompletionListener{runCatching{it.release()};voicePlayer=null;temp.delete();voicePlaybackFile=null;voicePlaying=false}}
                                        voicePlayer=mp;voicePlaying=true
                                    }.onFailure{status=it.message?:"Could not play voice note."}
                                }
                            }){Icon(if(voicePlaying)Icons.Rounded.Stop else Icons.Rounded.PlayArrow,if(voicePlaying)"Stop voice note" else "Play voice note",tint=Color(0xFFB9C7FF))}
                            TextButton(onClick={voice=null}){Text("Remove")}
                        }
                    }
                }
                Text("Entries and attachments are encrypted together before they are saved on this device.",color=Color(0xFF8996AE),style=MaterialTheme.typography.labelSmall)
            }
            Button(onClick={
                scope.launch{busy=true;runCatching{EncryptedDiaryStore.save(context,editingId,title,body,photos,voice,activeSecret)}
                    .onSuccess{status="Diary entry saved securely.";editorOpen=false;editingId=null;refresh()}
                    .onFailure{status=it.message?:"Could not save diary entry."};busy=false}
            },enabled=!busy&&!recording&&title.isNotBlank(),modifier=Modifier.fillMaxWidth()){
                Icon(Icons.Rounded.Lock,null);Spacer(Modifier.width(7.dp));Text(if(busy)"Saving…" else "Save diary entry")
            }
            if(editingId!=null)TextButton(onClick={
                val id=editingId!!
                scope.launch{runCatching{EncryptedDiaryStore.delete(context,id,activeSecret)}.onSuccess{editorOpen=false;editingId=null;refresh();status="Diary entry deleted."}.onFailure{status=it.message?:"Could not delete entry."}}
            }){Text("Delete this entry",color=Color(0xFFFF9B9B))}
        }
        Text(status,color=Color(0xFF8996AE),style=MaterialTheme.typography.labelSmall)
    }
    if (showSecretGame) {
        val puzzles = listOf(
            Triple("2, 4, 8, 16, ?", listOf("18", "24", "32", "30"), "32"),
            Triple("3, 6, 9, 12, ?", listOf("14", "15", "18", "21"), "15"),
            Triple("1, 4, 9, 16, ?", listOf("20", "24", "25", "36"), "25")
        )
        val puzzle = puzzles[puzzleIndex]
        AlertDialog(
            onDismissRequest = { showSecretGame = false },
            title = { Text("Quick number challenge") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Puzzle ${puzzleIndex + 1} of 3")
                Text(puzzle.first, style = MaterialTheme.typography.titleLarge)
                puzzle.second.forEach { option ->
                    OutlinedButton(onClick = {
                        if (option == puzzle.third) {
                            if (puzzleIndex == 2) { showSecretGame = false; showSecretPin = true; secretPin = ""; secretPinConfirm = ""; secretPinError = "" }
                            else puzzleIndex++
                        } else { puzzleIndex = 0; secretPinError = "Not quite. The challenge has restarted." }
                    }, modifier = Modifier.fillMaxWidth()) { Text(option) }
                }
                if (secretPinError.isNotBlank()) Text(secretPinError, color = MaterialTheme.colorScheme.error)
            } },
            confirmButton = { TextButton(onClick = { showSecretGame = false }) { Text("Close") } }
        )
    }
    if (showSecretSecurity) {
        AlertDialog(
            onDismissRequest = { showSecretSecurity=false; currentSecretPin=""; newSecretPin=""; confirmSecretPin="" },
            title = { Text("Secret Diary security") },
            text = { Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Text("Change your separate Secret Diary number. Your current number is required.")
                OutlinedTextField(value=currentSecretPin,onValueChange={if(it.length<=12&&it.all(Char::isDigit))currentSecretPin=it},label={Text("Current number")},singleLine=true)
                OutlinedTextField(value=newSecretPin,onValueChange={if(it.length<=12&&it.all(Char::isDigit))newSecretPin=it},label={Text("New number (6-12 digits)")},singleLine=true)
                OutlinedTextField(value=confirmSecretPin,onValueChange={if(it.length<=12&&it.all(Char::isDigit))confirmSecretPin=it},label={Text("Confirm new number")},singleLine=true)
                if(secretPinError.isNotBlank()) Text(secretPinError,color=MaterialTheme.colorScheme.error)
                if(!SecretDiarySecurityStore.hasRecoveryCode(context)) TextButton(onClick={
                    if(SecretDiarySecurityStore.verifyPin(context,currentSecretPin)) {
                        recoveryCodeDisplay=SecretDiarySecurityStore.createRecoveryCode(context); recoveryCodeDialog=true; secretPinError=""
                    } else secretPinError="Enter your correct current number first."
                }) { Text("Create a recovery code") }
            } },
            confirmButton = { TextButton(onClick={
                when {
                    !SecretDiarySecurityStore.verifyPin(context,currentSecretPin) -> secretPinError=if(SecretDiarySecurityStore.remainingLockoutSeconds(context)>0)"Too many attempts. Try again in ${SecretDiarySecurityStore.remainingLockoutSeconds(context)} seconds." else "Current number is incorrect."
                    newSecretPin.length !in 6..12 -> secretPinError="Use 6 to 12 digits."
                    newSecretPin!=confirmSecretPin -> secretPinError="The new numbers do not match."
                    else -> { SecretDiarySecurityStore.setPin(context,newSecretPin); showSecretSecurity=false; currentSecretPin=""; newSecretPin=""; confirmSecretPin=""; secretPinError=""; status="Secret Diary number updated." }
                }
            }) { Text("Update number") } },
            dismissButton = { TextButton(onClick={showSecretSecurity=false;currentSecretPin="";newSecretPin="";confirmSecretPin=""}) { Text("Cancel") } }
        )
    }

    if (showRecoveryDialog) {
        AlertDialog(
            onDismissRequest = { showRecoveryDialog=false; recoveryInput=""; recoveryNewPin=""; recoveryConfirmPin="" },
            title = { Text("Recover Secret Diary") },
            text = { Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Text("Enter the recovery code you saved, then choose a new 6–12 digit number.")
                OutlinedTextField(value=recoveryInput,onValueChange={if(it.length<=24)recoveryInput=it.uppercase()},label={Text("Recovery code")},singleLine=true)
                OutlinedTextField(value=recoveryNewPin,onValueChange={if(it.length<=12&&it.all(Char::isDigit))recoveryNewPin=it},label={Text("New Secret Diary number")},singleLine=true)
                OutlinedTextField(value=recoveryConfirmPin,onValueChange={if(it.length<=12&&it.all(Char::isDigit))recoveryConfirmPin=it},label={Text("Confirm new number")},singleLine=true)
                if(secretPinError.isNotBlank()) Text(secretPinError,color=MaterialTheme.colorScheme.error)
            } },
            confirmButton = { TextButton(onClick={
                when {
                    recoveryNewPin.length !in 6..12 -> secretPinError="Use 6 to 12 digits."
                    recoveryNewPin!=recoveryConfirmPin -> secretPinError="The new numbers do not match."
                    SecretDiarySecurityStore.recoverPin(context,recoveryInput,recoveryNewPin) -> {
                        showRecoveryDialog=false; activeSecret=true; showSecretPin=false; recoveryInput=""; recoveryNewPin=""; recoveryConfirmPin=""; secretPinError=""; refresh(); status="Secret Diary number recovered and updated."
                    }
                    else -> secretPinError=if(SecretDiarySecurityStore.remainingLockoutSeconds(context)>0)"Too many attempts. Try again in ${SecretDiarySecurityStore.remainingLockoutSeconds(context)} seconds." else "Recovery code is incorrect."
                }
            }) { Text("Recover and open") } },
            dismissButton = { TextButton(onClick={showRecoveryDialog=false;recoveryInput="";recoveryNewPin="";recoveryConfirmPin=""}) { Text("Cancel") } }
        )
    }
    if (recoveryCodeDialog) {
        AlertDialog(
            onDismissRequest = { },
            title = { Text("Save your recovery code") },
            text = { Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Text("Write this code down and keep it somewhere private. It is shown only once. Anyone with it can reset your Secret Diary number.")
                Text(recoveryCodeDisplay,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
                Text("This code works on this installation while the app's local encryption key remains available. It does not recover data if Android app data or the device encryption key is lost.")
            } },
            confirmButton = { TextButton(onClick={recoveryCodeDialog=false;recoveryCodeDisplay=""}) { Text("I have saved it") } }
        )
    }

    if (showSecretPin) {
        val configured = SecretDiarySecurityStore.isConfigured(context)
        AlertDialog(
            onDismissRequest = { showSecretPin = false; secretPin = ""; secretPinConfirm = "" },
            title = { Text(if(configured)"Unlock Secret Diary" else "Create Secret Diary number") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if(configured)"Enter your separate Secret Diary number." else "Create a separate 6–12 digit number. You can change it later in Secret Diary security settings.")
                OutlinedTextField(value=secretPin,onValueChange={if(it.length<=12&&it.all(Char::isDigit))secretPin=it},label={Text("Secret Diary number")},singleLine=true)
                if(!configured)OutlinedTextField(value=secretPinConfirm,onValueChange={if(it.length<=12&&it.all(Char::isDigit))secretPinConfirm=it},label={Text("Confirm number")},singleLine=true)
                if(secretPinError.isNotBlank())Text(secretPinError,color=MaterialTheme.colorScheme.error)
                if(configured) {
                    if (SecretDiarySecurityStore.hasRecoveryCode(context)) TextButton(onClick={showRecoveryDialog=true}) { Text("Forgot number? Use recovery code") }
                    val activity = context as? FragmentActivity
                    val biometricReady = activity != null &&
                        androidx.biometric.BiometricManager.from(activity).canAuthenticate(
                            androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
                        ) == androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS
                    if (biometricReady) {
                        OutlinedButton(onClick = {
                            val host = context as? FragmentActivity ?: return@OutlinedButton
                            val prompt = androidx.biometric.BiometricPrompt(
                                host, host.mainExecutor,
                                object : androidx.biometric.BiometricPrompt.AuthenticationCallback() {
                                    override fun onAuthenticationSucceeded(result: androidx.biometric.BiometricPrompt.AuthenticationResult) {
                                        activeSecret = true
                                        showSecretPin = false
                                        secretPin = ""
                                        secretPinError = ""
                                        refresh()
                                    }
                                }
                            )
                            prompt.authenticate(
                                androidx.biometric.BiometricPrompt.PromptInfo.Builder()
                                    .setTitle("Open Secret Diary")
                                    .setSubtitle("Verify with your device biometric")
                                    .setNegativeButtonText("Use Secret Diary number")
                                    .setAllowedAuthenticators(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK)
                                    .build()
                            )
                        }, modifier=Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.Fingerprint, null)
                            Spacer(Modifier.width(6.dp))
                            Text("Use fingerprint or device biometrics")
                        }
                    }
                }
            } },
            confirmButton = { TextButton(onClick = {
                if(configured) {
                    if(SecretDiarySecurityStore.verifyPin(context,secretPin)){activeSecret=true;showSecretPin=false;refresh();secretPin=""}
                    else secretPinError=if(SecretDiarySecurityStore.remainingLockoutSeconds(context)>0)"Too many attempts. Try again in ${SecretDiarySecurityStore.remainingLockoutSeconds(context)} seconds." else "Incorrect Secret Diary number."
                } else if(secretPin.length !in 6..12) secretPinError="Use 6 to 12 digits."
                else if(secretPin!=secretPinConfirm) secretPinError="The numbers do not match."
                else { SecretDiarySecurityStore.setPin(context,secretPin); recoveryCodeDisplay=SecretDiarySecurityStore.createRecoveryCode(context); recoveryCodeDialog=true; activeSecret=true;showSecretPin=false;refresh();secretPin="";secretPinConfirm="" }
            }) { Text(if(configured)"Unlock" else "Create and open") } },
            dismissButton = { TextButton(onClick={showSecretPin=false;secretPin="";secretPinConfirm=""}) { Text("Cancel") } }
        )
    }
}

@Composable private fun LabelWithIcon(icon:androidx.compose.ui.graphics.vector.ImageVector,label:String){
    Row(verticalAlignment=Alignment.CenterVertically){Icon(icon,null,tint=Color(0xFF9EAEFF),modifier=Modifier.size(15.dp));Text(label,color=Color(0xFFA6B2C8),style=MaterialTheme.typography.labelSmall)}
}

private fun beginDiaryRecording(
    context:android.content.Context,
    onRecorder:(MediaRecorder)->Unit,
    onFile:(File)->Unit,
    onRecording:()->Unit,
    onStatus:(String)->Unit
){
    try{
        val file=File(context.cacheDir,"diary_voice_${System.currentTimeMillis()}.m4a")
        val media=if(Build.VERSION.SDK_INT>=31)MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
        media.setAudioSource(MediaRecorder.AudioSource.MIC)
        media.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        media.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        media.setAudioEncodingBitRate(96000)
        media.setAudioSamplingRate(44100)
        media.setOutputFile(file.absolutePath)
        media.prepare();media.start();onRecorder(media);onFile(file);onRecording();onStatus("Recording voice note…")
    }catch(error:Exception){onStatus(error.message?:"Could not start voice recording.")}
}
