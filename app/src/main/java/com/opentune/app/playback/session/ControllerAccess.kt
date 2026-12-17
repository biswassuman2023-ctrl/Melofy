package com.opentune.app.playback.session

/** What a controller connected to the playback session may do. */
enum class ControllerAccess {
    /** Transport and media items: only Melofy's own, verified Media3 controller. */
    FULL,

    /**
     * Android Auto or the car's own media screen: transport, reading the saved library, and playing
     * something from it by its id or by voice. Never an address of its own.
     */
    CAR,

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
    /** Has the package name of Android Auto or a car's media screen, as Media3 knows them. */
    val isCar: Boolean = false,
    /** Android itself says that [packageName] belongs to [uid]. */
    val isPackageOfUid: Boolean = false,
)

/**
 * Decides [ControllerAccess]. Only a Media3 controller running as this app's uid, with a package
 * name Media3 verified against that uid and equal to this app's, may add or replace items. A car is
 * believed only when Android confirms its package name, because anyone can claim one.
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
        controller.isMediaNotificationController -> ControllerAccess.TRANSPORT_ONLY
        controller.isCar && controller.isPackageOfUid && controller.uid != ownUid -> ControllerAccess.CAR
        controller.isPlatformController -> ControllerAccess.TRANSPORT_ONLY
        controller.uid != ownUid -> ControllerAccess.TRANSPORT_ONLY
        !controller.isPackageNameVerified -> ControllerAccess.TRANSPORT_ONLY
        controller.packageName != ownPackageName -> ControllerAccess.TRANSPORT_ONLY
        else -> ControllerAccess.FULL
    }
}
