package com.lifevault

import android.content.Context
import com.lifevault.security.VaultCrypto
import java.io.*
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class DiaryEntry(
    val id:String,
    val title:String,
    val body:String,
    val createdAt:Long,
    val updatedAt:Long,
    val photoCount:Int,
    val hasVoiceNote:Boolean
)
data class DiaryContent(val entry:DiaryEntry,val photos:List<ByteArray>,val voiceNote:ByteArray?)

object EncryptedDiaryStore {
    private const val IV_SIZE=12
    private const val MAX_BODY=200_000
    private const val MAX_PHOTO=5*1024*1024
    private const val MAX_VOICE=10*1024*1024
    private const val MAX_ATTACHMENTS=20*1024*1024
    private const val MAX_PHOTOS=8
    private fun directory(context:Context,secret:Boolean=false)=File(context.filesDir,if(secret)"encrypted_secret_diary" else "encrypted_diary").apply{check(exists()||mkdirs())}
    private fun file(context:Context,id:String,secret:Boolean=false):File{
        require(id.matches(Regex("[0-9a-fA-F-]{36}"))){"Invalid diary entry."}
        return File(directory(context,secret),"$id.lvd")
    }
    private fun encryptFile(context:Context,id:String,plain:ByteArray,secret:Boolean=false){
        val encrypted=VaultCrypto.encrypt(plain);val target=file(context,id,secret);val temp=File(directory(context,secret),"$id.tmp")
        try{temp.outputStream().buffered().use{it.write(encrypted.iv);it.write(encrypted.ciphertext)};check(temp.renameTo(target)){"Could not safely save diary entry."}}
        finally{if(temp.exists())temp.delete()}
    }
    private fun decode(context:Context,id:String,secret:Boolean=false):DiaryContent{
        val raw=file(context,id,secret).readBytes();require(raw.size>IV_SIZE)
        val plain=VaultCrypto.decrypt(VaultCrypto.EncryptedPayload(raw.copyOfRange(0,IV_SIZE),raw.copyOfRange(IV_SIZE,raw.size)))
        return DataInputStream(ByteArrayInputStream(plain)).use{d->
            val created=d.readLong();val updated=d.readLong()
            val title=readString(d,512);val body=readString(d,MAX_BODY)
            val count=d.readInt();require(count in 0..MAX_PHOTOS)
            val photos=ArrayList<ByteArray>(count)
            repeat(count){val n=d.readInt();require(n in 1..MAX_PHOTO&&n<=d.available());photos+=ByteArray(n).also(d::readFully)}
            val voiceSize=d.readInt();require(voiceSize in -1..MAX_VOICE)
            val voice=if(voiceSize>=0){require(voiceSize<=d.available());ByteArray(voiceSize).also(d::readFully)}else null
            require(d.available()==0)
            DiaryContent(DiaryEntry(id,title,body,created,updated,count,voice!=null),photos,voice)
        }
    }
    suspend fun list(context:Context,secret:Boolean=false):List<DiaryEntry> = withContext(Dispatchers.IO){
        directory(context,secret).listFiles{f->f.extension=="lvd"}.orEmpty().mapNotNull{f->runCatching{decode(context,f.nameWithoutExtension,secret).entry}.getOrNull()}.sortedByDescending{it.updatedAt}
    }
    suspend fun load(context:Context,id:String,secret:Boolean=false):DiaryContent=withContext(Dispatchers.IO){decode(context,id,secret)}
    suspend fun save(context:Context,id:String?,title:String,body:String,photos:List<ByteArray>,voice:ByteArray?,secret:Boolean=false):DiaryEntry=withContext(Dispatchers.IO){
        val clean=title.trim();require(clean.isNotEmpty()&&clean.length<=120){"Give this diary entry a title (maximum 120 characters)."}
        require(body.length<=MAX_BODY){"Diary text is too long."}
        require(photos.size<=MAX_PHOTOS){"You can attach up to 8 pictures to one entry."}
        photos.forEach{require(it.isNotEmpty()&&it.size<=MAX_PHOTO){"Each picture must be 5 MB or smaller."}}
        require(voice==null||voice.size<=MAX_VOICE){"Voice notes must be 10 MB or smaller."}
        require(photos.sumOf{it.size.toLong()}+(voice?.size?:0).toLong()<=MAX_ATTACHMENTS){"Keep all pictures and voice notes together under 20 MB per diary entry."}
        val entryId=id?:UUID.randomUUID().toString()
        val created=id?.let{runCatching{decode(context,it,secret).entry.createdAt}.getOrNull()}?:System.currentTimeMillis()
        val updated=System.currentTimeMillis()
        val plain=ByteArrayOutputStream().also{b->DataOutputStream(b).use{d->
            d.writeLong(created);d.writeLong(updated);writeString(d,clean);writeString(d,body)
            d.writeInt(photos.size);photos.forEach{d.writeInt(it.size);d.write(it)}
            if(voice==null)d.writeInt(-1)else{d.writeInt(voice.size);d.write(voice)}
        }}.toByteArray()
        encryptFile(context,entryId,plain,secret)
        DiaryEntry(entryId,clean,body,created,updated,photos.size,voice!=null)
    }
    suspend fun delete(context:Context,id:String,secret:Boolean=false)=withContext(Dispatchers.IO){val f=file(context,id,secret);if(f.exists())check(f.delete()){"Could not delete diary entry."}}
    private fun writeString(d:DataOutputStream,s:String){val b=s.toByteArray(Charsets.UTF_8);d.writeInt(b.size);d.write(b)}
    private fun readString(d:DataInputStream,max:Int):String{val n=d.readInt();require(n in 0..max&&n<=d.available());return ByteArray(n).also(d::readFully).toString(Charsets.UTF_8)}
}
