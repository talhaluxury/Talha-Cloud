package com.talhacloud.domain.backup

/** Which files count as "documents" when the user picks a folder for the Documents category. */
object DocumentTypes {
    private val extensions = setOf(
        "pdf", "doc", "docx", "dot", "dotx", "txt", "rtf", "odt", "ods", "odp", "xls", "xlsx", "csv",
        "ppt", "pptx", "md", "epub", "pages", "numbers", "key", "tex",
    )
    private val mimeTypes = setOf(
        "application/pdf", "application/msword", "text/plain", "application/rtf", "text/csv", "text/markdown",
        "application/vnd.ms-excel", "application/vnd.ms-powerpoint", "application/epub+zip",
        "application/vnd.oasis.opendocument.text", "application/vnd.oasis.opendocument.spreadsheet",
        "application/vnd.oasis.opendocument.presentation",
    )

    fun isDocument(name: String, mimeType: String?): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext in extensions) return true
        val mime = mimeType?.lowercase() ?: return false
        return mime in mimeTypes || mime.startsWith("application/vnd.openxmlformats-officedocument.")
    }
}
