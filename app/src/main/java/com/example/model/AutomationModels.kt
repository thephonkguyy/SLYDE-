package com.example.model

import androidx.compose.runtime.Immutable

enum class AutomationRuleType(val label: String, val description: String) {
    SCREENSHOT_ORGANIZER("Screenshot Organizer", "Automatically organize new screenshots into a selected folder."),
    DOWNLOAD_ORGANIZER("Download Organizer", "Organize downloaded files by extension and category."),
    DOCUMENT_ORGANIZER("Document Organizer", "Move supported document types into selected target folders."),
    DUPLICATE_DETECTOR("Duplicate Detection", "Schedule periodic duplicate scans and notify users."),
    LARGE_FILE_MONITOR("Large File Monitor", "Notify users when large files are detected above threshold."),
    STORAGE_MONITOR("Storage Monitor", "Notify users when available storage falls below configured threshold."),
    OLD_FILE_REMINDER("Old File Reminder", "Identify files that have not been modified for a configurable period."),
    USB_BACKUP("USB Backup", "Offer to copy selected folders to a connected USB drive when available.")
}

@Immutable
data class AutomationRule(
    val id: String,
    val type: AutomationRuleType,
    val title: String,
    val isEnabled: Boolean,
    val sourcePath: String,
    val targetPath: String,
    val thresholdMb: Long = 100L,
    val daysOld: Int = 30,
    val lastRunMillis: Long = 0L,
    val executionCount: Int = 0,
    val lastResultSummary: String = "Never run"
)
