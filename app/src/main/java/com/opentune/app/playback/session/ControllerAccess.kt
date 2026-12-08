package com.opentune.app.playback.session

/** What a controller connected to the playback session may do. */
enum class ControllerAccess {
    /** Transport and media items: only Melofy's own, verified Media3 controller. */
    FULL,

    /** Play, pause, stop, seek and skip, plus reading what is playing. Everyone else. */
    TRANSPORT_ONLY,
}

/** Facts about a connected controller, as Media3 reports them (see [ControllerAccess]). */
data class ControllerIdentity(
    val isPlatformController: Boolean,
    val uid: Int,
    val packageName: String,
    val isPackageNameVerified: Boolean,
    val isMediaNotificationController: Boolean,
)

/**
 * Decides [ControllerAccess]. Only a Media3 controller running as this app's uid, with a package
 * name Media3 verified against that uid and equal to this app's, may add or replace items.
 *
 * Deliberately not used: Media3's `isTrusted()`, which is also true for the system, apps with
 * `MEDIA_CONTENT_CONTROL` and any app with an enabled notification listener. Platform controllers
 * (System UI, Bluetooth, other apps) and Media3's own notification controller need transport only.
 */
class ControllerAccessPolicy(
    private val ownUid: Int,
    private val ownPackageName: String,
) {
    fun accessFor(controller: ControllerIdentity): ControllerAccess = when {
        controller.isPlatformController -> ControllerAccess.TRANSPORT_ONLY
        controller.isMediaNotificationController -> ControllerAccess.TRANSPORT_ONLY
        controller.uid != ownUid -> ControllerAccess.TRANSPORT_ONLY
        !controller.isPackageNameVerified -> ControllerAccess.TRANSPORT_ONLY
        controller.packageName != ownPackageName -> ControllerAccess.TRANSPORT_ONLY
        else -> ControllerAccess.FULL
    }
}
