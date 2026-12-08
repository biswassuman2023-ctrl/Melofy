package com.opentune.app.playback.session

import org.junit.Assert.assertEquals
import org.junit.Test

class ControllerAccessPolicyTest {

    private val policy = ControllerAccessPolicy(ownUid = 10_123, ownPackageName = "com.opentune.app")

    private val ownController = ControllerIdentity(
        isPlatformController = false,
        uid = 10_123,
        packageName = "com.opentune.app",
        isPackageNameVerified = true,
        isMediaNotificationController = false,
    )

    @Test
    fun `own verified media3 controller gets full access`() {
        assertEquals(ControllerAccess.FULL, policy.accessFor(ownController))
    }

    @Test
    fun `other app gets transport only`() {
        val other = ownController.copy(uid = 10_500, packageName = "com.example.remote")
        assertEquals(ControllerAccess.TRANSPORT_ONLY, policy.accessFor(other))
    }

    @Test
    fun `other uid claiming our package name gets transport only`() {
        assertEquals(ControllerAccess.TRANSPORT_ONLY, policy.accessFor(ownController.copy(uid = 10_500)))
    }

    @Test
    fun `own uid with unverified package name gets transport only`() {
        assertEquals(ControllerAccess.TRANSPORT_ONLY, policy.accessFor(ownController.copy(isPackageNameVerified = false)))
    }

    @Test
    fun `own uid with another package name gets transport only`() {
        assertEquals(ControllerAccess.TRANSPORT_ONLY, policy.accessFor(ownController.copy(packageName = "com.opentune.other")))
    }

    @Test
    fun `platform controller gets transport only even from our own uid`() {
        assertEquals(ControllerAccess.TRANSPORT_ONLY, policy.accessFor(ownController.copy(isPlatformController = true)))
    }

    @Test
    fun `media notification controller gets transport only`() {
        assertEquals(ControllerAccess.TRANSPORT_ONLY, policy.accessFor(ownController.copy(isMediaNotificationController = true)))
    }

    @Test
    fun `system uid gets transport only`() {
        val system = ownController.copy(uid = 1_000, packageName = "android")
        assertEquals(ControllerAccess.TRANSPORT_ONLY, policy.accessFor(system))
    }
}
