package com.fitlog.offline.sheets

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import com.fitlog.offline.data.SheetsLink
import java.io.File
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val ALIAS="com.fitlog.offline.sheets.v1"
private const val UUID_PATTERN="[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"
private val epochPattern=Regex("sa1:($UUID_PATTERN):$UUID_PATTERN")

internal fun serviceEpoch(id:String=UUID.randomUUID().toString())="sa1:$id:${UUID.randomUUID()}"
internal val SheetsLink.credentialId:String?
    get()=epochPattern.matchEntire(epoch)?.groupValues?.get(1)?.takeIf{Publication.configured&&target==Publication.target}
internal fun SheetsLink.renew()=copy(epoch=credentialId?.let(::serviceEpoch)?:UUID.randomUUID().toString())

internal interface VaultKeys {
    fun key(create:Boolean):SecretKey
    fun clear()
}

private object AndroidKeys:VaultKeys{
    private fun store()=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
    override fun key(create:Boolean):SecretKey{
        (store().getKey(ALIAS,null) as? SecretKey)?.let{return it}
        check(create)
        val spec=KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).setKeySize(256).build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").run{
            init(spec)
            generateKey()
        }
    }
    override fun clear(){store().apply{if(containsAlias(ALIAS))deleteEntry(ALIAS)}}
}

// The database epoch references a random local ID. Neither key material nor tokens enter Room.
internal class SheetsVault(private val root:File,private val keys:VaultKeys=AndroidKeys){
    constructor(context:Context):this(File(context.noBackupFilesDir,"sheets-private"))
    private fun file(id:String):AtomicFile{
        check(UUID.fromString(id).toString()==id)
        return AtomicFile(File(root,id))
    }
    private fun aad(id:String)="$ALIAS|${Publication.target}|$id".toByteArray()
    private inline fun <T> safely(block:()->T):T=try{block()}catch(_:Exception){throw VaultFailure()}

    @Synchronized fun save(id:String,account:ServiceAccount)=safely{
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,keys.key(true))
        cipher.updateAAD(aad(id))
        check(cipher.iv.size==12)
        val plain=account.encoded()
        val sealed=try{cipher.iv+cipher.doFinal(plain)}finally{plain.fill(0)}
        check(root.isDirectory||root.mkdirs())
        val dest=file(id)
        val out=dest.startWrite()
        try{
            out.write(sealed)
            dest.finishWrite(out)
        }catch(e:Exception){dest.failWrite(out);throw e}
        check(read(id).email==account.email)
    }
    @Synchronized fun read(id:String):ServiceAccount=safely{
        val src=file(id)
        check(src.baseFile.length() in 29L..65536L)
        val sealed=src.readFully()
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,keys.key(false),GCMParameterSpec(128,sealed,0,12))
        cipher.updateAAD(aad(id))
        val plain=cipher.doFinal(sealed,12,sealed.size-12)
        try{ServiceAccount.parse(String(plain,Charsets.UTF_8))}finally{plain.fill(0)}
    }
    @Synchronized fun retain(id:String?)=safely{
        if(!root.exists())return@safely
        // Clear the wrapping key even if a file could not be removed.
        if(id==null)keys.clear()
        val files=checkNotNull(root.listFiles())
        files.filter{it.name!=id}.forEach{check(it.isFile && (it.delete()||!it.exists()))}
        if(id==null)check(root.delete()||!root.exists())
    }
}
