package dev.bookah.calendar.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import dev.bookah.calendar.R
import java.time.Month

/** The picture of each month (docs/design-spec.md 3.4): one ukiyo-e scene per month, 1200 x 400 WebP made by tools/make-banners.py. */
object MonthArt {
    @DrawableRes
    fun resFor(month: Month): Int = when (month) {
        Month.JANUARY -> R.drawable.banner_01
        Month.FEBRUARY -> R.drawable.banner_02
        Month.MARCH -> R.drawable.banner_03
        Month.APRIL -> R.drawable.banner_04
        Month.MAY -> R.drawable.banner_05
        Month.JUNE -> R.drawable.banner_06
        Month.JULY -> R.drawable.banner_07
        Month.AUGUST -> R.drawable.banner_08
        Month.SEPTEMBER -> R.drawable.banner_09
        Month.OCTOBER -> R.drawable.banner_10
        Month.NOVEMBER -> R.drawable.banner_11
        Month.DECEMBER -> R.drawable.banner_12
    }

    // A decoded banner is about 1.9 MB; the Schedule scrolls past the same few again and again, so keep up to 8 MB of them.
    private val cache = object : LruCache<Int, ImageBitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: Int, value: ImageBitmap): Int = value.width * value.height * 4
    }

    fun bitmap(context: Context, @DrawableRes res: Int): ImageBitmap =
        cache.get(res) ?: BitmapFactory.decodeResource(context.resources, res).asImageBitmap().also { cache.put(res, it) }
}
