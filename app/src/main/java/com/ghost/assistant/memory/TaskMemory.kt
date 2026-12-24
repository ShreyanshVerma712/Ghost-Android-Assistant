package com.ghost.assistant.memory

import kotlinx.serialization.Serializable

@Serializable
enum class StepOutcome {
    SUCCESS,
    FAILED,
    SKIPPED,
    CANCELLED,
    AWAITING_CONFIRMATION
}

@Serializable
data class TaskStepRecord(
    val stepNumber: Int,
    val timestampMs: Long,
    val actionType: String,
    val description: String,
    val actionSignature: String,
    val outcome: StepOutcome,
    val detail: String,
    val screenHash: String,
    val activePackage: String
)

/**
 * Ephemeral short-term working memory for the active autonomous task.
 * Retains objective, progress, recent actions, errors, and loop-detection signals.
 */
class TaskMemory(
    val taskId: String,
    val originalInstruction: String,
    val startedAtMs: Long = System.currentTimeMillis()
) {
    var goalSummary: String = originalInstruction
    var currentPackage: String = ""
    var currentAppLabel: String = ""
    var latestThought: String = ""
    var remainingPlan: List<String> = emptyList()
    var forceScreenshotNextStep: Boolean = false

    private val _steps = mutableListOf<TaskStepRecord>()
    val steps: List<TaskStepRecord> get() = _steps.toList()

    private val _errors = mutableListOf<String>()
    val errors: List<String> get() = _errors.toList()

    private val signatureCounts = mutableMapOf<String, Int>()
    private var lastScreenHash: String = ""
    private var consecutiveStagnantSteps: Int = 0

    fun recordStep(record: TaskStepRecord) {
        _steps.add(record)
        if (record.outcome == StepOutcome.FAILED && record.detail.isNotBlank()) {
            _errors.add("Step ${record.stepNumber}: ${record.detail}")
        }
        val key = "${record.actionSignature}@${record.screenHash}"
        signatureCounts[key] = (signatureCounts[key] ?: 0) + 1

        if (record.screenHash.isNotEmpty() && record.screenHash == lastScreenHash) {
            consecutiveStagnantSteps++
        } else {
            consecutiveStagnantSteps = 0
            lastScreenHash = record.screenHash
        }
    }

    fun repeatCountFor(actionSignature: String, screenHash: String): Int {
        return signatureCounts["$actionSignature@$screenHash"] ?: 0
    }

    fun isLikelyStuck(): Boolean {
        return consecutiveStagnantSteps >= 3 || signatureCounts.values.any { it >= 3 }
    }

    fun stagnantCount(): Int = consecutiveStagnantSteps

    fun buildPromptSummary(maxRecentSteps: Int = 8): String {
        val sb = StringBuilder()
        sb.appendLine("Original instruction: $originalInstruction")
        sb.appendLine("Current goal: $goalSummary")
        if (currentPackage.isNotBlank()) {
            sb.appendLine("Current foreground app: ${currentAppLabel.ifBlank { currentPackage }} ($currentPackage)")
        }
        if (remainingPlan.isNotEmpty()) {
            sb.appendLine("Remaining plan: ${remainingPlan.joinToString(" -> ")}")
        }
        if (_steps.isNotEmpty()) {
            sb.appendLine("Completed steps (most recent $maxRecentSteps):")
            _steps.takeLast(maxRecentSteps).forEach { step ->
                sb.appendLine(
                    "  #${step.stepNumber} [${step.outcome}] ${step.actionType}: ${step.description} -> ${step.detail}"
                )
            }
        } else {
            sb.appendLine("Completed steps: none yet.")
        }
        if (_errors.isNotEmpty()) {
            sb.appendLine("Recent errors:")
            _errors.takeLast(3).forEach { sb.appendLine("  - $it") }
        }
        if (consecutiveStagnantSteps >= 2) {
            sb.appendLine(
                "WARNING: The screen has not meaningfully changed for $consecutiveStagnantSteps consecutive steps. " +
                    "Try a different approach (e.g., scroll, request a screenshot, use back, or click a different element)."
            )
        }
        return sb.toString().trim()
    }
}
