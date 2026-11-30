package com.kkubunge.jangbibyeong.ai

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@Serializable
data class AiCallAttemptLog(
    val stepNumber: Int,
    val modelAndMode: String,
    val httpCode: Int,
    val elapsedMs: Long,
    val outcome: String,
    val detailOrError: String,
)

@Serializable
data class AiDebugLogEntry(
    val id: String,
    val timestamp: String,
    val actionTitle: String,
    val querySummary: String,
    val maskedKeyInfo: String,
    val success: Boolean,
    val succeededModel: String = "",
    val totalElapsedMs: Long = 0L,
    val finalDiagnosticMessage: String = "",
    val attempts: List<AiCallAttemptLog> = emptyList(),
    val rawResponsePreview: String = "",
) {
    fun toFormattedText(): String = buildString {
        appendLine("=== [${if (success) "성공" else "실패"}] $actionTitle ($timestamp) ===")
        appendLine("• 요청 내용: $querySummary")
        appendLine("• API 키 상태: $maskedKeyInfo")
        appendLine("• 총 소요 시간: ${totalElapsedMs}ms")
        if (succeededModel.isNotBlank()) {
            appendLine("• 응답 성공 모델: $succeededModel")
        }
        appendLine("• 진단 요약: $finalDiagnosticMessage")
        if (attempts.isNotEmpty()) {
            appendLine("--- 단계별 호출 내역 (${attempts.size}회 시도) ---")
            attempts.forEach { step ->
                appendLine(
                    "  [#${step.stepNumber}] ${step.modelAndMode} -> HTTP ${step.httpCode} (${step.elapsedMs}ms) [${step.outcome}]",
                )
                if (step.detailOrError.isNotBlank()) {
                    appendLine("       ↳ ${step.detailOrError}")
                }
            }
        }
        if (rawResponsePreview.isNotBlank()) {
            appendLine("--- 수신 응답 원문 (미리보기) ---")
            appendLine(rawResponsePreview.take(900))
        }
    }
}

object AiDebugLogger {
    private const val MAX_LOGS = 30
    private val kstZone = TimeZone.getTimeZone("Asia/Seoul")

    private val _logs = MutableStateFlow<List<AiDebugLogEntry>>(emptyList())
    val logs: StateFlow<List<AiDebugLogEntry>> = _logs.asStateFlow()

    fun record(entry: AiDebugLogEntry) {
        _logs.value = (listOf(entry) + _logs.value).take(MAX_LOGS)
    }

    fun clear() {
        _logs.value = emptyList()
    }

    fun exportAllAsText(): String {
        val list = _logs.value
        if (list.isEmpty()) return "기록된 AI 디버그 로그가 없습니다."
        return list.joinToString("\n\n") { it.toFormattedText() }
    }

    fun nowTimestamp(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        sdf.timeZone = kstZone
        return sdf.format(Date())
    }

    fun maskApiKey(rawKey: String): String {
        val clean = sanitizeApiKey(rawKey)
        if (clean.isEmpty()) return "미입력 (0자)"
        return if (clean.length <= 10) {
            "${clean.take(2)}*** (${clean.length}자)"
        } else {
            "${clean.take(6)}...${clean.takeLast(4)} (길이 ${clean.length}자)"
        }
    }

    fun sanitizeApiKey(rawKey: String): String {
        var s = rawKey.trim()
        if (s.startsWith("GEMINI_API_KEY=", ignoreCase = true)) {
            s = s.substringAfter("=").trim()
        }
        s = s.trim('"', '\'', ' ', '\t', '\r', '\n')
        return s.replace(Regex("\\s+"), "")
    }
}
