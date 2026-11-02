package com.example.smaclo.ble

/**
 * Maps notification source apps to display icon values.
 *
 * Icon table from contracts/ble-contracts.md:
 * - 0: Instagram  (also ICON_DEFAULT for unmapped sources)
 * - 1: Invalid - field-verified as rejected by the display; never transmitted
 * - 2: Whatsapp
 * - 3: X (formerly Twitter)
 * - 4: Facebook
 * - 5: Wechat
 * - 6: iMessage
 * - 7: Viber
 * - 8: LINE
 *
 * Field feedback round 2: the display does not accept icon 1, so unmapped
 * sources fall back to [ICON_DEFAULT] and only [SENDABLE_ICONS] are ever
 * emitted or selected (manual validation rejects 1 as well).
 */
object NotificationIconMapper {
    /** Icon value for Instagram. */
    const val ICON_INSTAGRAM = 0

    /** Icon value 1 in the protocol table; the display rejects it. Never sent. */
    const val ICON_INVALID = 1

    /** Icon value for Whatsapp. */
    const val ICON_WHATSAPP = 2

    /** Icon value for X (formerly Twitter). */
    const val ICON_X = 3

    /** Icon value for Facebook. */
    const val ICON_FACEBOOK = 4

    /** Icon value for Wechat. */
    const val ICON_WECHAT = 5

    /** Icon value for iMessage. */
    const val ICON_IMESSAGE = 6

    /** Icon value for Viber. */
    const val ICON_VIBER = 7

    /** Icon value for LINE. */
    const val ICON_LINE = 8

    /** Minimum icon value of the protocol table. */
    const val MIN_ICON = 0

    /** Maximum icon value of the protocol table. */
    const val MAX_ICON = 8

    /**
     * Default icon used when no package mapping and no rule override applies.
     * The display rejects ICON_INVALID (1), so unmapped sources send Instagram.
     */
    const val ICON_DEFAULT = ICON_INSTAGRAM

    /** Icon values that may be transmitted - the table without ICON_INVALID (1). */
    val SENDABLE_ICONS: List<Int> = listOf(0, 2, 3, 4, 5, 6, 7, 8)

    /**
     * Mapping from Android package names to icon values.
     */
    private val packageToIcon =
        mapOf(
            // Instagram
            "com.instagram.android" to ICON_INSTAGRAM,
            // Whatsapp
            "com.whatsapp" to ICON_WHATSAPP,
            "com.whatsapp.w4b" to ICON_WHATSAPP,
            // X (formerly Twitter)
            "com.twitter.android" to ICON_X,
            "com.x.android" to ICON_X,
            // Facebook
            "com.facebook.katana" to ICON_FACEBOOK,
            "com.facebook.lite" to ICON_FACEBOOK,
            // Messenger
            "com.facebook.orca" to ICON_FACEBOOK,
            // Wechat
            "com.tencent.mm" to ICON_WECHAT,
            // iMessage (not on Android, but included for completeness)
            "com.apple.messaging" to ICON_IMESSAGE,
            // Viber
            "com.viber.voip" to ICON_VIBER,
            // LINE
            "jp.naver.line.android" to ICON_LINE,
        )

    /**
     * Map an Android package name to a display icon value.
     *
     * @param packageName The Android package name (e.g., "com.instagram.android")
     * @return Icon value from the table, or [ICON_DEFAULT] if the package is not mapped
     */
    fun mapPackageToIcon(packageName: String?): Int {
        if (packageName == null) {
            return ICON_DEFAULT
        }
        return packageToIcon[packageName] ?: ICON_DEFAULT
    }

    /**
     * Check if a package name is recognized (has an explicit icon mapping).
     *
     * @param packageName The Android package name
     * @return true if the package has an explicit entry in the icon table
     */
    fun isRecognizedPackage(packageName: String?): Boolean {
        return packageName != null && packageToIcon.containsKey(packageName)
    }

    /**
     * Check if an icon value may be transmitted to the display.
     *
     * The display rejects ICON_INVALID (1); values outside the table are invalid.
     *
     * @param icon The icon value to validate
     * @return true if the icon is transmissible (0 or 2-8)
     */
    fun isValidIcon(icon: Int): Boolean {
        return icon in SENDABLE_ICONS
    }

    /**
     * Editor spinner position for an icon value.
     *
     * @param icon Icon value, or null for Auto
     * @return 0 for Auto (null or non-transmissible value), else 1..8 within [SENDABLE_ICONS]
     */
    fun positionForIcon(icon: Int?): Int {
        if (icon == null) {
            return 0
        }
        return SENDABLE_ICONS.indexOf(icon).takeIf { it >= 0 }?.plus(1) ?: 0
    }

    /**
     * Icon value for an editor spinner position.
     *
     * @param position Spinner position (0 = Auto)
     * @return Icon value, or null for Auto / out-of-range positions
     */
    fun iconAtPosition(position: Int): Int? {
        return SENDABLE_ICONS.getOrNull(position - 1)
    }

    /**
     * Get all recognized package names.
     *
     * @return Set of recognized package names
     */
    fun getRecognizedPackages(): Set<String> {
        return packageToIcon.keys
    }

    /**
     * Get the icon value for a package name, or [ICON_DEFAULT] if not found.
     * Same as mapPackageToIcon, provided for clarity.
     */
    fun getIcon(packageName: String?): Int {
        return mapPackageToIcon(packageName)
    }
}
