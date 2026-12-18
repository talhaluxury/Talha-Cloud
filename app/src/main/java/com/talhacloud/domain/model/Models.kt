package com.talhacloud.domain.model

/** The six backup categories shown in the app. Order here is the display order. */
enum class BackupCategoryType {
    PHOTOS, VIDEOS, DOCUMENTS, CONTACTS, DOWNLOADS, SELECTED_FOLDERS;

    companion object {
        fun fromName(name: String): BackupCategoryType? = entries.firstOrNull { it.name == name }
    }
}

enum class BackupMode {
    MANUAL, AUTOMATIC;

    companion object {
        fun fromName(name: String?): BackupMode = entries.firstOrNull { it.name == name } ?: MANUAL
    }
}

enum class ThemePreference {
    DARK;

    companion object {
        fun fromName(name: String?): ThemePreference = entries.firstOrNull { it.name == name } ?: DARK
    }
}

/** User-controlled settings persisted in DataStore. Defaults are the required Part 1 initial state. */
data class UserSettings(
    val enabledCategories: Set<BackupCategoryType> = BackupCategoryType.entries.toSet(),
    val autoBackupEnabled: Boolean = false,
    val backupMode: BackupMode = BackupMode.MANUAL,
    val wifiOnly: Boolean = true,
    val theme: ThemePreference = ThemePreference.DARK,
)

enum class BackupStatus {
    PENDING, IN_PROGRESS, COMPLETED, FAILED;

    companion object {
        fun fromName(name: String): BackupStatus = entries.firstOrNull { it.name == name } ?: PENDING
    }
}

/** A single file tracked for backup. Never holds credentials or tokens. */
data class BackupRecord(
    val id: Long = 0,
    val fileName: String,
    val fileType: String,
    val fileSize: Long,
    val localUri: String,
    val cloudFileId: String? = null,
    val status: BackupStatus = BackupStatus.PENDING,
    val createdAt: Long,
    val updatedAt: Long,
)

data class BackupCategoryInfo(
    val type: BackupCategoryType,
    val enabled: Boolean,
    val lastBackupAt: Long?,
)

/** Result of asking the (future) backup engine to start. Part 4 adds Started / Failed variants. */
sealed interface StartBackupResult {
    data object EngineUnavailable : StartBackupResult
}
