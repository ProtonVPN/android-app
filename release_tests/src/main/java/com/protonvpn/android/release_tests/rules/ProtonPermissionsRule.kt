package com.protonvpn.android.release_tests.rules

import android.Manifest
import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import com.protonvpn.android.ui_automator_test_util.data.TestConstants
import org.junit.rules.ExternalResource

// Grants runtime permissions to the app under test.
// GrantPermissionRule can't be used: it verifies the grant with a permission check on the target
// context, which checks this process (see ReleaseTestsRunner) and fails.
class ProtonPermissionsRule : ExternalResource() {

    override fun before() {
        if (Build.VERSION.SDK_INT >= 33) {
            InstrumentationRegistry.getInstrumentation().uiAutomation
                .grantRuntimePermission(TestConstants.TEST_PACKAGE, Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
