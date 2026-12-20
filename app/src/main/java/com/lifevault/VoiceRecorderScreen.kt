package com.lifevault
import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable fun VoiceRecorderScreen(onBack:()->Unit){
 val context=LocalContext.current;val scope=rememberCoroutineScope()
 var recordings by remember{mutableStateOf<List<PrivateRecording>>(emptyList())}
 var recorder by remember{mutableStateOf<MediaRecorder?>(null)}
 var activeFile by remember{mutableStateOf<File?>(null)}
 var startedAt by remember{mutableLongStateOf(0L)}
 var recording by remember{mutableStateOf(false)}
 var playingId by remember{mutableStateOf<String?>(null)}
 var player by remember{mutableStateOf<MediaPlayer?>(null)}
 var playbackFile by remember{mutableStateOf<File?>(null)}
 var status by remember{mutableStateOf("Voice recordings are encrypted before permanent storage.")}
 var busy by remember{mutableStateOf(false)}
 val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){granted->
  if(granted)startRecording(context,{recorder=it},{activeFile=it},{startedAt=System.currentTimeMillis()},{recording=true},{status=it})
  else status="Microphone permission is required to record audio."
 }
 fun refresh(){scope.launch{runCatching{EncryptedRecordingStore.list(context)}.onSuccess{recordings=it}.onFailure{status=it.message?:"Could not load recordings."}}}
 fun stopPlayback(){
  runCatching{player?.stop()};runCatching{player?.release()};player=null;playingId=null
  playbackFile?.delete();playbackFile=null
 }
 LaunchedEffect(Unit){refresh()}
 DisposableEffect(Unit){onDispose{
  runCatching{recorder?.stop()};runCatching{recorder?.release()};activeFile?.delete()
  runCatching{player?.stop()};runCatching{player?.release()};playbackFile?.delete()
 }}
 Column(Modifier.fillMaxSize().background(Color(0xFF090D18)).padding(18.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
  Row(verticalAlignment=Alignment.CenterVertically){
   IconButton(onClick=onBack){Icon(Icons.Rounded.ArrowBack,"Back",tint=Color.White)}
   Column(Modifier.weight(1f)){Text("Voice Recorder",color=Color.White,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold);Text("Private encrypted audio notes",color=Color(0xFFA6B2C8),style=MaterialTheme.typography.labelSmall)}
  }
  Card(shape=RoundedCornerShape(22.dp),colors=CardDefaults.cardColors(containerColor=Color(0xFF151D2E))){
   Column(Modifier.fillMaxWidth().padding(18.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(10.dp)){
    Icon(if(recording)Icons.Rounded.FiberManualRecord else Icons.Rounded.Mic,null,tint=if(recording)Color(0xFFFF7777) else Color(0xFF9EAEFF),modifier=Modifier.size(42.dp))
    Text(if(recording)"Recording in progress" else "Ready to record",color=Color.White,fontWeight=FontWeight.SemiBold)
    Text(if(recording)formatDuration(System.currentTimeMillis()-startedAt) else "Tap below to start a new recording.",color=Color(0xFFA6B2C8))
    Button(enabled=!busy,onClick={
     if(!recording){
      if(ContextCompat.checkSelfPermission(context,Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED){
       startRecording(context,{recorder=it},{activeFile=it},{startedAt=System.currentTimeMillis()},{recording=true},{status=it})
      }else permission.launch(Manifest.permission.RECORD_AUDIO)
     }else{
      val current=recorder;val source=activeFile;val duration=System.currentTimeMillis()-startedAt
      recorder=null;recording=false;busy=true
      runCatching{current?.stop()};runCatching{current?.release()}
      scope.launch{
       if(source!=null)runCatching{EncryptedRecordingStore.save(context,source,duration)}
        .onSuccess{status="Recording encrypted and saved.";refresh()}
        .onFailure{status=it.message?:"Could not save recording."}
       source?.delete();activeFile=null;busy=false
      }
     }
    },colors=ButtonDefaults.buttonColors(containerColor=if(recording)Color(0xFF9B3434) else Color(0xFF354B91))){
     Icon(if(recording)Icons.Rounded.Stop else Icons.Rounded.FiberManualRecord,null);Spacer(Modifier.width(8.dp));Text(if(recording)"Stop and encrypt" else "Start recording")
    }
   }
  }
  Row(verticalAlignment=Alignment.CenterVertically){Text("Saved recordings",color=Color.White,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold);Spacer(Modifier.weight(1f));Text(recordings.size.toString(),color=Color(0xFFA6B2C8))}
  if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
  if(recordings.isEmpty())Text("No recordings yet.",color=Color(0xFFA6B2C8))
  else LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)){
   items(recordings,key={it.id}){item->
    Card(shape=RoundedCornerShape(15.dp),colors=CardDefaults.cardColors(containerColor=Color(0xFF151D2E))){
     Row(Modifier.fillMaxWidth().padding(11.dp),verticalAlignment=Alignment.CenterVertically){
      Icon(Icons.Rounded.GraphicEq,null,tint=Color(0xFF9EAEFF))
      Spacer(Modifier.width(10.dp))
      Column(Modifier.weight(1f)){
       Text("Voice recording",color=Color.White,fontWeight=FontWeight.Medium)
       Text(SimpleDateFormat("dd MMM yyyy, h:mm a",Locale.getDefault()).format(Date(item.createdAt))+" • "+formatDuration(item.durationMs),color=Color(0xFFA6B2C8),style=MaterialTheme.typography.labelSmall)
      }
      IconButton(onClick={
       if(playingId==item.id)stopPlayback() else scope.launch{
        stopPlayback();busy=true
        runCatching{
         val f=EncryptedRecordingStore.decryptToCache(context,item.id)
         withContext(Dispatchers.Main){playbackFile=f}
         val mp=MediaPlayer().apply{setDataSource(f.absolutePath);prepare();start();setOnCompletionListener{stopPlayback()}}
         player=mp;playingId=item.id
        }.onFailure{status=it.message?:"Could not play recording."}
        busy=false
       }
      }){Icon(if(playingId==item.id)Icons.Rounded.Stop else Icons.Rounded.PlayArrow,if(playingId==item.id)"Stop playback" else "Play",tint=Color(0xFFB9C7FF))}
      IconButton(onClick={scope.launch{if(playingId==item.id)stopPlayback();runCatching{EncryptedRecordingStore.delete(context,item.id)}.onSuccess{status="Recording deleted.";refresh()}.onFailure{status=it.message?:"Delete failed."}}}){Icon(Icons.Rounded.DeleteOutline,"Delete",tint=Color(0xFFFF9B9B))}
     }
    }
   }
  }
  Text(status,color=Color(0xFF8996AE),style=MaterialTheme.typography.labelSmall)
  Text("Audio is temporarily recorded in app-private storage, then encrypted before being kept in the vault. Playback uses a temporary decrypted cache file that is deleted when playback stops. Keep the app data safe: key recovery and cloud backup are not enabled.",color=Color(0xFF8996AE),style=MaterialTheme.typography.labelSmall)
 }
}
private fun startRecording(
 context:android.content.Context,
 onRecorder:(MediaRecorder)->Unit,
 onFile:(File)->Unit,
 onStarted:()->Unit,
 onRecording:()->Unit,
 onError:(String)->Unit
){
 try{
  val output=File(context.cacheDir,"recording_${System.currentTimeMillis()}.m4a")
  val r=if(Build.VERSION.SDK_INT>=31)MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
  r.setAudioSource(MediaRecorder.AudioSource.MIC)
  r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
  r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
  r.setAudioEncodingBitRate(128000)
  r.setAudioSamplingRate(44100)
  r.setOutputFile(output.absolutePath)
  r.prepare();r.start();onRecorder(r);onFile(output);onStarted();onRecording();onError("Recording started.")
 }catch(e:Exception){onError(e.message?:"Could not start recording.")}
}
private fun formatDuration(ms:Long):String{
 val total=(ms.coerceAtLeast(0)/1000).toInt();return "%02d:%02d".format(total/60,total%60)
}
