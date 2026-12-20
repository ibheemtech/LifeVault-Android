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
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.launch

private val planLeadOptions = listOf(0 to "At event time only",10 to "10 minutes before",60 to "1 hour before",1440 to "1 day before",2880 to "2 days before",10080 to "1 week before")

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun CalendarScreen(onBack:()->Unit){
 val context=LocalContext.current;val scope= rememberCoroutineScope()
 var plans by remember{mutableStateOf<List<VaultReminder>>(emptyList())}
 var title by remember{mutableStateOf("")};var details by remember{mutableStateOf("")}
 var editing by remember{mutableStateOf<String?>(null)}
 var dueAt by remember{mutableLongStateOf(System.currentTimeMillis()+3600000)}
 var lead by remember{mutableIntStateOf(0)}
 var showEditor by remember{mutableStateOf(false)};var showDate by remember{mutableStateOf(false)};var showTime by remember{mutableStateOf(false)}
 var leadMenu by remember{mutableStateOf(false)}
 var status by remember{mutableStateOf("Your plans are encrypted on this device.")}
 val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){}
 fun refresh(){scope.launch{runCatching{EncryptedReminderStore.list(context)}.onSuccess{plans=it;it.filter{p->p.dueAt>System.currentTimeMillis()}.forEach{p->LifeVaultReminderScheduler.schedule(context,p)}}.onFailure{status=it.message?:"Could not load plans."}}}
 LaunchedEffect(Unit){if(Build.VERSION.SDK_INT>=33)permission.launch(Manifest.permission.POST_NOTIFICATIONS);refresh()}
 val dateFmt=remember{SimpleDateFormat("EEE, dd MMM yyyy",Locale.getDefault())}
 val timeFmt=remember{SimpleDateFormat("h:mm a",Locale.getDefault())}
 val todayStart=Calendar.getInstance().apply{set(Calendar.HOUR_OF_DAY,0);set(Calendar.MINUTE,0);set(Calendar.SECOND,0);set(Calendar.MILLISECOND,0)}.timeInMillis
 val tomorrowStart=todayStart+86400000L
 val today=plans.filter{it.dueAt in todayStart until tomorrowStart}.sortedBy{it.dueAt}
 val tomorrow=plans.filter{it.dueAt in tomorrowStart until tomorrowStart+86400000L}.sortedBy{it.dueAt}
 val later=plans.filter{it.dueAt>=tomorrowStart+86400000L}.sortedBy{it.dueAt}
 val past=plans.filter{it.dueAt<todayStart}.sortedByDescending{it.dueAt}
 Column(Modifier.fillMaxSize().background(Color(0xFF090D18)).padding(18.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
  Row(verticalAlignment=Alignment.CenterVertically){
   IconButton(onClick=onBack){Icon(Icons.Rounded.ArrowBack,"Back",tint=Color.White)}
   Column(Modifier.weight(1f)){Text("My Plans",color=Color.White,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold);Text("Today, tomorrow and your upcoming schedule",color=Color(0xFFA6B2C8),style=MaterialTheme.typography.labelSmall)}
   IconButton(onClick={editing=null;title="";details="";dueAt=System.currentTimeMillis()+3600000;lead=0;showEditor=true}){Icon(Icons.Rounded.Add,"Add plan",tint=Color(0xFFB9C7FF))}
  }
  Card(shape=RoundedCornerShape(20.dp),colors=CardDefaults.cardColors(containerColor=Color(0xFF151D2E))){
   Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
    Text(SimpleDateFormat("EEEE, dd MMMM yyyy",Locale.getDefault()).format(Date()),color=Color.White,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
    Text("${today.size} today • ${tomorrow.size} tomorrow • ${later.size} upcoming",color=Color(0xFFA6B2C8))
   }
  }
  LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(9.dp)){
   item{PlanSectionTitle("Today",today.size)}
   if(today.isEmpty())item{PlanEmpty("Nothing planned for today.")} else items(today,key={it.id}){PlanCard(it,dateFmt,timeFmt,{item->editing=item.id;title=item.title;details=item.details;dueAt=item.dueAt;lead=item.remindBeforeMinutes;showEditor=true},{item->scope.launch{LifeVaultReminderScheduler.cancel(context,item.id);runCatching{EncryptedReminderStore.delete(context,item.id)}.onSuccess{status="Plan deleted.";refresh()}.onFailure{status=it.message?:"Delete failed."}}})}
   item{PlanSectionTitle("Tomorrow",tomorrow.size)}
   if(tomorrow.isEmpty())item{PlanEmpty("Nothing planned for tomorrow.")} else items(tomorrow,key={it.id}){PlanCard(it,dateFmt,timeFmt,{item->editing=item.id;title=item.title;details=item.details;dueAt=item.dueAt;lead=item.remindBeforeMinutes;showEditor=true},{item->scope.launch{LifeVaultReminderScheduler.cancel(context,item.id);runCatching{EncryptedReminderStore.delete(context,item.id)}.onSuccess{status="Plan deleted.";refresh()}.onFailure{status=it.message?:"Delete failed."}}})}
   item{PlanSectionTitle("Upcoming plans",later.size)}
   if(later.isEmpty())item{PlanEmpty("Your future plans will appear here.")} else items(later,key={it.id}){PlanCard(it,dateFmt,timeFmt,{item->editing=item.id;title=item.title;details=item.details;dueAt=item.dueAt;lead=item.remindBeforeMinutes;showEditor=true},{item->scope.launch{LifeVaultReminderScheduler.cancel(context,item.id);runCatching{EncryptedReminderStore.delete(context,item.id)}.onSuccess{status="Plan deleted.";refresh()}.onFailure{status=it.message?:"Delete failed."}}})}
   if(past.isNotEmpty()){item{PlanSectionTitle("Past plans",past.size)};items(past,key={it.id}){PlanCard(it,dateFmt,timeFmt,{item->editing=item.id;title=item.title;details=item.details;dueAt=item.dueAt;lead=item.remindBeforeMinutes;showEditor=true},{item->scope.launch{runCatching{EncryptedReminderStore.delete(context,item.id)}.onSuccess{refresh()}}})}}
  }
  Text(status,color=Color(0xFF8996AE),style=MaterialTheme.typography.labelSmall)
  Text("Plans are stored encrypted. Notifications depend on Android notification permission and battery settings.",color=Color(0xFF8996AE),style=MaterialTheme.typography.labelSmall)
 }
 if(showEditor)AlertDialog(
  onDismissRequest={showEditor=false},
  title={Text(if(editing==null)"Add a plan" else "Edit plan")},
  text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
   OutlinedTextField(value=title,onValueChange={title=it.take(80)},label={Text("Plan or event title")},singleLine=true)
   OutlinedTextField(value=details,onValueChange={details=it.take(1000)},label={Text("Details (optional)")},minLines=2)
   OutlinedButton(onClick={showDate=true},modifier=Modifier.fillMaxWidth()){Icon(Icons.Rounded.CalendarMonth,null);Spacer(Modifier.width(8.dp));Text(dateFmt.format(Date(dueAt)))}
   OutlinedButton(onClick={showTime=true},modifier=Modifier.fillMaxWidth()){Icon(Icons.Rounded.Schedule,null);Spacer(Modifier.width(8.dp));Text(timeFmt.format(Date(dueAt)))}
   Box{
    OutlinedButton(onClick={leadMenu=true},modifier=Modifier.fillMaxWidth()){Icon(Icons.Rounded.NotificationsActive,null);Spacer(Modifier.width(8.dp));Text("Remind: ${planLeadOptions.first{it.first==lead}.second}")}
    DropdownMenu(expanded=leadMenu,onDismissRequest={leadMenu=false}){planLeadOptions.forEach{(minutes,label)->DropdownMenuItem(text={Text(label)},onClick={lead=minutes;leadMenu=false})}}
   }
   Text("You can create as many plans and events as you need throughout the month.",color=Color(0xFFA6B2C8),style=MaterialTheme.typography.bodySmall)
  }},
  confirmButton={TextButton(onClick={scope.launch{
   runCatching{
    require(title.isNotBlank()){"Enter a plan title."};require(dueAt>System.currentTimeMillis()){"Choose a future date and time."}
    val item=VaultReminder(editing?:UUID.randomUUID().toString(),title.trim(),details.trim(),dueAt,lead)
    EncryptedReminderStore.upsert(context,item);if(editing!=null)LifeVaultReminderScheduler.cancel(context,editing!!)
    LifeVaultReminderScheduler.schedule(context,item)
   }.onSuccess{showEditor=false;status=if(lead>0)"Plan saved with an advance notification." else "Plan saved.";refresh()}.onFailure{status=it.message?:"Could not save plan."}
  }}){Text("Save plan")}},
  dismissButton={TextButton(onClick={showEditor=false}){Text("Cancel")}}
 )
 if(showDate){
  val state=rememberDatePickerState(initialSelectedDateMillis=dueAt)
  DatePickerDialog(onDismissRequest={showDate=false},confirmButton={TextButton(onClick={state.selectedDateMillis?.let{selected->val picked=Calendar.getInstance().apply{timeInMillis=selected};val updated=Calendar.getInstance().apply{timeInMillis=dueAt;set(Calendar.YEAR,picked.get(Calendar.YEAR));set(Calendar.MONTH,picked.get(Calendar.MONTH));set(Calendar.DAY_OF_MONTH,picked.get(Calendar.DAY_OF_MONTH))};dueAt=updated.timeInMillis};showDate=false}){Text("Set date")}},dismissButton={TextButton(onClick={showDate=false}){Text("Cancel")}}){DatePicker(state=state)}
 }
 if(showTime){
  val cal=Calendar.getInstance().apply{timeInMillis=dueAt};val state=rememberTimePickerState(initialHour=cal.get(Calendar.HOUR_OF_DAY),initialMinute=cal.get(Calendar.MINUTE))
  AlertDialog(onDismissRequest={showTime=false},title={Text("Choose time")},text={TimePicker(state=state)},confirmButton={TextButton(onClick={val c=Calendar.getInstance().apply{timeInMillis=dueAt;set(Calendar.HOUR_OF_DAY,state.hour);set(Calendar.MINUTE,state.minute);set(Calendar.SECOND,0);set(Calendar.MILLISECOND,0)};dueAt=c.timeInMillis;showTime=false}){Text("Set time")}},dismissButton={TextButton(onClick={showTime=false}){Text("Cancel")}})
 }
}

@Composable private fun PlanSectionTitle(title:String,count:Int){Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text(title,color=Color.White,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f));Text(count.toString(),color=Color(0xFF9EAEFF),style=MaterialTheme.typography.labelMedium)}}
@Composable private fun PlanEmpty(message:String){Text(message,color=Color(0xFF8996AE),style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(start=4.dp,bottom=6.dp))}
@Composable private fun PlanCard(item:VaultReminder,dateFmt:SimpleDateFormat,timeFmt:SimpleDateFormat,onEdit:(VaultReminder)->Unit,onDelete:(VaultReminder)->Unit){
 Card(shape=RoundedCornerShape(16.dp),colors=CardDefaults.cardColors(containerColor=Color(0xFF151D2E))){
  Row(Modifier.fillMaxWidth().clickable{onEdit(item)}.padding(13.dp),verticalAlignment=Alignment.CenterVertically){
   Icon(Icons.Rounded.EventNote,null,tint=Color(0xFF9EAEFF));Spacer(Modifier.width(10.dp))
   Column(Modifier.weight(1f)){
    Text(item.title,color=Color.White,fontWeight=FontWeight.SemiBold)
    Text(dateFmt.format(Date(item.dueAt))+" • "+timeFmt.format(Date(item.dueAt)),color=Color(0xFFA6B2C8),style=MaterialTheme.typography.labelSmall)
    if(item.details.isNotBlank())Text(item.details,color=Color(0xFFA6B2C8),style=MaterialTheme.typography.bodySmall,maxLines=2)
    if(item.remindBeforeMinutes>0)Text("Advance alert: ${planLeadOptions.firstOrNull{it.first==item.remindBeforeMinutes}?.second?: "Custom"}",color=Color(0xFF9EAEFF),style=MaterialTheme.typography.labelSmall)
   }
   IconButton(onClick={onDelete(item)}){Icon(Icons.Rounded.DeleteOutline,"Delete plan",tint=Color(0xFFFF9B9B))}
  }
 }
}