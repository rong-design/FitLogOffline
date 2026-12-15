package com.fitlog.offline.feature.body

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

internal object PhotoThumbnails {
    private val cache=object:LruCache<String,Bitmap>(12*1024*1024){override fun sizeOf(key:String,value:Bitmap)=value.allocationByteCount}
    suspend fun load(path:String,edge:Int=1024):Bitmap?=withContext(Dispatchers.IO){
        val file=File(path);val key="$path:${file.lastModified()}:$edge"
        cache.get(key)?.let{return@withContext it}
        val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
        BitmapFactory.decodeFile(path,bounds)
        if(bounds.outWidth<=0||bounds.outHeight<=0)return@withContext null
        var sample=1;while(maxOf(bounds.outWidth,bounds.outHeight)/sample>edge&&sample<32768)sample*=2
        val bitmap=BitmapFactory.decodeFile(path,BitmapFactory.Options().apply{inSampleSize=sample})?:return@withContext null
        val orientation=runCatching{ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION,ExifInterface.ORIENTATION_NORMAL)}.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val matrix=Matrix().apply{when(orientation){
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL->setScale(-1f,1f)
            ExifInterface.ORIENTATION_ROTATE_180->setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL->{setRotate(180f);postScale(-1f,1f)}
            ExifInterface.ORIENTATION_TRANSPOSE->{setRotate(90f);postScale(-1f,1f)}
            ExifInterface.ORIENTATION_ROTATE_90->setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE->{setRotate(-90f);postScale(-1f,1f)}
            ExifInterface.ORIENTATION_ROTATE_270->setRotate(-90f)
        }}
        val result=if(matrix.isIdentity)bitmap else Bitmap.createBitmap(bitmap,0,0,bitmap.width,bitmap.height,matrix,true).also{if(it!==bitmap)bitmap.recycle()}
        cache.put(key,result);result
    }
}
