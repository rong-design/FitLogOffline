package com.fitlog.offline

import android.content.Context
import android.graphics.Bitmap
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import com.fitlog.offline.feature.body.PhotoThumbnails
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class PhotoThumbnailTest {
    @Test fun largePhotoIsSampledAndRotatedBeforeDisplay()=runTest {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val file=File(context.cacheDir,"image-${System.nanoTime()}.jpg")
        val original=Bitmap.createBitmap(1600,800,Bitmap.Config.ARGB_8888)
        file.outputStream().use{original.compress(Bitmap.CompressFormat.JPEG,80,it)};original.recycle()
        ExifInterface(file).apply{setAttribute(ExifInterface.TAG_ORIENTATION,ExifInterface.ORIENTATION_ROTATE_90.toString());saveAttributes()}
        val thumbnail=PhotoThumbnails.load(file.path,512)!!
        assertTrue(maxOf(thumbnail.width,thumbnail.height)<=512);assertTrue(thumbnail.height>thumbnail.width)
        assertSame(thumbnail,PhotoThumbnails.load(file.path,512));file.delete()
    }
}
