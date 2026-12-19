package com.talhacloud.domain.backup

import com.talhacloud.domain.model.BackupCategoryType

/**
 * Runtime permissions per category. Pure (SDK level passed in) so it is unit tested.
 * Documents, Downloads and Selected Folders use the Storage Access Framework: no permission, the
 * user grants access by picking files or folders.
 */
object BackupPermissions {
    const val READ_EXTERNAL_STORAGE = "android.permission.READ_EXTERNAL_STORAGE"
    const val READ_MEDIA_IMAGES = "android.permission.READ_MEDIA_IMAGES"
    const val READ_MEDIA_VIDEO = "android.permission.READ_MEDIA_VIDEO"
    const val READ_MEDIA_VISUAL_USER_SELECTED = "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"
    const val READ_CONTACTS = "android.permission.READ_CONTACTS"

    /** Permissions to ask for. */
    fun toRequest(type: BackupCategoryType, sdk: Int): List<String> = when (type) {
        BackupCategoryType.PHOTOS -> when {
            sdk >= 34 -> listOf(READ_MEDIA_IMAGES, READ_MEDIA_VISUAL_USER_SELECTED)
            sdk >= 33 -> listOf(READ_MEDIA_IMAGES)
            else -> listOf(READ_EXTERNAL_STORAGE)
        }
        BackupCategoryType.VIDEOS -> when {
            sdk >= 34 -> listOf(READ_MEDIA_VIDEO, READ_MEDIA_VISUAL_USER_SELECTED)
            sdk >= 33 -> listOf(READ_MEDIA_VIDEO)
            else -> listOf(READ_EXTERNAL_STORAGE)
        }
        BackupCategoryType.CONTACTS -> listOf(READ_CONTACTS)
        BackupCategoryType.DOCUMENTS, BackupCategoryType.DOWNLOADS, BackupCategoryType.SELECTED_FOLDERS -> emptyList()
    }

    /** True when access is usable. On Android 14+ "selected photos only" access counts as granted. */
    fun isSatisfied(type: BackupCategoryType, sdk: Int, isGranted: (String) -> Boolean): Boolean = when (type) {
        BackupCategoryType.PHOTOS ->
            if (sdk >= 34) isGranted(READ_MEDIA_IMAGES) || isGranted(READ_MEDIA_VISUAL_USER_SELECTED)
            else toRequest(type, sdk).all(isGranted)
        BackupCategoryType.VIDEOS ->
            if (sdk >= 34) isGranted(READ_MEDIA_VIDEO) || isGranted(READ_MEDIA_VISUAL_USER_SELECTED)
            else toRequest(type, sdk).all(isGranted)
        else -> toRequest(type, sdk).all(isGranted)
    }

    /** Distinct permissions to request for several categories in one system dialog. */
    fun toRequest(types: Collection<BackupCategoryType>, sdk: Int, isGranted: (String) -> Boolean): List<String> =
        types.filterNot { isSatisfied(it, sdk, isGranted) }.flatMap { toRequest(it, sdk) }.distinct()
}
