package com.lifevault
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

@Composable fun PrivateCameraScreen(onBack:()->Unit){
 val context=LocalContext.current;val scope=rememberCoroutineScope()
 var captures by remember{mutableStateOf<List<PrivateCapture>>(emptyList())}
 var preview by remember{mutableStateOf<android.graphics.Bitmap?>(null)}
 var selected by remember{mutableStateOf<String?>(null)}
 var status by remember{mutableStateOf("Captured images are encrypted before they are written to storage.")}
 var busy by remember{mutableStateOf(false)}
 fun refresh(){scope.launch{runCatching{EncryptedCaptureStore.list(context)}.onSuccess{captures=it}.onFailure{status=it.message?:"Could not load private captures."}}}
 val camera=rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()){bitmap->
  if(bitmap!=null)scope.launch{
   busy=true
   runCatching{EncryptedCaptureStore.save(context,bitmap)}.onSuccess{status="Capture encrypted and saved privately.";refresh()}.onFailure{status=it.message?:"Could not save capture."}
   busy=false
  }
 }
 LaunchedEffect(Unit){refresh()}
 Column(Modifier.fillMaxSize().background(Color(0xFF090D18)).padding(18.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
  Row(verticalAlignment=Alignment.CenterVertically){
   IconButton(onClick=onBack){Icon(Icons.Rounded.ArrowBack,"Back",tint=Color.White)}
   Column(Modifier.weight(1f)){Text("Private Camera",color=Color.White,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold);Text("Capture directly into your encrypted vault",color=Color(0xFFA6B2C8),style=MaterialTheme.typography.labelSmall)}
  }
  Card(shape=RoundedCornerShape(20.dp),colors=CardDefaults.cardColors(containerColor=Color(0xFF151D2E))){
   Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(9.dp)){
    Icon(Icons.Rounded.EnhancedEncryption,null,tint=Color(0xFF9EAEFF))
    Text("Private capture storage",color=Color.White,fontWeight=FontWeight.SemiBold)
    Text("The system camera returns an image to LifeVault, which encrypts it in memory before saving. No unencrypted image file is intentionally created by LifeVault.",color=Color(0xFFA6B2C8),style=MaterialTheme.typography.bodySmall)
    Button(onClick={camera.launch(null)},enabled=!busy,modifier=Modifier.fillMaxWidth()){
     Icon(Icons.Rounded.PhotoCamera,null);Spacer(Modifier.width(8.dp));Text(if(busy)"Saving securely…" else "Take a photo")
    }
   }
  }
  Text("Private captures ("+captures.size+")",color=Color.White,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
  if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
  if(captures.isEmpty())Text("No private captures yet.",color=Color(0xFFA6B2C8))
  else LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)){
   items(captures,key={it.id}){item->
    Card(shape=RoundedCornerShape(14.dp),colors=CardDefaults.cardColors(containerColor=Color(0xFF151D2E))){
     Row(Modifier.fillMaxWidth().clickable{
      scope.launch{runCatching{EncryptedCaptureStore.open(context,item.id)}.onSuccess{preview=it;selected=item.id}.onFailure{status=it.message?:"Could not decrypt capture."}}
     }.padding(13.dp),verticalAlignment=Alignment.CenterVertically){
      Icon(Icons.Rounded.Image,null,tint=Color(0xFF9EAEFF))
      Spacer(Modifier.width(10.dp))
      Column(Modifier.weight(1f)){Text("Encrypted photo",color=Color.White,fontWeight=FontWeight.Medium);Text(SimpleDateFormat("dd MMM yyyy, h:mm a",Locale.getDefault()).format(Date(item.savedAt)),color=Color(0xFFA6B2C8),style=MaterialTheme.typography.labelSmall)}
      IconButton(onClick={scope.launch{runCatching{EncryptedCaptureStore.delete(context,item.id)}.onSuccess{status="Capture deleted.";refresh()}.onFailure{status=it.message?:"Delete failed."}}}){Icon(Icons.Rounded.DeleteOutline,"Delete capture",tint=Color(0xFFFF9B9B))}
     }
    }
   }
  }
  Text(status,color=Color(0xFF8996AE),style=MaterialTheme.typography.labelSmall)
  Text("The camera preview is provided by your device's camera app. Device backups, recovery and cloud sync are not enabled.",color=Color(0xFF8996AE),style=MaterialTheme.typography.labelSmall)
 }
 if(preview!=null)AlertDialog(onDismissRequest={preview=null;selected=null},title={Text("Decrypted private photo")},text={androidx.compose.foundation.Image(bitmap=preview!!.asImageBitmap(),contentDescription="Private capture",modifier=Modifier.fillMaxWidth().heightIn(max=420.dp))},confirmButton={TextButton(onClick={preview=null;selected=null}){Text("Close")}})
}
