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

    /**
     * The rest of the promise the recogniser's runtime made us keep.
     *
     * ONNX Runtime's Android artefact declares `ACCESS_NETWORK_STATE` and registers a telemetry initialiser
     * of its own; the app removes both from the merged manifest rather than inherit them (ADR-0010),
     * because it reads photos on the device and ships no analytics (ADR-0003). Removing them is only worth
     * anything if something notices them coming back, which is what this is.
     */
    @Test
    fun theAppKeepsNoWayToReportAnything() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext

        @Suppress("DEPRECATION")
        val info = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS or PackageManager.GET_PROVIDERS,
        )

        assertFalse(
            "ChessSnap ships no analytics (ADR-0003): it must not request " +
                Manifest.permission.ACCESS_NETWORK_STATE,
            Manifest.permission.ACCESS_NETWORK_STATE in info.requestedPermissions.orEmpty(),
        )
        val providers = info.providers.orEmpty().map { provider -> provider.name }
        assertFalse(
            "ChessSnap ships no analytics (ADR-0003): it registers no telemetry reporter, was $providers",
            providers.any { name -> name.contains("TelemetryInitializer") },
        )
    }
}
