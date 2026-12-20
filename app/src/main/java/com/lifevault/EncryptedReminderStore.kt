package com.lifevault
import android.content.Context
import com.lifevault.security.VaultCrypto
import java.io.*
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class VaultReminder(val id:String,val title:String,val details:String,val dueAt:Long)
object EncryptedReminderStore {
 private fun file(c:Context)=File(c.filesDir,"calendar_reminders.lvr")
 suspend fun list(c:Context):List<VaultReminder> = withContext(Dispatchers.IO) {
  val f=file(c);if(!f.exists()) return@withContext emptyList()
  runCatching {
   val raw=f.readBytes();require(raw.size>12)
   val plain=VaultCrypto.decrypt(VaultCrypto.EncryptedPayload(raw.copyOfRange(0,12),raw.copyOfRange(12,raw.size)))
   DataInputStream(ByteArrayInputStream(plain)).use{d->
    val count=d.readInt();require(count in 0..1000)
    List(count){
     fun readText(max:Int):String{val n=d.readInt();require(n in 0..max);return ByteArray(n).also(d::readFully).toString(Charsets.UTF_8)}
     val id=readText(64);require(id.matches(Regex("[0-9a-fA-F-]{36}")))
     VaultReminder(id,readText(512),readText(4096),d.readLong())
    }.also{require(d.available()==0)}
   }
  }.getOrElse{ emptyList() }
 }
 suspend fun saveAll(c:Context,items:List<VaultReminder>)=withContext(Dispatchers.IO){
  require(items.size<=1000)
  val plain=ByteArrayOutputStream().also{b->DataOutputStream(b).use{d->
   d.writeInt(items.size)
   items.forEach{item->
    fun writeText(v:String,max:Int){val bytes=v.toByteArray(Charsets.UTF_8);require(bytes.size<=max);d.writeInt(bytes.size);d.write(bytes)}
    writeText(item.id,64);writeText(item.title,512);writeText(item.details,4096);d.writeLong(item.dueAt)
   }
  }}.toByteArray()
  val encrypted=VaultCrypto.encrypt(plain);val target=file(c);val temp=File(c.filesDir,"calendar_reminders.tmp")
  try{temp.outputStream().buffered().use{it.write(encrypted.iv);it.write(encrypted.ciphertext)};check(temp.renameTo(target)){"Could not securely save reminders."}}finally{if(temp.exists())temp.delete()}
 }
 suspend fun upsert(c:Context,item:VaultReminder)=withContext(Dispatchers.IO){
  val all=list(c).filterNot{it.id==item.id}+item;saveAll(c,all)
 }
 suspend fun delete(c:Context,id:String)=withContext(Dispatchers.IO){
  val all=list(c).filterNot{it.id==id};saveAll(c,all)
 }
}
