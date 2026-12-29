package com.supernova.launcher

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.supernova.launcher.data.loadContactPhoto
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ContactPhotoTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun oversizedThumbnailKeepsOnlyTheCenterSquareAtTileSize() {
        val source = Bitmap.createBitmap(1200, 600, Bitmap.Config.ARGB_8888)
        source.eraseColor(Color.RED)
        Canvas(source).drawRect(300f, 0f, 900f, 600f, Paint().apply { color = Color.BLUE })
        val photo = requireNotNull(decode(source, 96))
        assertEquals(96, photo.width)
        assertEquals(96, photo.height)
        assertEquals(Color.BLUE, photo.getPixel(5, 48))
        assertEquals(Color.BLUE, photo.getPixel(90, 48))
    }

    @Test
    fun aSmallThumbnailIsNotUpscaled() {
        val photo = requireNotNull(decode(Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888), 192))
        assertEquals(64, photo.width)
        assertEquals(64, photo.height)
    }

    @Test
    fun missingAndUnreadablePhotosLeaveTheLetterTile() {
        assertNull(loadContactPhoto(context.contentResolver, null, 96))
        assertNull(decode(null, 96))
    }

    private fun decode(source: Bitmap?, size: Int): Bitmap? {
        val file = File.createTempFile("contact", ".png", context.cacheDir)
        return try {
            file.outputStream().use { source?.compress(Bitmap.CompressFormat.PNG, 100, it) }
            loadContactPhoto(context.contentResolver, Uri.fromFile(file).toString(), size)
        } finally {
            file.delete()
        }
    }
}
