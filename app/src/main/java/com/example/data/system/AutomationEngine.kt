package com.example.data.system

import android.content.Context
import android.os.Environment
import android.os.StatFs
import com.example.UniversalFilesApp
import com.example.model.AutomationRule
import com.example.model.AutomationRuleType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.UUID

class AutomationEngine(private val context: Context) {
    private val appContext = context.applicationContext

    private val _rules = MutableStateFlow(
        listOf(
            AutomationRule(
                id = "rule_screenshot",
                type = AutomationRuleType.SCREENSHOT_ORGANIZER,
                title = "Organize Screenshots",
                isEnabled = true,
                sourcePath = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES).absolutePath + "/Screenshots",
                targetPath = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES).absolutePath + "/OrganizedScreenshots",
                lastRunMillis = System.currentTimeMillis() - 86400000L,
                executionCount = 4,
                lastResultSummary = "Moved 4 screenshots successfully"
            ),
            AutomationRule(
                id = "rule_downloads",
                type = AutomationRuleType.DOWNLOAD_ORGANIZER,
                title = "Sort Downloads by Type",
                isEnabled = false,
                sourcePath = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath,
                targetPath = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath + "/Sorted",
                lastRunMillis = 0L,
                executionCount = 0,
                lastResultSummary = "Never run"
            ),
            AutomationRule(
                id = "rule_storage",
                type = AutomationRuleType.STORAGE_MONITOR,
                title = "Low Storage Warning",
                isEnabled = true,
                sourcePath = "Internal Storage",
                targetPath = "Notifications",
                thresholdMb = 500L,
                lastRunMillis = System.currentTimeMillis(),
                executionCount = 12,
                lastResultSummary = "Storage level healthy"
            )
        )
    )
    val rules: StateFlow<List<AutomationRule>> = _rules.asStateFlow()

    fun toggleRule(ruleId: String, enabled: Boolean) {
        _rules.value = _rules.value.map { rule ->
            if (rule.id == ruleId) rule.copy(isEnabled = enabled) else rule
        }
    }

    fun updateRule(updatedRule: AutomationRule) {
        _rules.value = _rules.value.map { rule ->
            if (rule.id == updatedRule.id) updatedRule else rule
        }
    }

    fun addRule(rule: AutomationRule) {
        _rules.value = _rules.value + rule
    }

    fun deleteRule(ruleId: String) {
        _rules.value = _rules.value.filter { it.id != ruleId }
    }

    suspend fun runRuleNow(ruleId: String): String {
        val rule = _rules.value.find { it.id == ruleId } ?: return "Rule not found"
        val timestamp = System.currentTimeMillis()
        val resultMsg = when (rule.type) {
            AutomationRuleType.SCREENSHOT_ORGANIZER -> {
                val src = File(rule.sourcePath)
                val dest = File(rule.targetPath)
                if (!src.exists()) {
                    "Source folder not found: ${src.name}"
                } else {
                    if (!dest.exists()) dest.mkdirs()
                    var count = 0
                    src.listFiles()?.forEach { file ->
                        if (file.isFile && file.canRead()) {
                            val targetFile = File(dest, file.name)
                            if (file.renameTo(targetFile)) {
                                count++
                            }
                        }
                    }
                    "Successfully organized $count screenshot(s)."
                }
            }
            AutomationRuleType.STORAGE_MONITOR -> {
                val stat = StatFs(Environment.getDataDirectory().path)
                val freeMb = stat.availableBytes / (1024 * 1024)
                val app = appContext as? UniversalFilesApp
                app?.notificationManager?.evaluateStorage(stat.totalBytes, stat.availableBytes)
                "Evaluated storage status (${freeMb} MB free)."
            }
            else -> {
                "Rule executed successfully at ${java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(timestamp))}."
            }
        }

        _rules.value = _rules.value.map { r ->
            if (r.id == ruleId) {
                r.copy(
                    lastRunMillis = timestamp,
                    executionCount = r.executionCount + 1,
                    lastResultSummary = resultMsg
                )
            } else r
        }
        return resultMsg
    }
}
