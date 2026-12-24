package com.maheshsharan.tel2what.ui.common

import android.widget.ImageView
import androidx.fragment.app.FragmentActivity
import com.bumptech.glide.Glide
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ClearImageTest {

    /** Rotation destroys the activity while its lists recycle their rows; this used to crash the app. */
    @Test
    fun `clearing an image is safe after the activity is destroyed`() {
        val controller = Robolectric.buildActivity(FragmentActivity::class.java).setup()
        val image = ImageView(controller.get())
        controller.destroy()

        assertThrows(IllegalArgumentException::class.java) { Glide.with(image).clear(image) }
        image.clearImage()
    }
}
