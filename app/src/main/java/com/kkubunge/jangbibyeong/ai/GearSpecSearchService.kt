package com.kkubunge.jangbibyeong.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.kkubunge.jangbibyeong.model.HobbyCategory
import com.kkubunge.jangbibyeong.model.SpecEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.TimeUnit

data class AiGearSpecResult(
    val officialName: String,
    val brand: String,
    val brandCountry: String,
    val categoryId: String,
    val subCategory: String,
    val estimatedPriceWon: Long,
    val specs: List<SpecEntry>,
    val summary: String,
    val usedModel: String = "",
)

class GearSpecSearchService {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * 설정 화면에서 API 키 유효성, 접근 가능한 모델 목록, 실제 응답 생성 여부를 진단하고 로그에 기록한다.
     */
    suspend fun runApiKeyDiagnostics(rawApiKey: String): Result<String> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        val cleanKey = AiDebugLogger.sanitizeApiKey(rawApiKey)
        val maskedKey = AiDebugLogger.maskApiKey(cleanKey)
        val attempts = mutableListOf<AiCallAttemptLog>()

        if (cleanKey.isEmpty()) {
            val msg = "API 키가 비어 있습니다. Gemini API 키를 입력해 주세요."
            AiDebugLogger.record(
                AiDebugLogEntry(
                    id = UUID.randomUUID().toString(),
                    timestamp = AiDebugLogger.nowTimestamp(),
                    actionTitle = "API 키 연결 진단",
                    querySummary = "키 유효성 및 모델 목록 조회",
                    maskedKeyInfo = maskedKey,
                    success = false,
                    totalElapsedMs = 0L,
                    finalDiagnosticMessage = msg,
                ),
            )
            return@withContext Result.failure(IllegalArgumentException(msg))
        }

        // 1. ListModels로 사용 가능한 모델 목록 조회
        val discoveredModels = fetchAvailableModelsFromApi(cleanKey, attempts)
        val testPrompt = """{"status":"OK"} 형식으로만 응답해줘."""

        val callResult = executeWithDetailedFallback(
            prompt = testPrompt,
            base64Jpeg = null,
            apiKey = cleanKey,
            preferGoogleSearch = false,
            attempts = attempts,
            preDiscoveredModels = discoveredModels,
        )

        val totalElapsed = System.currentTimeMillis() - startedAt
        if (callResult != null) {
            val summary = buildString {
                append("✅ 연결 성공! 응답 모델: ${callResult.modelLabel} (${totalElapsed}ms)")
                if (discoveredModels.isNotEmpty()) {
                    append("\n• 이 API 키에서 사용 가능한 모델(${discoveredModels.size}개): ${discoveredModels.take(6).joinToString(", ")}")
                }
            }
            AiDebugLogger.record(
                AiDebugLogEntry(
                    id = UUID.randomUUID().toString(),
                    timestamp = AiDebugLogger.nowTimestamp(),
                    actionTitle = "API 키 연결 진단",
                    querySummary = "모델 목록 조회 + 테스트 응답 생성",
                    maskedKeyInfo = maskedKey,
                    success = true,
                    succeededModel = callResult.modelLabel,
                    totalElapsedMs = totalElapsed,
                    finalDiagnosticMessage = summary,
                    attempts = attempts,
                    rawResponsePreview = callResult.rawText,
                ),
            )
            Result.success(summary)
        } else {
            val failureSummary = summarizeFailureReason(attempts)
            AiDebugLogger.record(
                AiDebugLogEntry(
                    id = UUID.randomUUID().toString(),
                    timestamp = AiDebugLogger.nowTimestamp(),
                    actionTitle = "API 키 연결 진단",
                    querySummary = "모델 목록 조회 + 테스트 응답 생성",
                    maskedKeyInfo = maskedKey,
                    success = false,
                    totalElapsedMs = totalElapsed,
                    finalDiagnosticMessage = failureSummary,
                    attempts = attempts,
                ),
            )
            Result.failure(IllegalStateException(failureSummary))
        }
    }

    /**
     * 장비 이름(텍스트)으로 인터넷 검색 및 AI 분석을 수행해 브랜드, 브랜드 국가, 세부 품목, 시세, 기본 스펙을 가져온다.
     */
    suspend fun searchGearSpecs(
        gearNameQuery: String,
        brandHint: String = "",
        categories: List<HobbyCategory> = HobbyCategory.defaults(),
        apiKey: String,
        preferKoreanNames: Boolean = true,
    ): Result<AiGearSpecResult> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        val cleanKey = AiDebugLogger.sanitizeApiKey(apiKey)
        val maskedKey = AiDebugLogger.maskApiKey(cleanKey)
        val cleanQuery = gearNameQuery.trim()
        val attempts = mutableListOf<AiCallAttemptLog>()

        if (cleanKey.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Google Gemini API 키가 설정되지 않았습니다."))
        }
        if (cleanQuery.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("검색할 장비 이름을 입력해 주세요."))
        }

        val categoryGuide = categories.joinToString(", ") { "${it.id}(${it.name})" }
        val fullTarget = if (brandHint.isNotBlank()) "${brandHint.trim()} $cleanQuery" else cleanQuery

        val prompt = """
            너는 취미 장비(캠핑, 백패킹, 카메라, 렌즈, 자전거, 오디오, 커피 머신/그라인더, 키보드, 낚시, 등산, 골프, 악기 등)의 정확한 제원(스펙)과 브랜드 국적, 출시 정보를 찾아주는 전문 데이터베이스 도우미야.
            사용자가 입력한 장비 이름을 확인해서 정확한 공식 스펙과 해당 브랜드의 나라(국적)를 한국어로 정리해줘.

            검색 대상 장비: "$fullTarget"
            선택 가능한 categoryId 목록: [$categoryGuide]

            ${jsonInstructionBlock(preferKoreanNames)}
        """.trimIndent()

        val callOut = executeWithDetailedFallback(
            prompt = prompt,
            base64Jpeg = null,
            apiKey = cleanKey,
            preferGoogleSearch = true,
            attempts = attempts,
        )

        val totalElapsed = System.currentTimeMillis() - startedAt
        if (callOut == null) {
            val reason = summarizeFailureReason(attempts)
            AiDebugLogger.record(
                AiDebugLogEntry(
                    id = UUID.randomUUID().toString(),
                    timestamp = AiDebugLogger.nowTimestamp(),
                    actionTitle = "장비 이름 스펙 검색",
                    querySummary = fullTarget,
                    maskedKeyInfo = maskedKey,
                    success = false,
                    totalElapsedMs = totalElapsed,
                    finalDiagnosticMessage = reason,
                    attempts = attempts,
                ),
            )
            return@withContext Result.failure(IllegalStateException(reason))
        }

        val parsed = parseGearSpecJson(
            rawText = callOut.rawText,
            fallbackName = cleanQuery,
            categories = categories,
            preferKoreanNames = preferKoreanNames,
        )
        if (parsed == null) {
            val parseErr = "AI 응답은 수신했으나 JSON 스펙 파싱에 실패했습니다. (모델: ${callOut.modelLabel}) [디버그 로그]에서 수신 원문을 확인하세요."
            AiDebugLogger.record(
                AiDebugLogEntry(
                    id = UUID.randomUUID().toString(),
                    timestamp = AiDebugLogger.nowTimestamp(),
                    actionTitle = "장비 이름 스펙 검색",
                    querySummary = fullTarget,
                    maskedKeyInfo = maskedKey,
                    success = false,
                    succeededModel = callOut.modelLabel,
                    totalElapsedMs = totalElapsed,
                    finalDiagnosticMessage = parseErr,
                    attempts = attempts,
                    rawResponsePreview = callOut.rawText,
                ),
            )
            return@withContext Result.failure(IllegalStateException(parseErr))
        }

        val finalResult = parsed.copy(usedModel = callOut.modelLabel)
        AiDebugLogger.record(
            AiDebugLogEntry(
                id = UUID.randomUUID().toString(),
                timestamp = AiDebugLogger.nowTimestamp(),
                actionTitle = "장비 이름 스펙 검색",
                querySummary = fullTarget,
                maskedKeyInfo = maskedKey,
                success = true,
                succeededModel = callOut.modelLabel,
                totalElapsedMs = totalElapsed,
                finalDiagnosticMessage = "'${finalResult.brand} ${finalResult.officialName}' 스펙 ${finalResult.specs.size}개 추출 완료",
                attempts = attempts,
                rawResponsePreview = callOut.rawText,
            ),
        )
        Result.success(finalResult)
    }

    /**
     * 업로드된 장비 사진을 Google Gemini Vision으로 분석하여 제품명, 브랜드, 브랜드 국가, 시세, 기본 스펙을 반환한다.
     */
    suspend fun recognizeGearFromPhotoFile(
        photoFile: File,
        nameHint: String = "",
        categories: List<HobbyCategory> = HobbyCategory.defaults(),
        apiKey: String,
        preferKoreanNames: Boolean = true,
    ): Result<AiGearSpecResult> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        val cleanKey = AiDebugLogger.sanitizeApiKey(apiKey)
        val maskedKey = AiDebugLogger.maskApiKey(cleanKey)
        val attempts = mutableListOf<AiCallAttemptLog>()

        if (cleanKey.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Google Gemini API 키가 설정되지 않았습니다."))
        }
        if (!photoFile.exists()) {
            return@withContext Result.failure(IllegalArgumentException("분석할 사진 파일을 찾을 수 없습니다."))
        }

        val base64Jpeg = encodePhotoFileToBase64Jpeg(photoFile, maxDimension = 1024)
            ?: return@withContext Result.failure(IllegalStateException("사진 이미지를 읽지 못했습니다."))

        val categoryGuide = categories.joinToString(", ") { "${it.id}(${it.name})" }
        val hintBlock = if (nameHint.isNotBlank()) {
            "\n사용자 입력 힌트: \"${nameHint.trim()}\""
        } else {
            ""
        }

        val prompt = """
            너는 취미 장비 사진을 보고 정확한 브랜드와 모델명(제품명), 브랜드 국가, 제원(스펙)을 식별하는 시각 검색 전문가야.
            첨부된 사진 속 장비의 외형 디자인, 브랜드 로고, 각인된 모델명 텍스트, 렌즈 경통 표기, 제품 라벨이나 박스 문구를 정밀하게 읽고 확인해서 제품명과 공식 스펙을 한국어로 정리해줘.$hintBlock

            선택 가능한 categoryId 목록: [$categoryGuide]

            ${jsonInstructionBlock(preferKoreanNames)}
        """.trimIndent()

        val callOut = executeWithDetailedFallback(
            prompt = prompt,
            base64Jpeg = base64Jpeg,
            apiKey = cleanKey,
            preferGoogleSearch = true,
            attempts = attempts,
        )

        val totalElapsed = System.currentTimeMillis() - startedAt
        if (callOut == null) {
            val reason = summarizeFailureReason(attempts)
            AiDebugLogger.record(
                AiDebugLogEntry(
                    id = UUID.randomUUID().toString(),
                    timestamp = AiDebugLogger.nowTimestamp(),
                    actionTitle = "사진 이미지 장비 검색",
                    querySummary = "파일: ${photoFile.name} (힌트: ${nameHint.ifBlank { "없음" }})",
                    maskedKeyInfo = maskedKey,
                    success = false,
                    totalElapsedMs = totalElapsed,
                    finalDiagnosticMessage = reason,
                    attempts = attempts,
                ),
            )
            return@withContext Result.failure(IllegalStateException(reason))
        }

        val parsed = parseGearSpecJson(
            rawText = callOut.rawText,
            fallbackName = nameHint.ifBlank { "인식된 장비" },
            categories = categories,
            preferKoreanNames = preferKoreanNames,
        )
        if (parsed == null) {
            val parseErr = "사진 분석 응답은 수신했으나 JSON 스펙 파싱에 실패했습니다. (모델: ${callOut.modelLabel}) [디버그 로그]에서 원문을 확인하세요."
            AiDebugLogger.record(
                AiDebugLogEntry(
                    id = UUID.randomUUID().toString(),
                    timestamp = AiDebugLogger.nowTimestamp(),
                    actionTitle = "사진 이미지 장비 검색",
                    querySummary = "파일: ${photoFile.name}",
                    maskedKeyInfo = maskedKey,
                    success = false,
                    succeededModel = callOut.modelLabel,
                    totalElapsedMs = totalElapsed,
                    finalDiagnosticMessage = parseErr,
                    attempts = attempts,
                    rawResponsePreview = callOut.rawText,
                ),
            )
            return@withContext Result.failure(IllegalStateException(parseErr))
        }

        val finalResult = parsed.copy(usedModel = callOut.modelLabel)
        AiDebugLogger.record(
            AiDebugLogEntry(
                id = UUID.randomUUID().toString(),
                timestamp = AiDebugLogger.nowTimestamp(),
                actionTitle = "사진 이미지 장비 검색",
                querySummary = "파일: ${photoFile.name}",
                maskedKeyInfo = maskedKey,
                success = true,
                succeededModel = callOut.modelLabel,
                totalElapsedMs = totalElapsed,
                finalDiagnosticMessage = "사진에서 '${finalResult.brand} ${finalResult.officialName}' 식별 및 스펙 ${finalResult.specs.size}개 추출 완료",
                attempts = attempts,
                rawResponsePreview = callOut.rawText,
            ),
        )
        Result.success(finalResult)
    }

    /**
     * 영문으로 적힌 장비 모델명과 브랜드명을 한국에서 통용되는 자연스러운 한글 명칭으로 변환한다.
     * API 키가 없으면 내장 유명 브랜드 한글 사전으로 1차 변환을 수행한다.
     */
    suspend fun translateGearNameToKorean(
        gearName: String,
        brandName: String,
        apiKey: String,
    ): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        val cleanName = gearName.trim()
        val cleanBrand = brandName.trim()
        if (cleanName.isBlank() && cleanBrand.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("변환할 장비 이름이나 브랜드명을 입력해 주세요."))
        }

        val cleanKey = AiDebugLogger.sanitizeApiKey(apiKey)
        if (cleanKey.isEmpty()) {
            val fallbackBrand = localizeBrandFallback(cleanBrand)
            return@withContext if (fallbackBrand != cleanBrand) {
                Result.success(cleanName to fallbackBrand)
            } else {
                Result.failure(IllegalArgumentException("제품명까지 한글로 변환하려면 Gemini API 키를 입력해 주세요."))
            }
        }

        val startedAt = System.currentTimeMillis()
        val maskedKey = AiDebugLogger.maskApiKey(cleanKey)
        val attempts = mutableListOf<AiCallAttemptLog>()

        val prompt = """
            너는 취미 장비(캠핑, 카메라, 자전거, 오디오, 커피, 키보드, 낚시, 골프 등)의 브랜드명과 제품명을 한국에서 통용되는 '한글(영어)' 병기 형식으로 깔끔하게 정리해 주는 도우미야.
            입력된 브랜드명과 장비 모델명을 반드시 '한글(영어)' 형식으로 변환해줘.

            입력 브랜드명: "$cleanBrand"
            입력 장비명: "$cleanName"

            규칙:
            1. 반드시 아래 JSON 형식으로만 응답해 (부연 설명 금지):
            {"brand": "한글(영어) 브랜드명", "name": "한글(영어) 장비 모델명"}
            2. 예시:
               - brand "Snow Peak" 또는 "스노우피크" -> "스노우피크(Snow Peak)"
               - brand "Hilleberg" 또는 "힐레베르그" -> "힐레베르그(Hilleberg)"
               - brand "Sony" 또는 "소니" -> "소니(Sony)"
               - name "Land Breeze Pro.air Duo" -> "랜드브리즈 프로 에어 듀오(Land Breeze Pro.air Duo)"
               - name "Allak 2" -> "알락 2(Allak 2)"
               - name "Chair Zero" -> "체어제로(Chair Zero)"
               - name "FE 24-70mm F2.8 GM II" -> "FE 24-70mm F2.8 GM II" (고유 규격·모델코드뿐이어서 한글 음차가 어색한 경우 원문 유지 가능)
            3. 이미 '한글(영어)' 형식으로 되어 있으면 그대로 유지하고, 입력이 비어 있는 필드는 빈 문자열("")로 반환해.
        """.trimIndent()

        val callOut = executeWithDetailedFallback(
            prompt = prompt,
            base64Jpeg = null,
            apiKey = cleanKey,
            preferGoogleSearch = false,
            attempts = attempts,
        )

        val totalElapsed = System.currentTimeMillis() - startedAt
        if (callOut == null) {
            val fallbackBrand = localizeBrandFallback(cleanBrand)
            val reason = summarizeFailureReason(attempts)
            AiDebugLogger.record(
                AiDebugLogEntry(
                    id = UUID.randomUUID().toString(),
                    timestamp = AiDebugLogger.nowTimestamp(),
                    actionTitle = "장비명·브랜드 한글 변환",
                    querySummary = "$cleanBrand / $cleanName",
                    maskedKeyInfo = maskedKey,
                    success = false,
                    totalElapsedMs = totalElapsed,
                    finalDiagnosticMessage = reason,
                    attempts = attempts,
                ),
            )
            return@withContext if (fallbackBrand != cleanBrand) {
                Result.success(cleanName to fallbackBrand)
            } else {
                Result.failure(IllegalStateException(reason))
            }
        }

        val parsed = parseKoreanNameJson(callOut.rawText, cleanName, cleanBrand)
        if (parsed == null) {
            val err = "한글 변환 응답을 해석하지 못했습니다."
            AiDebugLogger.record(
                AiDebugLogEntry(
                    id = UUID.randomUUID().toString(),
                    timestamp = AiDebugLogger.nowTimestamp(),
                    actionTitle = "장비명·브랜드 한글 변환",
                    querySummary = "$cleanBrand / $cleanName",
                    maskedKeyInfo = maskedKey,
                    success = false,
                    succeededModel = callOut.modelLabel,
                    totalElapsedMs = totalElapsed,
                    finalDiagnosticMessage = err,
                    attempts = attempts,
                    rawResponsePreview = callOut.rawText,
                ),
            )
            return@withContext Result.failure(IllegalStateException(err))
        }

        AiDebugLogger.record(
            AiDebugLogEntry(
                id = UUID.randomUUID().toString(),
                timestamp = AiDebugLogger.nowTimestamp(),
                actionTitle = "장비명·브랜드 한글 변환",
                querySummary = "$cleanBrand / $cleanName",
                maskedKeyInfo = maskedKey,
                success = true,
                succeededModel = callOut.modelLabel,
                totalElapsedMs = totalElapsed,
                finalDiagnosticMessage = "변환 완료: [${parsed.second}] ${parsed.first}",
                attempts = attempts,
                rawResponsePreview = callOut.rawText,
            ),
        )
        Result.success(parsed)
    }

    private data class SuccessfulCallOutput(
        val rawText: String,
        val modelLabel: String,
    )

    private data class EndpointTarget(
        val modelName: String,
        val url: String,
        val sendHeaderKey: Boolean,
    )

    private fun executeWithDetailedFallback(
        prompt: String,
        base64Jpeg: String?,
        apiKey: String,
        preferGoogleSearch: Boolean,
        attempts: MutableList<AiCallAttemptLog>,
        preDiscoveredModels: List<String> = emptyList(),
    ): SuccessfulCallOutput? {
        val candidateModels = LinkedHashSet<String>().apply {
            addAll(preDiscoveredModels)
            addAll(PRIMARY_CANDIDATE_MODELS)
        }.toList()

        // 1단계: 기본 후보 모델들을 순회하되, पहले 표준 JSON 모드로 빠르고 안정적으로 시도하고
        //必要 시 Google Search 그라운딩을 조합한다.
        // 주의: 많은 무료 키와 flash-lite 모델에서 tools: google_search를 넣으면 HTTP 400 에러가 나므로,
        // 먼저 호환성이 가장 높은 표준 호출을 시도하거나, google_search 실패 시 즉시 동일 모델의 일반 모드로 재시도한다.
        val targets = buildTargetsForModels(candidateModels, apiKey)

        for (target in targets) {
            // 만약 google_search 선호이고 google_search 지원 가능성이 높은 메인 flash 모델이면 먼저 google_search 시도
            if (preferGoogleSearch && supportsSearchGroundingLikely(target.modelName)) {
                val searchOut = performSingleCall(
                    target = target,
                    prompt = prompt,
                    base64Jpeg = base64Jpeg,
                    apiKey = apiKey,
                    useGoogleSearch = true,
                    attempts = attempts,
                )
                if (searchOut != null) return searchOut
            }

            // 표준 JSON 생성 모드 시도 (모든 Gemini / Flash-Lite / 무료 티어 키 100% 호환)
            val stdOut = performSingleCall(
                target = target,
                prompt = prompt,
                base64Jpeg = base64Jpeg,
                apiKey = apiKey,
                useGoogleSearch = false,
                attempts = attempts,
            )
            if (stdOut != null) return stdOut

            // 만약 API 키 자체가 잘못되었다면(API_KEY_INVALID / 401) 다른 모델을 더 찌를 필요 없이 즉시 중단하여 빠른 피드백 제공
            val lastAttempt = attempts.lastOrNull()
            if (lastAttempt != null && isFatalAuthError(lastAttempt.httpCode, lastAttempt.detailOrError)) {
                return null
            }
        }

        // 2단계: 만약 위 후보들이 모두 404(모델 이름 불일치)였다면, ListModels API로 이 키에서 실제 열려 있는 모델을 동적으로 조회해 재시도!
        if (preDiscoveredModels.isEmpty() && attempts.all { it.httpCode == 404 }) {
            val dynamicModels = fetchAvailableModelsFromApi(apiKey, attempts)
                .filterNot { it in candidateModels }
            val dynamicTargets = buildTargetsForModels(dynamicModels, apiKey)
            for (target in dynamicTargets) {
                val out = performSingleCall(
                    target = target,
                    prompt = prompt,
                    base64Jpeg = base64Jpeg,
                    apiKey = apiKey,
                    useGoogleSearch = false,
                    attempts = attempts,
                )
                if (out != null) return out
            }
        }

        return null
    }

    private fun performSingleCall(
        target: EndpointTarget,
        prompt: String,
        base64Jpeg: String?,
        apiKey: String,
        useGoogleSearch: Boolean,
        attempts: MutableList<AiCallAttemptLog>,
    ): SuccessfulCallOutput? {
        val stepNo = attempts.size + 1
        val modeLabel = if (useGoogleSearch) "${target.modelName} [검색연동]" else target.modelName
        val bodyJson = buildRequestBody(
            prompt = prompt,
            base64Jpeg = base64Jpeg,
            useGoogleSearch = useGoogleSearch,
        )
        val mediaType = "application/json; charset=utf-8".toMediaType()
        val callStart = System.currentTimeMillis()

        return try {
            val reqBuilder = Request.Builder()
                .url(target.url)
                .post(bodyJson.toRequestBody(mediaType))
            if (target.sendHeaderKey) {
                reqBuilder.header("x-goog-api-key", apiKey)
            }

            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                val elapsed = System.currentTimeMillis() - callStart
                val rawBody = resp.body?.string().orEmpty()

                if (!resp.isSuccessful) {
                    val errDetail = parseGoogleErrorDetail(resp.code, rawBody)
                    attempts += AiCallAttemptLog(
                        stepNumber = stepNo,
                        modelAndMode = modeLabel,
                        httpCode = resp.code,
                        elapsedMs = elapsed,
                        outcome = "HTTP 오류",
                        detailOrError = errDetail,
                    )
                    return null
                }

                val extracted = extractTextFromResponse(rawBody)
                if (extracted.isNullOrBlank()) {
                    val blockReason = extractBlockOrFinishReason(rawBody)
                    attempts += AiCallAttemptLog(
                        stepNumber = stepNo,
                        modelAndMode = modeLabel,
                        httpCode = resp.code,
                        elapsedMs = elapsed,
                        outcome = "빈 응답",
                        detailOrError = "응답 본문에 텍스트 파트가 없습니다. ($blockReason)",
                    )
                    return null
                }

                attempts += AiCallAttemptLog(
                    stepNumber = stepNo,
                    modelAndMode = modeLabel,
                    httpCode = resp.code,
                    elapsedMs = elapsed,
                    outcome = "성공",
                    detailOrError = "응답 텍스트 ${extracted.length}자 수신 완료",
                )
                SuccessfulCallOutput(rawText = extracted, modelLabel = modeLabel)
            }
        } catch (e: Exception) {
            val elapsed = System.currentTimeMillis() - callStart
            attempts += AiCallAttemptLog(
                stepNumber = stepNo,
                modelAndMode = modeLabel,
                httpCode = -1,
                elapsedMs = elapsed,
                outcome = "네트워크 예외",
                detailOrError = "${e.javaClass.simpleName}: ${e.message}",
            )
            null
        }
    }

    /**
     * 사용자의 API 키로 `GET /v1beta/models`를 호출해 실제 `generateContent`를 지원하는 모델 목록을 가져온다.
     */
    private fun fetchAvailableModelsFromApi(
        apiKey: String,
        attempts: MutableList<AiCallAttemptLog>,
    ): List<String> {
        val encodedKey = URLEncoder.encode(apiKey, "UTF-8")
        val url = "https://generativelanguage.googleapis.com/v1beta/models?key=$encodedKey"
        val start = System.currentTimeMillis()
        val stepNo = attempts.size + 1

        return try {
            val req = Request.Builder().url(url).get().build()
            httpClient.newCall(req).execute().use { resp ->
                val elapsed = System.currentTimeMillis() - start
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    attempts += AiCallAttemptLog(
                        stepNumber = stepNo,
                        modelAndMode = "ListModels (사용 가능 모델 조회)",
                        httpCode = resp.code,
                        elapsedMs = elapsed,
                        outcome = "목록 조회 실패",
                        detailOrError = parseGoogleErrorDetail(resp.code, raw),
                    )
                    return emptyList()
                }

                val root = json.parseToJsonElement(raw).jsonObject
                val modelsArr = root["models"] as? JsonArray ?: return emptyList()
                val usable = modelsArr.mapNotNull { el ->
                    val obj = el as? JsonObject ?: return@mapNotNull null
                    val name = obj["name"]?.jsonPrimitive?.content?.removePrefix("models/").orEmpty()
                    val methods = (obj["supportedGenerationMethods"] as? JsonArray)
                        ?.mapNotNull { it.jsonPrimitive.content }
                        .orEmpty()
                    if (
                        "generateContent" in methods &&
                        name.startsWith("gemini", ignoreCase = true) &&
                        !name.contains("embedding", ignoreCase = true) &&
                        !name.contains("tts", ignoreCase = true) &&
                        !name.contains("imagen", ignoreCase = true) &&
                        !name.contains("veo", ignoreCase = true)
                    ) {
                        name
                    } else {
                        null
                    }
                }.sortedWith(
                    compareBy<String> { modelPriorityScore(it) },
                )

                attempts += AiCallAttemptLog(
                    stepNumber = stepNo,
                    modelAndMode = "ListModels (사용 가능 모델 조회)",
                    httpCode = resp.code,
                    elapsedMs = elapsed,
                    outcome = "목록 확인",
                    detailOrError = "발견된 모델 ${usable.size}개: ${usable.take(6).joinToString(", ")}",
                )
                usable
            }
        } catch (e: Exception) {
            val elapsed = System.currentTimeMillis() - start
            attempts += AiCallAttemptLog(
                stepNumber = stepNo,
                modelAndMode = "ListModels (사용 가능 모델 조회)",
                httpCode = -1,
                elapsedMs = elapsed,
                outcome = "네트워크 예외",
                detailOrError = "${e.javaClass.simpleName}: ${e.message}",
            )
            emptyList()
        }
    }

    private fun modelPriorityScore(name: String): Int {
        val lower = name.lowercase()
        return when {
            lower == "gemini-3.1-flash-lite" -> 0
            lower == "gemini-3.5-flash-lite" -> 1
            lower == "gemini-flash-lite-latest" -> 2
            lower.contains("3.8-flash") -> 3
            lower.contains("3.5-flash") -> 4
            lower.contains("flash-lite") -> 5
            lower.contains("flash") -> 6
            lower.contains("pro") -> 7
            else -> 10
        }
    }

    private fun supportsSearchGroundingLikely(modelName: String): Boolean {
        val lower = modelName.lowercase()
        // flash-lite 계열은 무료 키에서 google_search tool 호출 시 400을 반환하는 경우가 많으므로 일반 JSON 모드로 직행해 속도를 높인다.
        return !lower.contains("lite")
    }

    private fun isFatalAuthError(httpCode: Int, detail: String): Boolean {
        if (httpCode == 401) return true
        if (httpCode == 400 && (detail.contains("API_KEY_INVALID", ignoreCase = true) || detail.contains("API key not valid", ignoreCase = true))) {
            return true
        }
        return false
    }

    private fun buildTargetsForModels(models: List<String>, apiKey: String): List<EndpointTarget> {
        val encodedKey = URLEncoder.encode(apiKey, "UTF-8")
        val isVertexExpressKey = apiKey.startsWith("AQ.", ignoreCase = true) ||
            (!apiKey.startsWith("AIza") && apiKey.length > 42)

        val list = mutableListOf<EndpointTarget>()
        for (model in models) {
            if (isVertexExpressKey) {
                list += EndpointTarget(
                    modelName = "$model (VertexExpress)",
                    url = "https://aiplatform.googleapis.com/v1/publishers/google/models/$model:generateContent?key=$encodedKey",
                    sendHeaderKey = false,
                )
                list += EndpointTarget(
                    modelName = model,
                    url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$encodedKey",
                    sendHeaderKey = true,
                )
            } else {
                list += EndpointTarget(
                    modelName = model,
                    url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$encodedKey",
                    sendHeaderKey = true,
                )
            }
        }
        return list
    }

    private fun parseGoogleErrorDetail(httpCode: Int, rawBody: String): String {
        val parsedMsg = runCatching {
            val root = json.parseToJsonElement(rawBody).jsonObject
            val errObj = root["error"] as? JsonObject
            val status = errObj?.get("status")?.jsonPrimitive?.content.orEmpty()
            val message = errObj?.get("message")?.jsonPrimitive?.content.orEmpty()
            listOf(status, message).filter { it.isNotBlank() }.joinToString(" - ")
        }.getOrNull().orEmpty().ifBlank { rawBody.take(240).replace("\n", " ") }

        val friendlyHint = when {
            parsedMsg.contains("API_KEY_INVALID", ignoreCase = true) ||
                parsedMsg.contains("API key not valid", ignoreCase = true) ->
                "👉 [원인] 입력한 Gemini API 키가 올바르지 않습니다. 오타나 앞뒤 공백을 확인해 주세요."
            httpCode == 429 || parsedMsg.contains("RESOURCE_EXHAUSTED", ignoreCase = true) ->
                "👉 [원인] API 무료 호출 할당량(Quota)을 초과했습니다. 잠시 후 다시 시도하거나 다른 키를 사용해 주세요."
            httpCode == 403 || parsedMsg.contains("PERMISSION_DENIED", ignoreCase = true) ->
                "👉 [원인] 해당 API 키에 이 모델 또는 기능 권한이 없습니다."
            httpCode == 404 || parsedMsg.contains("NOT_FOUND", ignoreCase = true) ->
                "👉 [안내] 해당 모델명이 현재 키에서 지원되지 않아 다음 후보 모델로 자동 전환합니다."
            httpCode == 400 ->
                "👉 [원인] 요청 파라미터/도구 미지원 (HTTP 400) — 호환 모드로 자동 재시도합니다."
            else -> ""
        }

        return listOf(parsedMsg, friendlyHint).filter { it.isNotBlank() }.joinToString(" | ")
    }

    private fun extractBlockOrFinishReason(rawBody: String): String {
        return runCatching {
            val root = json.parseToJsonElement(rawBody).jsonObject
            val promptFeedback = root["promptFeedback"]?.jsonObject?.get("blockReason")?.jsonPrimitive?.content
            val finishReason = (root["candidates"] as? JsonArray)
                ?.firstOrNull()?.jsonObject
                ?.get("finishReason")?.jsonPrimitive?.content
            listOfNotNull(
                promptFeedback?.let { "blockReason=$it" },
                finishReason?.let { "finishReason=$it" },
            ).joinToString(", ").ifBlank { rawBody.take(160) }
        }.getOrDefault("원문 길이 ${rawBody.length}자")
    }

    private fun summarizeFailureReason(attempts: List<AiCallAttemptLog>): String {
        if (attempts.isEmpty()) {
            return "요청을 전송하지 못했습니다. 인터넷 연결을 확인해 주세요."
        }
        val authErr = attempts.firstOrNull { isFatalAuthError(it.httpCode, it.detailOrError) }
        if (authErr != null) {
            return "❌ API 키 오류 (HTTP ${authErr.httpCode}): 입력된 Gemini API 키가 유효하지 않습니다. 설정에서 키를 다시 확인해 주세요."
        }
        val quotaErr = attempts.lastOrNull { it.httpCode == 429 }
        if (quotaErr != null) {
            return "❌ 할당량 초과 (HTTP 429): Gemini API 호출 한도를 초과했습니다. 잠시 후 다시 시도해 주세요."
        }
        val netErr = attempts.lastOrNull { it.httpCode == -1 }
        if (netErr != null && attempts.all { it.httpCode == -1 }) {
            return "❌ 네트워크 연결 실패: ${netErr.detailOrError}"
        }
        val last = attempts.last()
        return "❌ 모든 후보 모델(${attempts.size}회) 호출 실패 — 마지막 응답 [${last.modelAndMode}: HTTP ${last.httpCode}] ${last.detailOrError}"
    }

    private fun jsonInstructionBlock(preferKoreanNames: Boolean = true): String {
        val namingRule = if (preferKoreanNames) {
            """
            - officialName과 brand는 반드시 **한글(영어)** 병기 형식으로 작성해줘 (예: brand="스노우피크(Snow Peak)", "소니(Sony)", "힐레베르그(Hilleberg)", "헬리녹스(Helinox)", "시마노(Shimano)" / officialName="랜드브리즈 프로 에어(Land Breeze Pro.air)", "알락 2(Allak 2)", "체어제로(Chair Zero)"). 단, 모델 코드·숫자 규격만 있는 경우(예: FE 24-70mm F2.8 GM II)는 그대로 표기해도 좋아.
            """.trimIndent()
        } else {
            """
            - officialName과 brand는 공식 모델명/브랜드명으로 작성해줘.
            """.trimIndent()
        }
        return """
        규칙:
        1. 반드시 아래 JSON 형식으로만 응답해 (마크다운이나 다른 부연 설명 없이 순수 JSON 객체만 출력):
        {
          "officialName": "한글(영어) 공식 모델명 (브랜드 제외, 예: 알락 2(Allak 2), 랜드브리즈 프로 에어(Land Breeze Pro.air))",
          "brand": "한글(영어) 브랜드명 (예: 힐레베르그(Hilleberg), 스노우피크(Snow Peak), 소니(Sony))",
          "brandCountry": "국기 이모지 + 브랜드 본사/기원 국가명 (예: 🇸🇪 스웨덴, 🇯🇵 일본, 🇰🇷 대한민국, 🇺🇸 미국, 🇬🇧 영국, 🇩🇪 독일)",
          "categoryId": "위 목록 중 가장 알맞은 categoryId 문자열 1개",
          "subCategory": "세부 품목 분류 (예: 백패킹 텐트, 표준 줌렌즈, 전동 그라인더, 로드바이크)",
          "estimatedPriceWon": 1500000,
          "specs": [
            {"key": "브랜드 국가", "value": "🇸🇪 스웨덴"},
            {"key": "무게", "value": "3.3kg (패킹 기준)"},
            {"key": "크기/규격", "value": "225 x 130 x 105cm"},
            {"key": "소재/재질", "value": "Kerlon 1200"}
          ],
          "summary": "이 장비의 핵심 특징과 포지션을 1~2문장으로 요약"
        }
        $namingRule
        2. specs 배열의 첫 번째 항목에는 반드시 {"key": "브랜드 국가", "value": "국기이모지 국가명"}을 포함하고, 이어서 해당 장비 품목에서 가장 중요한 실제 스펙(무게, 크기/치수, 재질/소재, 용량, 마운트/규격, 출력/배터리 등)을 총 5~9개 항목으로 구체적인 수치와 단위를 포함해 작성해줘.
        3. estimatedPriceWon은 한국 원화(KRW) 기준 신품 출시가 또는 대표 시세를 정수(숫자)로 적고, 알 수 없으면 0으로 적어줘.
    """.trimIndent()
    }

    internal fun buildRequestBody(
        prompt: String,
        base64Jpeg: String? = null,
        useGoogleSearch: Boolean,
    ): String {
        return buildJsonObject {
            put(
                "contents",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("role", "user")
                            put(
                                "parts",
                                buildJsonArray {
                                    if (!base64Jpeg.isNullOrBlank()) {
                                        add(
                                            buildJsonObject {
                                                put(
                                                    "inlineData",
                                                    buildJsonObject {
                                                        put("mimeType", "image/jpeg")
                                                        put("data", base64Jpeg)
                                                    },
                                                )
                                            },
                                        )
                                    }
                                    add(buildJsonObject { put("text", prompt) })
                                },
                            )
                        },
                    )
                },
            )
            if (useGoogleSearch) {
                put(
                    "tools",
                    buildJsonArray {
                        add(
                            buildJsonObject {
                                put("google_search", buildJsonObject {})
                            },
                        )
                    },
                )
            }
            put(
                "generationConfig",
                buildJsonObject {
                    if (!useGoogleSearch) {
                        put("responseMimeType", "application/json")
                    }
                    put("temperature", 0.1)
                },
            )
        }.toString()
    }

    private fun encodePhotoFileToBase64Jpeg(photoFile: File, maxDimension: Int): String? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(photoFile.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

            var sampleSize = 1
            while (
                bounds.outWidth / sampleSize > maxDimension * 2 ||
                bounds.outHeight / sampleSize > maxDimension * 2
            ) {
                sampleSize *= 2
            }

            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = BitmapFactory.decodeFile(photoFile.absolutePath, opts) ?: return@runCatching null

            val ratio = minOf(
                maxDimension.toFloat() / decoded.width.toFloat(),
                maxDimension.toFloat() / decoded.height.toFloat(),
                1f,
            )
            val finalBmp = if (ratio < 1f) {
                val targetW = (decoded.width * ratio).toInt().coerceAtLeast(1)
                val targetH = (decoded.height * ratio).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else {
                decoded
            }

            val out = ByteArrayOutputStream()
            finalBmp.compress(Bitmap.CompressFormat.JPEG, 84, out)
            finalBmp.recycle()
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }.getOrNull()
    }

    private fun extractTextFromResponse(responseBody: String): String? {
        return runCatching {
            val root = json.parseToJsonElement(responseBody).jsonObject
            val candidates = root["candidates"] as? JsonArray ?: return null
            val first = candidates.firstOrNull() as? JsonObject ?: return null
            val content = first["content"] as? JsonObject ?: return null
            val parts = content["parts"] as? JsonArray ?: return null
            parts.mapNotNull { part ->
                (part as? JsonObject)?.get("text")?.jsonPrimitive?.content
            }.joinToString("\n").takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    companion object {
        const val SPEC_KEY_BRAND_COUNTRY = "브랜드 국가"

        // 사용자의 다른 프로젝트들에서 검증된 최신 활성 모델 우선순위 목록
        val PRIMARY_CANDIDATE_MODELS = listOf(
            "gemini-3.1-flash-lite",
            "gemini-3.5-flash-lite",
            "gemini-flash-lite-latest",
            "gemini-3.8-flash",
            "gemini-3.5-flash",
            "gemini-flash-latest",
            "gemini-4-hydrogen",
            "gemini-2.5-flash",
            "gemini-2.0-flash",
        )

        fun findBrandCountry(specs: List<SpecEntry>): String? {
            return specs.firstOrNull {
                it.key == SPEC_KEY_BRAND_COUNTRY ||
                    it.key.contains("브랜드 국가") ||
                    it.key.contains("브랜드 국적") ||
                    it.key.contains("제조국")
            }?.value?.takeIf { it.isNotBlank() }
        }

        private val FLAG_EMOJI_REGEX = Regex("""\uD83C[\uDDE6-\uDDFF]\uD83C[\uDDE6-\uDDFF]""")

        private val COUNTRY_NAME_TO_FLAG = mapOf(
            "한국" to "🇰🇷",
            "대한민국" to "🇰🇷",
            "korea" to "🇰🇷",
            "일본" to "🇯🇵",
            "japan" to "🇯🇵",
            "미국" to "🇺🇸",
            "usa" to "🇺🇸",
            "스웨덴" to "🇸🇪",
            "sweden" to "🇸🇪",
            "영국" to "🇬🇧",
            "uk" to "🇬🇧",
            "독일" to "🇩🇪",
            "germany" to "🇩🇪",
            "프랑스" to "🇫🇷",
            "france" to "🇫🇷",
            "이탈리아" to "🇮🇹",
            "italy" to "🇮🇹",
            "스위스" to "🇨🇭",
            "switzerland" to "🇨🇭",
            "캐나다" to "🇨🇦",
            "canada" to "🇨🇦",
            "중국" to "🇨🇳",
            "china" to "🇨🇳",
            "대만" to "🇹🇼",
            "taiwan" to "🇹🇼",
            "노르웨이" to "🇳🇴",
            "norway" to "🇳🇴",
            "덴마크" to "🇩🇰",
            "denmark" to "🇩🇰",
            "호주" to "🇦🇺",
            "australia" to "🇦🇺",
            "네덜란드" to "🇳🇱",
            "netherlands" to "🇳🇱",
            "오스트리아" to "🇦🇹",
            "스페인" to "🇪🇸",
            "핀란드" to "🇫🇮",
        )

        /**
         * "🇯🇵 일본", "🇸🇪 스웨덴", "대한민국" 등에서 국기 이모지만 추출해 반환한다.
         */
        fun extractCountryFlagEmoji(rawCountry: String?): String {
            val trimmed = rawCountry?.trim().orEmpty()
            if (trimmed.isEmpty()) return ""
            FLAG_EMOJI_REGEX.find(trimmed)?.value?.let { return it }
            val lower = trimmed.lowercase()
            return COUNTRY_NAME_TO_FLAG.entries.firstOrNull { (k, _) ->
                lower.contains(k)
            }?.value.orEmpty()
        }

        private val BRAND_KO_MAP = mapOf(
            "snow peak" to "스노우피크",
            "snowpeak" to "스노우피크",
            "hilleberg" to "힐레베르그",
            "helinox" to "헬리녹스",
            "coleman" to "콜맨",
            "nordisk" to "노르디스크",
            "msr" to "엠에스알(MSR)",
            "nemo" to "니모",
            "big agnes" to "빅아그네스",
            "therm-a-rest" to "써머레스트",
            "montbell" to "몽벨",
            "mont-bell" to "몽벨",
            "patagonia" to "파타고니아",
            "arc'teryx" to "아크테릭스",
            "arcteryx" to "아크테릭스",
            "fjallraven" to "피엘라벤",
            "zpacks" to "지팩스",
            "stanley" to "스탠리",
            "yeti" to "예티",
            "sony" to "소니",
            "canon" to "캐논",
            "nikon" to "니콘",
            "fujifilm" to "후지필름",
            "leica" to "라이카",
            "sigma" to "시그마",
            "tamron" to "탐론",
            "dji" to "디제이아이(DJI)",
            "gopro" to "고프로",
            "shimano" to "시마노",
            "sram" to "스램",
            "brompton" to "브롬톤",
            "specialized" to "스페셜라이즈드",
            "trek" to "트렉",
            "cannondale" to "캐논데일",
            "garmin" to "가민",
            "niche" to "니체",
            "fellow" to "펠로우",
            "breville" to "브레빌",
            "la marzocco" to "라마르조꼬",
            "comandante" to "코만단테",
            "timemore" to "타임모어",
            "hario" to "하리오",
            "bose" to "보스",
            "sennheiser" to "젠하이저",
            "apple" to "애플",
            "shure" to "슈어",
            "daiwa" to "다이와",
            "titleist" to "타이틀리스트",
            "taylormade" to "테일러메이드",
            "callaway" to "캘러웨이",
            "ping" to "핑",
            "keychron" to "키크론",
            "logitech" to "로지텍",
            "mode designs" to "모드 디자인",
        )

        fun localizeBrandFallback(rawBrand: String): String {
            val trimmed = rawBrand.trim()
            if (trimmed.isEmpty()) return trimmed
            // 이미 한글과 영문이 함께 병기되어 있으면 그대로 유지
            val hasKo = trimmed.any { it in '\uAC00'..'\uD7A3' }
            val hasEn = trimmed.any { it in 'A'..'Z' || it in 'a'..'z' }
            if (hasKo && hasEn) return trimmed
            if (!hasKo) {
                val ko = BRAND_KO_MAP[trimmed.lowercase()] ?: return trimmed
                return if (ko.contains("(")) ko else "$ko($trimmed)"
            }
            return trimmed
        }

        internal fun parseKoreanNameJson(
            rawText: String,
            fallbackName: String,
            fallbackBrand: String,
        ): Pair<String, String>? {
            val trimmed = rawText.trim()
            val start = trimmed.indexOf('{')
            val end = trimmed.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            return runCatching {
                val parser = Json { ignoreUnknownKeys = true }
                val obj = parser.parseToJsonElement(trimmed.substring(start, end + 1)).jsonObject
                val koName = obj["name"]?.jsonPrimitive?.content?.trim().orEmpty().ifBlank { fallbackName }
                val koBrandRaw = obj["brand"]?.jsonPrimitive?.content?.trim().orEmpty().ifBlank { fallbackBrand }
                koName to localizeBrandFallback(koBrandRaw)
            }.getOrNull()
        }

        internal fun parseGearSpecJson(
            rawText: String,
            fallbackName: String,
            categories: List<HobbyCategory> = HobbyCategory.defaults(),
            preferKoreanNames: Boolean = true,
        ): AiGearSpecResult? {
            val trimmed = rawText.trim()
            val start = trimmed.indexOf('{')
            val end = trimmed.lastIndexOf('}')
            if (start < 0 || end <= start) return null

            return runCatching {
                val parser = Json { ignoreUnknownKeys = true }
                val obj = parser.parseToJsonElement(trimmed.substring(start, end + 1)).jsonObject

                val officialName = obj["officialName"]?.jsonPrimitive?.content?.trim()
                    .takeUnless { it.isNullOrBlank() } ?: fallbackName
                val rawBrand = obj["brand"]?.jsonPrimitive?.content?.trim().orEmpty()
                val brand = if (preferKoreanNames) localizeBrandFallback(rawBrand) else rawBrand
                val rawBrandCountry = obj["brandCountry"]?.jsonPrimitive?.content?.trim().orEmpty()
                val rawCatId = obj["categoryId"]?.jsonPrimitive?.content?.trim().orEmpty()
                val validCatId = categories.firstOrNull { it.id.equals(rawCatId, ignoreCase = true) }?.id
                    ?: categories.firstOrNull()?.id
                    ?: "etc"
                val subCategory = obj["subCategory"]?.jsonPrimitive?.content?.trim().orEmpty()

                val priceRaw = obj["estimatedPriceWon"]?.jsonPrimitive?.content?.trim().orEmpty()
                val estimatedPriceWon = priceRaw.filter { it.isDigit() }.toLongOrNull() ?: 0L

                val parsedSpecs = obj["specs"]?.jsonArray?.mapNotNull { el ->
                    val sObj = el as? JsonObject ?: return@mapNotNull null
                    val k = sObj["key"]?.jsonPrimitive?.content?.trim().orEmpty()
                    val v = sObj["value"]?.jsonPrimitive?.content?.trim().orEmpty()
                    if (k.isNotBlank() && v.isNotBlank()) SpecEntry(k, v) else null
                }.orEmpty().toMutableList()

                val countryFromSpecs = findBrandCountry(parsedSpecs)
                val resolvedCountry = rawBrandCountry.ifBlank { countryFromSpecs.orEmpty() }
                if (resolvedCountry.isNotBlank()) {
                    parsedSpecs.removeAll {
                        it.key == SPEC_KEY_BRAND_COUNTRY ||
                            it.key.contains("브랜드 국가") ||
                            it.key.contains("브랜드 국적")
                    }
                    parsedSpecs.add(0, SpecEntry(SPEC_KEY_BRAND_COUNTRY, resolvedCountry))
                }

                val summary = obj["summary"]?.jsonPrimitive?.content?.trim().orEmpty()

                if (parsedSpecs.isEmpty() && brand.isBlank() && subCategory.isBlank()) {
                    null
                } else {
                    AiGearSpecResult(
                        officialName = officialName,
                        brand = brand,
                        brandCountry = resolvedCountry,
                        categoryId = validCatId,
                        subCategory = subCategory,
                        estimatedPriceWon = estimatedPriceWon,
                        specs = parsedSpecs,
                        summary = summary,
                    )
                }
            }.getOrNull()
        }
    }
}
