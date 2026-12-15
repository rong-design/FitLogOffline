package com.fitlog.offline

import android.app.Application
import com.fitlog.offline.data.SheetsLink
import com.fitlog.offline.sheets.*
import java.io.File
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64
import java.util.UUID
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],application=Application::class)
class SheetsAuthorizationTest {
    @get:Rule val temp=TemporaryFolder()
    companion object{
        private val pair by lazy{KeyPairGenerator.getInstance("RSA").apply{initialize(2048)}.generateKeyPair()}
        private const val email="example@test-project.iam.gserviceaccount.com"
    }
    private fun json()=obj("client_email" to email,"type" to "service_account","token_uri" to TOKEN_URL,
        "private_key" to "-----BEGIN PRIVATE KEY-----\n"+Base64.getEncoder().encodeToString(pair.private.encoded)+"\n-----END PRIVATE KEY-----")
    private fun account()=ServiceAccount.parse(json().toString())

    @Test fun signedAssertionIsBoundToGoogleAndOnlySheets(){
        val a=readAccount(("\uFEFF"+json()).byteInputStream())
        assertEquals(email,a.email)
        assertFalse(a.toString().contains("PRIVATE KEY"))
        val req=a.request(1234567890)
        assertEquals("https://oauth2.googleapis.com/token",req.url.toString())
        assertEquals("POST",req.method)
        val form=req.body as FormBody
        assertEquals("urn:ietf:params:oauth:grant-type:jwt-bearer",form.value(0))
        assertEquals("assertion",form.name(1))
        val parts=form.value(1).split(".")
        assertEquals(3,parts.size)
        val decoder=Base64.getUrlDecoder()
        val header=JSONObject(String(decoder.decode(parts[0])))
        val claims=JSONObject(String(decoder.decode(parts[1])))
        assertEquals("RS256",header.getString("alg"))
        assertEquals(email,claims.getString("iss"))
        assertEquals(SHEETS_SCOPE,claims.getString("scope"))
        assertEquals(TOKEN_URL,claims.getString("aud"))
        assertFalse(claims.has("sub"))
        assertEquals(1234567890L,claims.getLong("iat"))
        assertEquals(3600L,claims.getLong("exp")-claims.getLong("iat"))
        assertTrue(Signature.getInstance("SHA256withRSA").run{
            initVerify(pair.public)
            update((parts[0]+"."+parts[1]).toByteArray())
            verify(decoder.decode(parts[2]))
        })
    }

    @Test fun malformedFilesAndForeignUrlsFailLocallyWithoutLeakingInput(){
        val invalid=listOf("","not-a-key",email,json().put("type","authorized_user").toString(),
            json().put("token_uri","https://example.org/").toString(),json().put("client_email","personal@example.org").toString(),
            json().put("private_key","private-data").toString(),json().toString()+" trailing","x".repeat(32769))
        for(raw in invalid){
            val e=runCatching{readAccount(raw.byteInputStream())}.exceptionOrNull()
            assertTrue(e is InvalidAccount)
            assertNull(e!!.cause)
            assertNull(e.message)
            assertFalse(connectionFailure(e as Exception).contains("private-data"))
        }
        assertTrue(connectionFailure(HttpProblem(403,60)).contains("编辑权限"))
        assertTrue(connectionFailure(TokenFailure(400)).contains("密钥"))
    }

    @Test fun noOtherSpreadsheetOrDomainCanBeSelected(){
        val id="sample_spreadsheet_id_12345"
        val url="https://docs.google.com/spreadsheets/d/$id/edit"
        listOf(id,url,url+"?usp=sharing#gid=23").forEach{checkTarget(it,id)}
        assertTrue(runCatching{checkTarget(url,"")}.exceptionOrNull() is WrongSheet)
        if(Publication.configured)checkTarget(SHEET_URL)
        else assertTrue(runCatching{checkTarget(SHEET_URL)}.exceptionOrNull() is WrongSheet)
        listOf("","健身饮食",url.replace("docs.google.com","example.org"),id+"2",
            url.replace(id,"other"),url+"/../../other").forEach{
            assertTrue(runCatching{checkTarget(it,id)}.exceptionOrNull() is WrongSheet)
        }
    }

    @Test fun oauthExchangeChecksActivityAndSuppressesServerErrors(){
        var calls=0
        var status=200
        var text="""{"access_token":"temporary-token"}"""
        val client=OkHttpClient.Builder().addInterceptor{chain->
            calls++
            assertEquals(TOKEN_URL,chain.request().url.toString())
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(status)
                .message("test").body(text.toResponseBody()).build()
        }.build()
        val a=account()
        assertTrue(runCatching{a.token(client){false}}.isFailure)
        assertEquals(0,calls)
        assertEquals("temporary-token",a.token(client){true})
        text="sensitive server response"
        for(code in listOf(200,400,403,429,503)){
            status=code
            val failure=runCatching{a.token(client){true}}.exceptionOrNull() as TokenFailure
            assertEquals(if(code==200)502 else code,failure.status)
            assertFalse(connectionFailure(failure).contains("sensitive"))
        }
    }

    private class TestKeys:VaultKeys{
        var secret:SecretKey?=null
        override fun key(create:Boolean):SecretKey{
            if(create&&secret==null)secret=KeyGenerator.getInstance("AES").apply{init(256)}.generateKey()
            return checkNotNull(secret)
        }
        override fun clear(){secret=null}
    }
    @Test fun vaultBindsCiphertextToConnectionAndForgetsKey(){
        val root=temp.newFolder()
        val keys=TestKeys()
        val vault=SheetsVault(root,keys)
        val id=UUID.randomUUID().toString()
        val another=UUID.randomUUID().toString()
        val src=File(root,id)
        vault.save(id,account())
        assertEquals(email,SheetsVault(root,keys).read(id).email)
        val bytes=src.readBytes()
        assertFalse(String(bytes).contains(email))
        assertFalse(String(bytes).contains("PRIVATE KEY"))
        File(root,another).writeBytes(bytes)
        assertTrue(runCatching{vault.read(another)}.exceptionOrNull() is VaultFailure)
        vault.retain(id)
        assertEquals(listOf(id),root.list()!!.toList())
        bytes[bytes.lastIndex]=(bytes.last().toInt() xor 1).toByte()
        src.writeBytes(bytes)
        assertTrue(runCatching{vault.read(id)}.exceptionOrNull() is VaultFailure)
        vault.retain(null)
        assertNull(keys.secret)
        assertFalse(src.exists())
        assertTrue(runCatching{vault.read(id)}.exceptionOrNull() is VaultFailure)
    }
    @Test fun legacyEpochAndWrongTargetCannotUnlockCredentials(){
        val old=SheetsLink(target=Publication.target,epoch=UUID.randomUUID().toString())
        assertNull(old.credentialId)
        assertNull(old.renew().credentialId)
        val service=old.copy(epoch=serviceEpoch())
        if(Publication.configured)assertNotNull(service.credentialId) else assertNull(service.credentialId)
        assertNotEquals(service.epoch,service.renew().epoch)
        assertEquals(service.credentialId,service.renew().credentialId)
        assertNull(service.copy(target="other").credentialId)
    }
}
