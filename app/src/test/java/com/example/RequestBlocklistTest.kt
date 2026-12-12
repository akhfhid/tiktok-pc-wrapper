package com.example

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RequestBlocklistTest {

    @Test
    fun blocksTelemetryBatches() {
        assertEquals(
            RequestBlocklist.Kind.JSON,
            RequestBlocklist.match("mon-va.tiktokv.com", "/monitor_browser/collect/batch/")
        )
        assertEquals(
            RequestBlocklist.Kind.JSON,
            RequestBlocklist.match("mon.tiktokv.us", "/monitor_browser/collect/batch/")
        )
        assertEquals(
            RequestBlocklist.Kind.JSON,
            RequestBlocklist.match("mcs-sg.tiktokv.com", "/v1/list")
        )
        assertEquals(
            RequestBlocklist.Kind.JSON,
            RequestBlocklist.match("MCS-VA.TIKTOKV.COM", "/list")
        )
    }

    @Test
    fun blocksThirdPartyTrackers() {
        assertEquals(
            RequestBlocklist.Kind.SCRIPT,
            RequestBlocklist.match("www.googletagmanager.com", "/gtag/js")
        )
        assertEquals(
            RequestBlocklist.Kind.EMPTY,
            RequestBlocklist.match("www.google-analytics.com", "/g/collect")
        )
    }

    @Test
    fun keepsEverythingTheAppNeeds() {
        val allowed = listOf(
            "www.tiktok.com" to "/api/recommend/item_list/",
            "www.tiktok.com" to "/api/comment/list/",
            "www.tiktok.com" to "/passport/web/account/info/",
            "verification.tiktokv.com" to "/captcha/get",
            "mssdk-va.tiktokv.com" to "/web/report",
            "mcs-va.tiktokv.com" to "/v1/user/webid",
            "mon-va.tiktokv.com" to "/monitor_browser/settings/v2",
            "v16-webapp-prime.tiktok.com" to "/video/tos/abc/",
            "sf16-website-login.neutral.ttwstatic.com" to "/obj/main.js",
            "lf16-tiktok-web.tiktokcdn-us.com" to "/obj/tiktok-web/webapp-desktop/app.js",
            "notgoogle-analytics.com" to "/collect",
            "list.example.com" to "/v1/list"
        )
        for ((host, path) in allowed) {
            assertNull("$host$path must not be blocked", RequestBlocklist.match(host, path))
        }
    }
}
