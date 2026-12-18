package com.talhacloud.core.designsystem

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.talhacloud.R
import com.talhacloud.domain.model.BackupCategoryType

/** UI presentation for a backup category. Kept out of the domain layer on purpose. */
data class CategoryStyle(
    @StringRes val title: Int,
    @StringRes val description: Int,
    val icon: ImageVector,
    val gradient: List<Color>,
)

fun BackupCategoryType.style(): CategoryStyle = when (this) {
    BackupCategoryType.PHOTOS -> CategoryStyle(R.string.category_photos_title, R.string.category_photos_desc, Icons.Rounded.Image, PhotosGradient)
    BackupCategoryType.VIDEOS -> CategoryStyle(R.string.category_videos_title, R.string.category_videos_desc, Icons.Rounded.Videocam, VideosGradient)
    BackupCategoryType.DOCUMENTS -> CategoryStyle(R.string.category_documents_title, R.string.category_documents_desc, Icons.Rounded.Description, DocumentsGradient)
    BackupCategoryType.CONTACTS -> CategoryStyle(R.string.category_contacts_title, R.string.category_contacts_desc, Icons.Rounded.Contacts, ContactsGradient)
    BackupCategoryType.DOWNLOADS -> CategoryStyle(R.string.category_downloads_title, R.string.category_downloads_desc, Icons.Rounded.Download, DownloadsGradient)
    BackupCategoryType.SELECTED_FOLDERS -> CategoryStyle(R.string.category_folders_title, R.string.category_folders_desc, Icons.Rounded.FolderOpen, FoldersGradient)
}
