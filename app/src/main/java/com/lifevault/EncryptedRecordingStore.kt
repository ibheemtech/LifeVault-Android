package com.lifevault
import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import com.lifevault.security.VaultCrypto
import java.io.*
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class PrivateRecording(val id:String,val createdAt:Long,val durationMs:Long,val sizeBytes:Long)
object EncryptedRecordingStore {
 private fun dir(c:Context)=File(c.filesDir,"encrypted_recordings").apply{check(exists()||mkdirs())}
 private fun file(c:Context,id:String):File{require(id.matches(Regex("[0-9a-fA-F-]{36}")));return File(dir(c),"$id.lvr")}
 suspend fun save(c:Context,source:File,durationMs:Long):PrivateRecording=withContext(Dispatchers.IO){
  require(source.isFile&&source.length()>0){"No audio was recorded."}
  require(source.length()<=100L*1024*1024){"Recordings must be 100 MB or smaller in this version."}
  val audio=source.readBytes()
  val created=System.currentTimeMillis()
  val payload=ByteArrayOutputStream().also{b->DataOutputStream(b).use{d->d.writeLong(created);d.writeLong(durationMs);d.writeLong(audio.size.toLong());d.write(audio)}}.toByteArray()
  val encrypted=VaultCrypto.encrypt(payload);val id=UUID.randomUUID().toString();val target=file(c,id);val temp=File(dir(c),"$id.tmp")
  try{temp.outputStream().buffered().use{it.write(encrypted.iv);it.write(encrypted.ciphertext)};check(temp.renameTo(target)){"Could not save encrypted recording."}}finally{if(temp.exists())temp.delete();audio.fill(0)}
  PrivateRecording(id,created,durationMs,source.length())
 }
 suspend fun list(c:Context):List<PrivateRecording> = withContext(Dispatchers.IO){
  dir(c).listFiles{f->f.extension=="lvr"}.orEmpty().mapNotNull{f->runCatching{
   val raw=f.readBytes();require(raw.size>12)
   val plain=VaultCrypto.decrypt(VaultCrypto.EncryptedPayload(raw.copyOfRange(0,12),raw.copyOfRange(12,raw.size)))
   DataInputStream(ByteArrayInputStream(plain)).use{d->val created=d.readLong();val duration=d.readLong();val size=d.readLong();require(size in 1..(100L*1024*1024)&&d.available().toLong()==size);PrivateRecording(f.nameWithoutExtension,created,duration,size)}
  }.getOrNull()}.sortedByDescending{it.createdAt}
 }
 suspend fun decryptToCache(c:Context,id:String):File=withContext(Dispatchers.IO){
  val raw=file(c,id).readBytes();require(raw.size>12)
  val plain=VaultCrypto.decrypt(VaultCrypto.EncryptedPayload(raw.copyOfRange(0,12),raw.copyOfRange(12,raw.size)))
  DataInputStream(ByteArrayInputStream(plain)).use{d->
   d.readLong();d.readLong();val size=d.readLong();require(size in 1..(100L*1024*1024)&&size<=d.available())
   val audio=ByteArray(size.toInt()).also(d::readFully);require(d.available()==0)
   val output=File(c.cacheDir,"playback_$id.m4a")
   try{output.outputStream().use{it.write(audio)}}finally{audio.fill(0)}
   output
  }
 }
 suspend fun delete(c:Context,id:String)=withContext(Dispatchers.IO){val f=file(c,id);if(f.exists())check(f.delete())}
}
