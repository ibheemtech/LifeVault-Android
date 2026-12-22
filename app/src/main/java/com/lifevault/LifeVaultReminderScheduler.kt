package com.lifevault
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.app.PendingIntent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

object LifeVaultReminderScheduler {
 private const val CHANNEL="lifevault_calendar_reminders"
 private fun stableId(id:String):Int = id.replace("-","").take(8).toLongOrNull(16)?.toInt() ?: id.hashCode()
 const val EXTRA_ID="reminder_id"
 const val EXTRA_TITLE="reminder_title"
 const val EXTRA_DETAILS="reminder_details"
 const val EXTRA_ADVANCE="reminder_advance"
 fun schedule(c:Context,item:VaultReminder){
  // Editing a plan must also remove its previous advance alert (including when
  // the new plan no longer has one).
  cancel(c,item.id)
  val now=System.currentTimeMillis()
  if(item.dueAt<=now)return
  val manager=c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
  scheduleOne(c,manager,item,item.dueAt,false,stableId(item.id))
  if(item.remindBeforeMinutes>0){
   val alertAt=item.dueAt-item.remindBeforeMinutes*60_000L
   if(alertAt>now)scheduleOne(c,manager,item,alertAt,true,stableId(item.id) xor 0x5A5A5A5A)
  }
 }
 private fun scheduleOne(c:Context,manager:AlarmManager,item:VaultReminder,at:Long,advance:Boolean,requestCode:Int){
  val intent=Intent(c,LifeVaultReminderReceiver::class.java).apply{
   putExtra(EXTRA_ID,item.id);putExtra(EXTRA_TITLE,item.title);putExtra(EXTRA_DETAILS,item.details);putExtra(EXTRA_ADVANCE,advance)
  }
  val pi=PendingIntent.getBroadcast(c,requestCode,intent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
  try{
   // Exact delivery when Android grants the app exact-alarm access.
   if(Build.VERSION.SDK_INT<Build.VERSION_CODES.S || manager.canScheduleExactAlarms()){
    manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,pi)
   }else{
    manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,pi)
   }
  }catch(_:SecurityException){
   // Permission can be revoked between the check and scheduling.
   runCatching{manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,pi)}
  }
 }
 fun cancel(c:Context,id:String){
  val manager=c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
  listOf(stableId(id),stableId(id) xor 0x5A5A5A5A).forEach{code->
   val pi=PendingIntent.getBroadcast(c,code,Intent(c,LifeVaultReminderReceiver::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
   manager.cancel(pi);pi.cancel()
  }
 }
 fun notify(c:Context,id:String,title:String,details:String,advance:Boolean=false){
  if(Build.VERSION.SDK_INT>=26){
   val channel=NotificationChannel(CHANNEL,"LifeVault reminders",NotificationManager.IMPORTANCE_HIGH).apply{description="Alerts for scheduled plans and upcoming events"}
   (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
  }
  val message=details.ifBlank{"Your scheduled plan is due."}
  val openApp=PendingIntent.getActivity(c,stableId(id),Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
  val n=NotificationCompat.Builder(c,CHANNEL).setSmallIcon(android.R.drawable.ic_dialog_info).setContentIntent(openApp)
   .setContentTitle(if(advance)"Coming up: $title" else title.ifBlank{"LifeVault reminder"})
   .setContentText(if(advance)"This plan is approaching. $message" else message)
   .setStyle(NotificationCompat.BigTextStyle().bigText(message))
   .setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true).build()
  try{NotificationManagerCompat.from(c).notify(stableId(id)+(if(advance)1 else 0),n)}catch(_:SecurityException){}
 }
}
class LifeVaultReminderReceiver:BroadcastReceiver(){
 override fun onReceive(context:Context,intent:Intent){
  LifeVaultReminderScheduler.notify(context,intent.getStringExtra(LifeVaultReminderScheduler.EXTRA_ID).orEmpty(),intent.getStringExtra(LifeVaultReminderScheduler.EXTRA_TITLE).orEmpty(),intent.getStringExtra(LifeVaultReminderScheduler.EXTRA_DETAILS).orEmpty(),intent.getBooleanExtra(LifeVaultReminderScheduler.EXTRA_ADVANCE,false))
 }
}