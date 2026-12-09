package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleRobolectricTest {

  @Test
  fun `app name matches TikTok PC View`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("TikTok PC View", appName)
  }

  @Test
  fun `desktop user agent matches Windows Chrome 120`() {
    assertEquals(
      "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36",
      DesktopModeHelper.DESKTOP_USER_AGENT
    )
  }

  @Test
  fun `tiktok host matcher handles subdomains and external hosts`() {
    assertTrue(TikTokWebViewClient.isTikTokHost("www.tiktok.com"))
    assertTrue(TikTokWebViewClient.isTikTokHost("vm.tiktok.com"))
    assertTrue(TikTokWebViewClient.isTikTokHost("m.tiktok.com"))
    assertFalse(TikTokWebViewClient.isTikTokHost("example.com"))
  }
}
