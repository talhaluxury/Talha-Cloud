package com.talhacloud.domain.backup

/**
 * Decides what to do with a file once its SHA-256 is known. Never looks at file names.
 *
 * A Drive copy is only ever *updated in place* when no other tracked file points at the same Drive
 * file; otherwise a new copy is created so a change to one file cannot overwrite another's backup.
 */
object DuplicateDetector {

    sealed interface Decision {
        /** This file's content is already in Drive under its own record; only metadata changed. */
        data class UnchangedContent(val driveFileId: String) : Decision

        /** Another tracked file with identical content is already in Drive. */
        data class DuplicateOf(val driveFileId: String) : Decision

        /** Upload. [updateDriveFileId] is set when the app-managed copy should be replaced. */
        data class Upload(val updateDriveFileId: String?) : Decision
    }

    /** Cheap check before any I/O: nothing changed since the last successful backup. */
    fun isUnchanged(file: TrackedFile): Boolean = file.isUpToDate

    fun decide(
        file: TrackedFile,
        sha256: String,
        sameContentElsewhere: TrackedFile?,
        driveFileReferences: Int,
    ): Decision {
        val ownId = file.driveFileId
        val backedUp = file.status == FileBackupStatus.COMPLETED || file.status == FileBackupStatus.SKIPPED_DUPLICATE
        if (ownId != null && backedUp && file.sha256 == sha256) return Decision.UnchangedContent(ownId)
        val otherId = sameContentElsewhere?.driveFileId
        if (sameContentElsewhere != null && otherId != null && sameContentElsewhere.id != file.id) {
            return Decision.DuplicateOf(otherId)
        }
        val canReplace = ownId != null && driveFileReferences <= 1
        return Decision.Upload(if (canReplace) ownId else null)
    }
}
