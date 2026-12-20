package com.lifevault
import android.Manifest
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun CalendarScreen(onBack:()->Unit){
 val context=LocalContext.current;val scope=rememberCoroutineScope()
 var reminders by remember{mutableStateOf<List<VaultReminder>>(emptyList())}
 var title by remember{mutableStateOf("")};var details by remember{mutableStateOf("")}
 var editing by remember{mutableStateOf<String?>(null)};var dueAt by remember{mutableLongStateOf(System.currentTimeMillis()+3600000)}
 var showEditor by remember{mutableStateOf(false)};var showDate by remember{mutableStateOf(false)};var showTime by remember{mutableStateOf(false)}
 var status by remember{mutableStateOf("Your calendar reminders are encrypted on this device.")}
 val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){}
 fun refresh(){scope.launch{runCatching{EncryptedReminderStore.list(context)}.onSuccess{reminders=it;it.filter{r->r.dueAt>System.currentTimeMillis()}.forEach{r->LifeVaultReminderScheduler.schedule(context,r)}}.onFailure{status=it.message?:"Could not load reminders."}}}
 LaunchedEffect(Unit){if(Build.VERSION.SDK_INT>=33)permission.launch(Manifest.permission.POST_NOTIFICATIONS);refresh()}
 val dateFmt=remember{SimpleDateFormat("EEE, dd MMM yyyy",Locale.getDefault())}
 val timeFmt=remember{SimpleDateFormat("h:mm a",Locale.getDefault())}
 Column(Modifier.fillMaxSize().background(Color(0xFF090D18)).padding(18.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
  Row(verticalAlignment=Alignment.CenterVertically){
   IconButton(onClick=onBack){Icon(Icons.Rounded.ArrowBack,"Back",tint=Color.White)}
   Column(Modifier.weight(1f)){Text("Calendar & Reminders",color=Color.White,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold);Text("Plan dates and receive alerts",color=Color(0xFFA6B2C8),style=MaterialTheme.typography.labelSmall)}
   IconButton(onClick={editing=null;title="";details="";dueAt=System.currentTimeMillis()+3600000;showEditor=true}){Icon(Icons.Rounded.Add,"Add reminder",tint=Color(0xFFB9C7FF))}
  }
  Card(shape=RoundedCornerShape(20.dp),colors=CardDefaults.cardColors(containerColor=Color(0xFF151D2E))){
   Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
    Text(SimpleDateFormat("EEEE, dd MMMM yyyy",Locale.getDefault()).format(Date()),color=Color.White,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
    Text(reminders.count{it.dueAt>=System.currentTimeMillis()} .toString()+" upcoming reminders",color=Color(0xFFA6B2C8))
   }
  }
  Text("Your schedule",color=Color.White,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
  if(reminders.isEmpty())Text("Nothing scheduled yet. Tap + to add an event or reminder.",color=Color(0xFFA6B2C8))
  else LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)){
   items(reminders.sortedBy{it.dueAt},key={it.id}){item->
    Card(shape=RoundedCornerShape(16.dp),colors=CardDefaults.cardColors(containerColor=Color(0xFF151D2E))){
     Row(Modifier.fillMaxWidth().clickable{editing=item.id;title=item.title;details=item.details;dueAt=item.dueAt;showEditor=true}.padding(13.dp),verticalAlignment=Alignment.CenterVertically){
      Icon(Icons.Rounded.EventNote,null,tint=Color(0xFF9EAEFF))
      Spacer(Modifier.width(10.dp))
      Column(Modifier.weight(1f)){
       Text(item.title,color=Color.White,fontWeight=FontWeight.SemiBold)
       Text(dateFmt.format(Date(item.dueAt))+" • "+timeFmt.format(Date(item.dueAt)),color=Color(0xFFA6B2C8),style=MaterialTheme.typography.labelSmall)
       if(item.details.isNotBlank())Text(item.details,color=Color(0xFFA6B2C8),style=MaterialTheme.typography.bodySmall,maxLines=2)
      }
      IconButton(onClick={scope.launch{LifeVaultReminderScheduler.cancel(context,item.id);runCatching{EncryptedReminderStore.delete(context,item.id)}.onSuccess{refresh();status="Reminder deleted."}.onFailure{status=it.message?:"Delete failed."}}}){Icon(Icons.Rounded.DeleteOutline,"Delete reminder",tint=Color(0xFFFF9B9B))}
     }
    }
   }
  }
  Text(status,color=Color(0xFF8996AE),style=MaterialTheme.typography.labelSmall)
  Text("Reminder details are encrypted at rest. Alerts use Android's inexact alarm scheduling and may be delayed by battery restrictions. Reboot restoration and cloud sync are not enabled yet.",color=Color(0xFF8996AE),style=MaterialTheme.typography.labelSmall)
 }
 if(showEditor)AlertDialog(
  onDismissRequest={showEditor=false},
  title={Text(if(editing==null)"New event or reminder" else "Edit reminder")},
  text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
   OutlinedTextField(value=title,onValueChange={title=it.take(80)},label={Text("Title")},singleLine=true)
   OutlinedTextField(value=details,onValueChange={details=it.take(1000)},label={Text("Details (optional)")},minLines=2)
   OutlinedButton(onClick={showDate=true},modifier=Modifier.fillMaxWidth()){Icon(Icons.Rounded.CalendarMonth,null);Spacer(Modifier.width(8.dp));Text(dateFmt.format(Date(dueAt)))}
   OutlinedButton(onClick={showTime=true},modifier=Modifier.fillMaxWidth()){Icon(Icons.Rounded.Schedule,null);Spacer(Modifier.width(8.dp));Text(timeFmt.format(Date(dueAt)))}
  }},
  confirmButton={TextButton(onClick={scope.launch{
   runCatching{
    require(title.isNotBlank()){"Enter a title."};require(dueAt>System.currentTimeMillis()){"Choose a future date and time."}
    val item=VaultReminder(editing?:UUID.randomUUID().toString(),title.trim(),details.trim(),dueAt)
    EncryptedReminderStore.upsert(context,item);if(editing!=null)LifeVaultReminderScheduler.cancel(context,editing!!)
    LifeVaultReminderScheduler.schedule(context,item)
   }.onSuccess{showEditor=false;status="Reminder saved and scheduled.";refresh()}.onFailure{status=it.message?:"Could not save reminder."}
  }}){Text("Save")}},
  dismissButton={TextButton(onClick={showEditor=false}){Text("Cancel")}}
 )
 if(showDate){
  val state=rememberDatePickerState(initialSelectedDateMillis=dueAt)
  DatePickerDialog(
   onDismissRequest = { showDate = false },
   confirmButton = {
    TextButton(onClick = {
     state.selectedDateMillis?.let { selected ->
      val picked = java.util.Calendar.getInstance().apply { timeInMillis = selected }
      val updated = java.util.Calendar.getInstance().apply {
       timeInMillis = dueAt
       set(java.util.Calendar.YEAR, picked.get(java.util.Calendar.YEAR))
       set(java.util.Calendar.MONTH, picked.get(java.util.Calendar.MONTH))
       set(java.util.Calendar.DAY_OF_MONTH, picked.get(java.util.Calendar.DAY_OF_MONTH))
      }
      dueAt = updated.timeInMillis
     }
     showDate = false
    }) { Text("Set date") }
   },
   dismissButton = { TextButton(onClick = { showDate = false }) { Text("Cancel") } }
  ) { DatePicker(state = state) }
 }
 if(showTime){
  val cal=java.util.Calendar.getInstance().apply{timeInMillis=dueAt};val state=rememberTimePickerState(initialHour=cal.get(java.util.Calendar.HOUR_OF_DAY),initialMinute=cal.get(java.util.Calendar.MINUTE))
  AlertDialog(onDismissRequest={showTime=false},title={Text("Choose time")},text={TimePicker(state=state)},confirmButton={TextButton(onClick={val c=java.util.Calendar.getInstance().apply{timeInMillis=dueAt;set(java.util.Calendar.HOUR_OF_DAY,state.hour);set(java.util.Calendar.MINUTE,state.minute);set(java.util.Calendar.SECOND,0);set(java.util.Calendar.MILLISECOND,0)};dueAt=c.timeInMillis;showTime=false}){Text("Set time")}},dismissButton={TextButton(onClick={showTime=false}){Text("Cancel")}})
 }
}
