package com.fitlog.offline.sheets

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.KeyFactory
import java.security.Signature
import java.security.interfaces.RSAPrivateKey
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

internal const val NO_LINK="尚未连接 Google 表格，当前记录只保存在本机。"
internal const val SYNC_SCOPE="开启后，保存或修改记录会同步该日期的全部已保存数据，包括训练、饮食、身高、身体测量和恢复记录，并引用截至当日最近一次体重。其他日期可手动补传。\n\n照片和自由备注留在本机。删除或撤销后，历史版本仍对表格共享者可见。"
internal const val SHEET_URL="https://docs.google.com/spreadsheets/d/${Publication.target}/edit"
internal const val TOKEN_URL="https://oauth2.googleapis.com/token"
internal const val SHEETS_SCOPE="https://www.googleapis.com/auth/spreadsheets"
private const val MAX_JSON=32768

internal class InvalidAccount:Exception()
internal class VaultFailure:Exception()
internal class TokenFailure(val status:Int):IOException()
internal class WrongSheet:Exception()

internal fun checkTarget(value:String,expected:String=Publication.target){
    if(expected.isBlank())throw WrongSheet()
    val raw=value.trim()
    if(raw!=expected && !Regex(
        """https://docs\.google\.com/spreadsheets/(?:u/[0-9]+/)?d/${Regex.escape(expected)}(?:/(?:edit|view|preview)?)?(?:[?#][^\s]*)?"""
    ).matches(raw))throw WrongSheet()
}

internal fun readAccount(source:InputStream):ServiceAccount{
    val data=ByteArrayOutputStream()
    val buffer=ByteArray(2048)
    try{
        while(true){
            val n=source.read(buffer)
            if(n<0)break
            if(n==0||data.size()+n>MAX_JSON)throw InvalidAccount()
            data.write(buffer,0,n)
        }
        return ServiceAccount.parse(data.toString("UTF-8"))
    }finally{buffer.fill(0)}
}

// Never retain the supplied JSON or follow URLs supplied by the credential file.
internal class ServiceAccount private constructor(val email:String,private val key:RSAPrivateKey){
    companion object{
        fun parse(raw:String):ServiceAccount=try{
            require(raw.length in 1..MAX_JSON)
            val json=Json.parseToJsonElement(raw.removePrefix("\uFEFF")) as JsonObject
            fun field(name:String)=(json[name] as JsonPrimitive).also{require(it.isString)}.content
            require(field("type")=="service_account")
            if("token_uri" in json)require(field("token_uri")==TOKEN_URL)
            val email=field("client_email")
            require(email.length<=254 && Regex("""[a-z0-9][a-z0-9-]*@[a-z0-9][a-z0-9-]*\.iam\.gserviceaccount\.com""").matches(email))
            val pem=field("private_key").trim()
            val start="-----BEGIN PRIVATE KEY-----"
            val end="-----END PRIVATE KEY-----"
            require(pem.startsWith(start)&&pem.endsWith(end))
            val bytes=Base64.getDecoder().decode(pem.removePrefix(start).removeSuffix(end).filterNot{it.isWhitespace()})
            try{
                val key=KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(bytes)) as RSAPrivateKey
                require(key.modulus.bitLength() in 2048..8192)
                ServiceAccount(email,key)
            }finally{bytes.fill(0)}
        }catch(_:Exception){throw InvalidAccount()}
    }

    fun encoded():ByteArray{
        val bytes=key.encoded
        try{
            val pem="-----BEGIN PRIVATE KEY-----\n"+Base64.getEncoder().encodeToString(bytes)+"\n-----END PRIVATE KEY-----"
            return obj("type" to "service_account","client_email" to email,"private_key" to pem).toString().toByteArray()
        }finally{bytes.fill(0)}
    }
    internal fun request(now:Long):Request{
        fun b64(bytes:ByteArray)=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        val header=obj("alg" to "RS256","typ" to "JWT")
        val claims=obj("iss" to email,"scope" to SHEETS_SCOPE,"aud" to TOKEN_URL,"iat" to now,"exp" to now+3600)
        val unsigned=b64(header.toString().toByteArray())+"."+b64(claims.toString().toByteArray())
        val signature=Signature.getInstance("SHA256withRSA").run{
            initSign(key)
            update(unsigned.toByteArray(Charsets.US_ASCII))
            sign()
        }
        val body=FormBody.Builder().add("grant_type","urn:ietf:params:oauth:grant-type:jwt-bearer")
            .add("assertion",unsigned+"."+b64(signature)).build()
        return Request.Builder().url(TOKEN_URL).post(body).build()
    }
    fun token(client:OkHttpClient,active:()->Boolean):String{
        check(active())
        val call=client.newCall(request(System.currentTimeMillis()/1000))
        check(active())
        return call.execute().use{response->
            check(active())
            if(!response.isSuccessful)throw TokenFailure(response.code)
            try{
                val result=JSONObject(response.body?.string()?:throw IOException())
                (result.get("access_token") as String).also{require(it.isNotBlank() && it.all{c->c.code in 33..126})}
            }catch(_:Exception){throw TokenFailure(502)}
        }
    }
}

internal fun connectionFailure(error:Exception):String=when(error){
    is InvalidAccount->"授权文件无效。请导入完整的 Google 服务账号 JSON，邮箱或表格链接不能单独授权。"
    is WrongSheet->"仅支持原有的「健身饮食」，请核对表格链接或 ID。"
    is VaultFailure->"无法读取或加密本机凭据，请解锁手机并重新导入授权文件。"
    is TokenFailure->when(error.status){
        400,401,403->"服务账号授权失败，请检查密钥是否有效、手机时间是否准确。"
        else->"Google 授权服务暂不可用，请稍后重试。"
    }+"（OAuth ${error.status}）"
    is HttpProblem->when(error.status){
        401->"服务账号凭据失效，请重新导入。"
        403->"请将「健身饮食」共享给导入的服务账号并授予编辑权限，同时确认已启用 Sheets API。"
        404->"无法访问「健身饮食」，请核对服务账号的共享权限。"
        429->"Google 请求过于频繁，请稍后重试。"
        else->"Google 表格核验失败，请稍后重试。"
    }+"（HTTP ${error.status}）"
    is IOException->"连接中断，请检查网络后重试。"
    is IllegalStateException->"连接未完成，请核对原表名称、FitLog 专页和表头后重试。"
    else->"连接未完成，请检查授权文件和本机保存状态后重试。"
}
