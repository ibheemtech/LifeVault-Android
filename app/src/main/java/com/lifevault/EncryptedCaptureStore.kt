package com.lifevault
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.lifevault.security.VaultCrypto
import java.io.File
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class PrivateCapture(val id:String,val savedAt:Long)
object EncryptedCaptureStore {
 private fun dir(c:Context)=File(c.filesDir,"private_captures").apply{check(exists()||mkdirs())}
 private fun file(c:Context,id:String):File{require(id.matches(Regex("[0-9a-fA-F-]{36}")));return File(dir(c),"$id.lvc")}
 suspend fun save(c:Context,bitmap:Bitmap):PrivateCapture=withContext(Dispatchers.IO){
  val bytes=ByteArrayOutputStream().also{bitmap.compress(Bitmap.CompressFormat.JPEG,90,it)}.toByteArray()
  val encrypted=VaultCrypto.encrypt(bytes);val id=UUID.randomUUID().toString();val target=file(c,id);val temp=File(dir(c),"$id.tmp")
  try{temp.outputStream().buffered().use{it.write(encrypted.iv);it.write(encrypted.ciphertext)};check(temp.renameTo(target)){"Could not securely save this capture."}}finally{if(temp.exists())temp.delete()}
  PrivateCapture(id,target.lastModified())
 }
 suspend fun list(c:Context):List<PrivateCapture> = withContext(Dispatchers.IO){
  dir(c).listFiles{f->f.extension=="lvc"}.orEmpty().map{PrivateCapture(it.nameWithoutExtension,it.lastModified())}.sortedByDescending{it.savedAt}
 }
 suspend fun open(c:Context,id:String):Bitmap=withContext(Dispatchers.IO){
  val raw=file(c,id).readBytes();require(raw.size>12)
  val plain=VaultCrypto.decrypt(VaultCrypto.EncryptedPayload(raw.copyOfRange(0,12),raw.copyOfRange(12,raw.size)))
  BitmapFactory.decodeByteArray(plain,0,plain.size)?:error("This encrypted image could not be decoded.")
 }
 suspend fun delete(c:Context,id:String)=withContext(Dispatchers.IO){val f=file(c,id);if(f.exists())check(f.delete())}
}
