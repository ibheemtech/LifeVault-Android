package com.lifevault
import android.content.Context
import com.lifevault.security.VaultCrypto
import java.io.*
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class FinanceEntry(val id:String,val type:String,val amountKobo:Long,val category:String,val note:String,val dateMillis:Long)
object EncryptedFinanceStore {
 private fun dir(c:Context)=File(c.filesDir,"encrypted_finance").apply{check(exists()||mkdirs())}
 private fun file(c:Context,id:String):File { require(id.matches(Regex("[0-9a-fA-F-]{36}"))); return File(dir(c),"$id.lvf") }
 suspend fun list(c:Context):List<FinanceEntry> = withContext(Dispatchers.IO) {
  dir(c).listFiles{f->f.extension=="lvf"}.orEmpty().mapNotNull{f->runCatching{
   val raw=f.readBytes();require(raw.size>12)
   val plain=VaultCrypto.decrypt(VaultCrypto.EncryptedPayload(raw.copyOfRange(0,12),raw.copyOfRange(12,raw.size)))
   DataInputStream(ByteArrayInputStream(plain)).use{d->
    fun readText(max:Int):String{val n=d.readInt();require(n in 0..max);return ByteArray(n).also(d::readFully).toString(Charsets.UTF_8)}
    val t=readText(32);val amount=d.readLong();val cat=readText(512);val note=readText(8192);val date=d.readLong()
    require(d.available()==0&&t in listOf("INCOME","EXPENSE")&&amount>0)
    FinanceEntry(f.nameWithoutExtension,t,amount,cat,note,date)
   }
  }.getOrNull()}.sortedByDescending{it.dateMillis}
 }
 suspend fun save(c:Context,id:String?,type:String,amountKobo:Long,category:String,note:String,dateMillis:Long):FinanceEntry=withContext(Dispatchers.IO){
  require(type=="INCOME"||type=="EXPENSE");require(amountKobo>0){"Enter an amount greater than zero."}
  val cat=category.trim();require(cat.isNotEmpty()&&cat.length<=80){"Enter a category."};require(note.length<=2000)
  val plain=ByteArrayOutputStream().also{b->DataOutputStream(b).use{d->
   fun writeText(v:String){val bytes=v.toByteArray(Charsets.UTF_8);d.writeInt(bytes.size);d.write(bytes)}
   writeText(type);d.writeLong(amountKobo);writeText(cat);writeText(note);d.writeLong(dateMillis)
  }}.toByteArray()
  val key=id?:UUID.randomUUID().toString();val encrypted=VaultCrypto.encrypt(plain);val target=file(c,key);val temp=File(dir(c),"$key.tmp")
  try{temp.outputStream().buffered().use{it.write(encrypted.iv);it.write(encrypted.ciphertext)};check(temp.renameTo(target)){"Could not securely save transaction."}}finally{if(temp.exists())temp.delete()}
  FinanceEntry(key,type,amountKobo,cat,note,dateMillis)
 }
 suspend fun delete(c:Context,id:String)=withContext(Dispatchers.IO){val f=file(c,id);if(f.exists())check(f.delete())}
}