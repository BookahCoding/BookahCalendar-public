package dev.bookah.calendar.data

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LoginFlowTest {
    private val server = MockWebServer().apply { start() }
    private val base = server.url("/").toString().trimEnd('/')
    private val flow = LoginFlow(OkHttpClient(), pollMs = 5, giveUpMs = 300)

    @After fun stop() = server.close()

    private fun answer(code: Int, body: String = "") = server.enqueue(MockResponse(code = code, body = body))
    private fun startAnswer(login: String = "$base/login/flow", endpoint: String = "$base/poll") = answer(200, """{"poll":{"token":"tok en","endpoint":"$endpoint"},"login":"$login","more":1}""")

    @Test fun theSignInIsPickedUpOnceItWasAllowedInTheBrowser() = runBlocking {
        startAnswer(); answer(404); answer(404); answer(200, """{"server":"$base","loginName":"tester","appPassword":"made-up"}""")
        val started = flow.start(base)
        assertEquals("$base/login/flow", started.page)
        val s = flow.await(started)!!
        assertEquals(listOf(base, "tester", "made-up"), listOf(s.server, s.user, s.appPassword))
        val first = server.takeRequest()
        assertEquals("POST", first.method)
        assertEquals("/index.php/login/v2", first.url.encodedPath)
        assertEquals("token=tok+en", server.takeRequest().body!!.utf8())
    }

    @Test fun nobodyAllowsIt() = runBlocking {
        startAnswer()
        repeat(200) { answer(404) }
        assertNull(flow.await(flow.start(base)))
    }

    @Test fun anAddressWithoutANextcloudIsSaidPlainly() = runBlocking {
        answer(404)
        assertTrue(runCatching { flow.start(base) }.exceptionOrNull() is CalDavException)
        answer(200, "<html>hello</html>")
        assertTrue(runCatching { flow.start(base) }.exceptionOrNull() is CalDavException)
    }

    /** From an https address the token must never travel over plain http, and only web pages are opened. */
    @Test fun anUnsafePageIsRefused() = runBlocking {
        startAnswer(login = "file:///c:/windows/notepad.exe")
        assertTrue(runCatching { flow.start(base) }.exceptionOrNull() is CalDavException)
    }

    @Test fun theTokenIsNeverPrinted() = runBlocking {
        startAnswer()
        assertFalse("tok" in flow.start(base).toString())
    }
}
