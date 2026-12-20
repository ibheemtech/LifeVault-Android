package com.lifevault
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

object LifeVaultReminderScheduler {
 private const val CHANNEL="lifevault_calendar_reminders"
 const val EXTRA_ID="reminder_id"
 const val EXTRA_TITLE="reminder_title"
 const val EXTRA_DETAILS="reminder_details"
 fun schedule(c:Context,item:VaultReminder){
  val manager=c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
  val intent=Intent(c,LifeVaultReminderReceiver::class.java).apply{
   putExtra(EXTRA_ID,item.id);putExtra(EXTRA_TITLE,item.title);putExtra(EXTRA_DETAILS,item.details)
  }
  val pi=PendingIntent.getBroadcast(c,item.id.hashCode(),intent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
  manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,item.dueAt,pi)
 }
 fun cancel(c:Context,id:String){
  val intent=Intent(c,LifeVaultReminderReceiver::class.java)
  val pi=PendingIntent.getBroadcast(c,id.hashCode(),intent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
  (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pi)
 }
 fun notify(c:Context,id:String,title:String,details:String){
  if(Build.VERSION.SDK_INT>=26){
   val channel=NotificationChannel(CHANNEL,"LifeVault reminders",NotificationManager.IMPORTANCE_HIGH)
   (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
  }
  val n=NotificationCompat.Builder(c,CHANNEL)
   .setSmallIcon(android.R.drawable.ic_dialog_info)
   .setContentTitle(title.ifBlank{"LifeVault reminder"})
   .setContentText(details.ifBlank{"Your scheduled reminder is due."})
   .setStyle(NotificationCompat.BigTextStyle().bigText(details.ifBlank{"Your scheduled reminder is due."}))
   .setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true).build()
  try{NotificationManagerCompat.from(c).notify(id.hashCode(),n)}catch(_:SecurityException){}
 }
}
class LifeVaultReminderReceiver:BroadcastReceiver(){
 override fun onReceive(context:Context,intent:Intent){
  LifeVaultReminderScheduler.notify(context,intent.getStringExtra(LifeVaultReminderScheduler.EXTRA_ID).orEmpty(),intent.getStringExtra(LifeVaultReminderScheduler.EXTRA_TITLE).orEmpty(),intent.getStringExtra(LifeVaultReminderScheduler.EXTRA_DETAILS).orEmpty())
 }
}
