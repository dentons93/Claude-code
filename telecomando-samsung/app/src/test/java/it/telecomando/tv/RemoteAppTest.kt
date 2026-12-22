package it.telecomando.tv

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import it.telecomando.tv.net.Lan
import it.telecomando.tv.net.TvHttp
import it.telecomando.tv.net.TvInfo
import it.telecomando.tv.net.TvScanner
import java.net.ServerSocket
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Drives the real activity against [FakeTv] over real sockets. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "it-w411dp-h891dp-420dpi")
class RemoteAppTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val tv = FakeTv()
    private lateinit var scenario: ActivityScenario<MainActivity>

    @Before fun noAndroidNetworks() {
        // Robolectric's networks cannot bind real sockets; without them the app uses plain ones.
        shadowOf(app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).clearAllNetworks()
    }

    @After fun tearDown() {
        if (::scenario.isInitialized) scenario.close()
        tv.close()
    }

    private fun start() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
    }

    private fun startWithSavedTv(token: String? = tv.token) {
        val info = runBlocking { TvHttp(Lan(null, null, 24)).info(FakeTv.HOST) }!!
        TvStore(app).apply { current = info; saveToken(info, token) }
        start()
    }

    private fun waitForText(id: Int) = waitUntil(app.getString(id), 20_000) {
        runCatching { compose.onNodeWithText(app.getString(id)).assertExists() }.isSuccess
    }

    private fun button(id: Int) = compose.onNodeWithContentDescription(app.getString(id))

    private fun shot(name: String) = compose.onRoot().captureRoboImage("build/screenshots/$name.png")

    @Test fun firstPairingThenKeys() {
        tv.consent = FakeTv.Consent.PENDING
        start()
        compose.onNodeWithText(app.getString(R.string.choose_ip)).performTextInput("127,0,0,1")
        shot("scelta")
        compose.onNodeWithText(app.getString(R.string.choose_connect)).performClick()
        waitForText(R.string.status_waiting)
        button(R.string.key_home).assertIsNotEnabled()
        shot("consenso")

        tv.accept()
        waitForText(R.string.status_connected)
        shot("telecomando")
        assertEquals("name=VGVsZWNvbWFuZG8%3D", tv.channelRequests.single())

        for (id in listOf(R.string.key_vol_up, R.string.key_home, R.string.key_ok, R.string.key_left, R.string.key_source)) {
            button(id).performClick()
        }
        compose.onNodeWithText(app.getString(R.string.tab_keypad)).performClick()
        shot("tastierino")
        button(R.string.key_blue).performScrollTo().performClick()
        compose.onNodeWithContentDescription("7").performClick()
        waitUntil("keys") { tv.keys.size == 7 }
        assertEquals(
            listOf("KEY_VOLUP", "KEY_HOME", "KEY_ENTER", "KEY_LEFT", "KEY_SOURCE", "KEY_BLUE", "KEY_7"),
            tv.keys,
        )

        // Leaving and coming back uses the token instead of asking again.
        scenario.moveToState(Lifecycle.State.CREATED)
        scenario.moveToState(Lifecycle.State.RESUMED)
        waitUntil("second connection") { tv.channelRequests.size == 2 }
        assertTrue(tv.channelRequests.last().endsWith("&token=11112222"))
        waitForText(R.string.status_connected)
    }

    @Test fun holdingRepeatsAndReleaseDoesNotAddAPress() {
        startWithSavedTv()
        waitForText(R.string.status_connected)
        compose.mainClock.autoAdvance = false
        button(R.string.key_vol_up).performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(2000)
        // First repeat after 450 ms, then one every 150 ms, less the time taken to recognise a press.
        waitUntil("repeats") { tv.keys.size >= 9 }
        Thread.sleep(300)
        val whileHeld = tv.keys.size
        assertTrue("$whileHeld", whileHeld in 9..11)

        button(R.string.key_vol_up).performTouchInput { up() }
        compose.mainClock.advanceTimeBy(1000)
        Thread.sleep(300)
        assertEquals(whileHeld, tv.keys.size)

        compose.mainClock.autoAdvance = true
        button(R.string.key_vol_up).performClick()
        waitUntil("single press after a hold") { tv.keys.size == whileHeld + 1 }
    }

    @Test fun refusedTokenIsForgotten() {
        startWithSavedTv(token = "stale")
        waitForText(R.string.status_denied)
        shot("rifiutato")
        assertNull(TvStore(app).token(TvStore(app).current!!))
        compose.onNodeWithText(app.getString(R.string.retry)).performClick()
        waitForText(R.string.status_connected)
        assertEquals(tv.token, TvStore(app).token(TvStore(app).current!!))
    }

    @Test fun unansweredPromptIsReported() {
        tv.consent = FakeTv.Consent.IGNORE
        startWithSavedTv(token = null)
        waitForText(R.string.status_not_answered)
    }

    @Test fun sleepingTvIsNotConnectedUntilPowerIsPressed() {
        tv.power = "standby"
        startWithSavedTv()
        waitForText(R.string.status_standby)
        assertTrue(tv.channelRequests.isEmpty())
        shot("standby")

        // This TV ignores Wake-on-LAN, so the app falls back to the power key, once.
        button(R.string.key_power).assertIsEnabled().performClick()
        waitForText(R.string.status_connected)
        assertEquals("on", tv.power)
        assertEquals(listOf("KEY_POWER"), tv.keys)
    }

    @Test fun powerSwitchesOff() {
        startWithSavedTv()
        waitForText(R.string.status_connected)
        button(R.string.key_power).performClick()
        waitForText(R.string.status_standby)
        assertEquals(listOf("KEY_POWER"), tv.keys)
    }

    @Test fun frameIsSwitchedOffWithALongPress() {
        tv.frame = true
        startWithSavedTv()
        waitForText(R.string.status_connected)
        button(R.string.key_power).performClick()
        waitUntil("long press", 10_000) { tv.keys == listOf("Press KEY_POWER", "Release KEY_POWER") }
    }

    @Test fun appLaunchTriesOlderIdsAndReportsMissingApps() {
        tv.installedApps.apply { clear(); add("11101200001") }
        startWithSavedTv()
        waitForText(R.string.status_connected)
        button(R.string.key_mute).assertIsDisplayed()
        compose.onNodeWithContentDescription("Netflix").performScrollTo().performClick()
        waitUntil("launch") { tv.launched == listOf("11101200001") }
        compose.onNodeWithContentDescription("YouTube").performScrollTo().performClick()
        waitForText(R.string.msg_app_failed)
    }

    @Test fun lostConnectionIsNoticed() {
        startWithSavedTv()
        waitForText(R.string.status_connected)
        tv.close()
        waitForText(R.string.status_off)
        shot("spenta")
    }

    @Test fun pinTvIsNotSelected() {
        tv.model = "UE40J5000"
        start()
        compose.onNodeWithText(app.getString(R.string.choose_ip)).performTextInput(FakeTv.HOST)
        compose.onNodeWithText(app.getString(R.string.choose_connect)).performClick()
        waitForText(R.string.msg_old_tv)
        assertNull(TvStore(app).current)
    }

    @Test fun scannerFindsTheTvAndOlderSets() {
        val lan = Lan(null, null, 24)
        ServerSocket(55000, 1, java.net.InetAddress.getByName("127.0.0.2")).use {
            val result = runBlocking { TvScanner(lan, TvHttp(lan)).scan((1..60).map { "127.0.0.$it" }) }
            assertEquals(listOf("Salotto"), result.tvs.map(TvInfo::name))
            assertEquals(listOf("127.0.0.2"), result.oldTvHosts)
        }
    }

    @Test @Config(qualifiers = "it-w360dp-h640dp-xhdpi")
    fun smallScreen() {
        startWithSavedTv()
        waitForText(R.string.status_connected)
        shot("schermo-piccolo")
        compose.onNodeWithContentDescription("Netflix").performScrollTo().assertIsDisplayed()
    }
}
