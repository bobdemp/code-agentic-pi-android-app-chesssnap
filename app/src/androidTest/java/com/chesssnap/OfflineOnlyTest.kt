package com.chesssnap

import android.Manifest
import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The offline promise, held where it is cheapest to check it: a Scan is read on the phone, so the
 * app never asks for the permission to send one anywhere (ADR-0003).
 */
@RunWith(AndroidJUnit4::class)
class OfflineOnlyTest {

    @Test
    fun theAppRequestsNoPermissionToReachTheNetwork() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext

        @Suppress("DEPRECATION")
        val declared = context.packageManager
            .getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
            .requestedPermissions
            .orEmpty()

        assertFalse(
            "ChessSnap is offline only (ADR-0003): it must not request ${Manifest.permission.INTERNET}",
            Manifest.permission.INTERNET in declared,
        )
    }
}
