package com.protonvpn.tests.login.tv

import android.util.Base64
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.filters.LargeTest
import com.protonvpn.android.appconfig.SessionForkSelectorResponse
import com.protonvpn.android.telemetry.TelemetryEventData
import com.protonvpn.android.tv.login.TvQrLoginActivity
import com.protonvpn.mocks.TestApiConfig
import com.protonvpn.mocks.TestTelemetryReporter
import com.protonvpn.robots.tv.TvLoginRobot
import com.protonvpn.test.shared.TestUser
import com.protonvpn.testRules.ProtonHiltAndroidRule
import com.protonvpn.testRules.TV_MAIN_SCREEN_REDESIGN_VARIANTS
import com.protonvpn.testRules.TvMainScreenRedesignRule
import com.protonvpn.testsHelper.UserDataHelper
import dagger.hilt.android.testing.HiltAndroidTest
import me.proton.core.auth.data.api.response.ScopesResponse
import me.proton.core.key.data.api.response.AddressResponse
import me.proton.core.key.data.api.response.AddressesResponse
import me.proton.core.key.data.api.response.UserResponse
import me.proton.core.key.data.api.response.UsersResponse
import me.proton.core.user.domain.entity.AddressType
import me.proton.test.fusion.FusionConfig
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import javax.inject.Inject

private const val FORK_SELECTOR = "fork_selector"
private const val FORK_USER_CODE = "1234ABCD"

/**
 * [LoginTestsMocked] Contains all tests related to Login actions.
 */
@RunWith(Parameterized::class)
@LargeTest
@HiltAndroidTest
class LoginTestsMocked(
    private val isTvMainScreenRedesign: Boolean
) {

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "redesign={0}")
        fun data() = TV_MAIN_SCREEN_REDESIGN_VARIANTS
    }

    private val user = TestUser.plusUser

    private val scopes = listOf("self", "user", "loggedin", "vpn")

    // Login tests start with mock API in logged out state.
    private val mockApiConfig = TestApiConfig.Mocked(user) {
        rule(get, path eq "/auth/v4/sessions/forks") {
            respond(SessionForkSelectorResponse(FORK_SELECTOR, FORK_USER_CODE))
        }

        rule(get, path eq "/core/v4/users") {
            val userResponse = createUserResponse(user.vpnUser.userId.id)
            respond(UsersResponse(userResponse))
        }
        rule(get, path eq "/core/v4/addresses") {
            respond(AddressesResponse(listOf(createAddressResponse())))
        }
        rule(get, path eq "/auth/v4/scopes") {
            respond(ScopesResponse(scopes))
        }
    }

    private var activityScenario: ActivityScenario<*>? = null

    private val protonHiltRule = ProtonHiltAndroidRule(this, mockApiConfig)
    private val composeRule = createEmptyComposeRule().also { FusionConfig.Compose.testRule.set(it) }

    @get:Rule
    val rules: RuleChain = RuleChain
        .outerRule(protonHiltRule)
        // The user logs in during the test, the app fetches feature flags after login.
        .around(TvMainScreenRedesignRule(protonHiltRule, isTvMainScreenRedesign, user = null))
        .around(composeRule)

    private lateinit var userDataHelper: UserDataHelper
    @Inject
    lateinit var testTelemetryReporter: TestTelemetryReporter

    @Before
    fun setUp() {
        protonHiltRule.inject()
        userDataHelper = UserDataHelper()
        activityScenario = null
    }

    @After
    fun teardown() {
        activityScenario?.close()
    }

    @Test
    fun loginQrSuccess() {
        testSuccessFlow(
            createForkedResponse("""{"InitialUserTier": "credential_less", "FlowType": "app"}""")
        )

        val expectedEvents = listOf(
            TelemetryEventData(
                measurementGroup = "vpn.any.tv_signin",
                eventName = "tv_auth_qr_displayed",
            ),
            TelemetryEventData(
                measurementGroup = "vpn.any.tv_signin",
                eventName = "tv_auth_completed",
                dimensions = mapOf(
                    "userTier" to "paid",
                    "userTierAtInitiation" to "credential_less",
                    "flowType" to "app",
                )
            ),
        )
        val signInEvents =
            testTelemetryReporter.collectedEvents.filter { it.measurementGroup == "vpn.any.tv_signin" }
        assertEquals(expectedEvents, signInEvents)
    }

    @Test
    fun loginQrSuccessWithInvalidPayload() {
        testSuccessFlow(createForkedResponse("InvalidPayload"))

        val expectedEvents = listOf(
            TelemetryEventData(
                measurementGroup = "vpn.any.tv_signin",
                eventName = "tv_auth_qr_displayed",
            ),
            TelemetryEventData(
                measurementGroup = "vpn.any.tv_signin",
                eventName = "tv_auth_completed",
                dimensions = mapOf(
                    "userTier" to "paid",
                    "userTierAtInitiation" to "n/a",
                    "flowType" to "n/a",
                )
            ),
        )
        val signInEvents =
            testTelemetryReporter.collectedEvents.filter { it.measurementGroup == "vpn.any.tv_signin" }
        assertEquals(expectedEvents, signInEvents)
    }

    private fun testSuccessFlow(forkResponse: String) {
        activityScenario = ActivityScenario.launch(TvQrLoginActivity::class.java)
        TvLoginRobot().waitForQrCode()
        protonHiltRule.mockDispatcher.prependRules {
            rule(get, path eq "/auth/v4/sessions/forks/$FORK_SELECTOR") {
                respond(forkResponse)
            }
        }

        TvLoginRobot()
            .waitUntilLoggedIn()
            .verify { userIsLoggedIn() }
    }

    @Test
    fun loginQrFallbackCode() {
        activityScenario = ActivityScenario.launch(TvQrLoginActivity::class.java)
        with(TvLoginRobot()) {
            waitForQrCode()
            navigateToTroubleSigningIn()
            composeRule.mainClock.advanceTimeBy(10 * 60_000) // Skip timeout animation.
            val userCode = getUserCode()
            assertEquals(FORK_USER_CODE, userCode)
        }
    }

    @Test
    fun loginQrNetworkFailureAndRetry() {
        activityScenario = ActivityScenario.launch(TvQrLoginActivity::class.java)
        with(TvLoginRobot()) {
            waitForQrCode()
            protonHiltRule.mockDispatcher.prependRules {
                rule(get, path eq "/auth/v4/sessions/forks/$FORK_SELECTOR") {
                    respond(400, "Test error")
                }
            }
            waitFor {
                assertErrorNetwork()
            }

            protonHiltRule.mockDispatcher.prependRules {
                rule(get, path eq "/auth/v4/sessions/forks/$FORK_SELECTOR") {
                    respond(422, "Unknown selector")
                }
            }
            clickCreateNewCode()
            waitForQrCode()
        }
    }

    private fun createUserResponse(userId: String) = UserResponse(
        id = userId,
        name = "",
        usedSpace = 0,
        currency = "EUR",
        credit = 0,
        createTimeSeconds = 0,
        maxSpace = 1000,
        maxUpload = 1000,
        type = 0,
        role = 2,
        private = 0,
        subscribed = 5,
        services = 5,
        delinquent = 0,
        email = "a@b.c",
        displayName = "",
        keys = emptyList(),
    )

    private fun createAddressResponse() = AddressResponse(
        id = "address ID",
        domainId = null,
        email = "user1address1@example.com",
        send = 1,
        receive = 1,
        status = 1,
        type = AddressType.Alias.value,
        order = 0,
        displayName = "User1 Address1",
        signature = null,
        hasKeys = 0,
        keys = emptyList()
    )

    // Use JSON text because the VPN and Account code expect different sets of fields.
    // When the feature flag is removed, it'll be possible to switch to GetForkedSessionResponse.
    private fun createForkedResponse(payload: String): String = """
        {
            "ExpiresIn": 864000,
            "TokenType": "Bearer",
            "AccessToken": "AccessToken",
            "RefreshToken": "RefreshToken",
            "UID": "UID",
            "Payload": "%s",
            "LocalID": 0,
            "UserID": "%s",
            "Scopes": [%s]
        }
    """.trimIndent().format(
        Base64.encodeToString(payload.toByteArray(), Base64.NO_WRAP),
        user.vpnUser.userId.id,
        scopes.joinToString { "\"$it\"" })
}
