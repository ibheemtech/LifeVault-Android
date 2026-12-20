package com.lifevault
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.lifevault.security.EncryptedFileStore
import com.lifevault.security.VaultFileInfo
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private tailrec fun Context.findActivity():Activity?=when(this){is Activity->this;is ContextWrapper->baseContext.findActivity();else->null}

@Composable fun DocumentScannerScreen(onBack:()->Unit){
 val context=LocalContext.current;val scope=rememberCoroutineScope()
 var scans by remember{mutableStateOf<List<VaultFileInfo>>(emptyList())}
 var status by remember{mutableStateOf("Scanned documents are imported into your encrypted Files vault.")}
 var busy by remember{mutableStateOf(false)}
 val scannerOptions=remember{GmsDocumentScannerOptions.Builder()
  .setGalleryImportAllowed(true)
  .setPageLimit(10)
  .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_PDF or GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
  .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
  .build()}
 val scanLauncher=rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()){result->
  if(result.resultCode==Activity.RESULT_OK){
   val scanned=GmsDocumentScanningResult.fromActivityResultIntent(result.data)
   val pdfUri=scanned?.pdf?.uri
   val imageUris=scanned?.pages?.mapNotNull{it.imageUri}.orEmpty()
   scope.launch{
    busy=true
    runCatching{
     if(pdfUri!=null) EncryptedFileStore.importFile(context,pdfUri,"root")
     else{
      require(imageUris.isNotEmpty()){"The scanner did not return any pages."}
      imageUris.forEachIndexed{index,uri->
       val copy=FileNameProvider.create(context,"Scanned_page_${System.currentTimeMillis()}_${index+1}.jpg")
       EncryptedFileStore.importFile(context,uri,"root")
      }
      null
     }
    }.onSuccess{status=if(it!=null)"Scanned PDF encrypted and saved in Files." else "Scanned pages encrypted and saved in Files.";refreshScanner(context,{scans=it})}
     .onFailure{status=it.message?:"Could not save scanned document."}
    busy=false
   }
  }else status="Scan cancelled."
 }
 fun startScan(){
  val activity=context.findActivity()
  if(activity==null){status="Could not open the document scanner from this screen.";return}
  busy=true;status="Opening document scanner…"
  GmsDocumentScanning.getClient(scannerOptions).getStartScanIntent(activity)
   .addOnSuccessListener{sender->scanLauncher.launch(IntentSenderRequest.Builder(sender).build());busy=false}
   .addOnFailureListener{error->busy=false;status="Scanner unavailable: ${error.localizedMessage?: "Google Play services may need updating."}"}
 }
 LaunchedEffect(Unit){refreshScanner(context,{scans=it})}
 Column(Modifier.fillMaxSize().background(Color(0xFF090D18)).padding(18.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
  Row(verticalAlignment=Alignment.CenterVertically){
   IconButton(onClick=onBack){Icon(Icons.Rounded.ArrowBack,"Back",tint=Color.White)}
   Column(Modifier.weight(1f)){Text("Document Scanner",color=Color.White,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold);Text("Scan paper into your private vault",color=Color(0xFFA6B2C8),style=MaterialTheme.typography.labelSmall)}
  }
  Card(shape=RoundedCornerShape(20.dp),colors=CardDefaults.cardColors(containerColor=Color(0xFF151D2E))){
   Column(Modifier.fillMaxWidth().padding(17.dp),verticalArrangement=Arrangement.spacedBy(9.dp)){
    Icon(Icons.Rounded.DocumentScanner,null,tint=Color(0xFF9EAEFF),modifier=Modifier.size(34.dp))
    Text("Multi-page document capture",color=Color.White,fontWeight=FontWeight.SemiBold)
    Text("Use the document scanner to detect page edges, capture multiple pages and create a PDF. The finished document is encrypted before being saved in Files.",color=Color(0xFFA6B2C8),style=MaterialTheme.typography.bodySmall)
    Button(onClick={startScan()},enabled=!busy,modifier=Modifier.fillMaxWidth()){
     Icon(Icons.Rounded.DocumentScanner,null);Spacer(Modifier.width(8.dp));Text(if(busy)"Please wait…" else "Scan a document")
    }
   }
  }
  Text("Recent scans",color=Color.White,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
  if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
  if(scans.isEmpty())Text("Your scanned documents will appear in the encrypted Files vault.",color=Color(0xFFA6B2C8))
  else LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)){
   items(scans,key={it.id}){file->
    Card(shape=RoundedCornerShape(14.dp),colors=CardDefaults.cardColors(containerColor=Color(0xFF151D2E))){
     Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically){
      Icon(Icons.Rounded.PictureAsPdf,null,tint=Color(0xFF9EAEFF))
      Spacer(Modifier.width(10.dp))
      Column(Modifier.weight(1f)){Text(file.name,color=Color.White,maxLines=1);Text("${file.size} bytes • encrypted",color=Color(0xFFA6B2C8),style=MaterialTheme.typography.labelSmall)}
     }
    }
   }
  }
  Text(status,color=Color(0xFF8996AE),style=MaterialTheme.typography.labelSmall)
  Text("The scanner is provided by Google Play services. PDF files larger than the current 25 MB vault import limit cannot be saved in this version.",color=Color(0xFF8996AE),style=MaterialTheme.typography.labelSmall)
 }
}
private suspend fun refreshScanner(context:Context,onResult:(List<VaultFileInfo>)->Unit){
 runCatching{EncryptedFileStore.listFiles(context,"root")}.onSuccess{files->onResult(files.filter{it.name.startsWith("scan",true)||it.name.startsWith("document",true)||it.name.startsWith("Scanned",true)}.take(12))}
}
private object FileNameProvider{
 fun create(context:Context,name:String)=java.io.File(context.cacheDir,name)
}
