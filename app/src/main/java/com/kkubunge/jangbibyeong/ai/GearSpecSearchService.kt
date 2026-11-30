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
)

class GearSpecSearchService {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(75, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * 장비 이름(텍스트)으로 인터넷 검색을 수행해 브랜드, 브랜드 국가, 세부 품목, 시세, 기본 스펙을 가져온다.
     */
    suspend fun searchGearSpecs(
        gearNameQuery: String,
        brandHint: String = "",
        categories: List<HobbyCategory> = HobbyCategory.defaults(),
        apiKey: String,
    ): Result<AiGearSpecResult> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanKey = apiKey.trim()
            if (cleanKey.isEmpty()) {
                throw IllegalArgumentException("Google Gemini API 키가 설정되지 않았습니다.")
            }
            val cleanQuery = gearNameQuery.trim()
            if (cleanQuery.isEmpty()) {
                throw IllegalArgumentException("검색할 장비 이름을 입력해 주세요.")
            }

            val categoryGuide = categories.joinToString(", ") { "${it.id}(${it.name})" }
            val fullTarget = if (brandHint.isNotBlank()) "${brandHint.trim()} $cleanQuery" else cleanQuery

            val prompt = """
                너는 취미 장비(캠핑, 백패킹, 카메라, 렌즈, 자전거, 오디오, 커피 머신/그라인더, 키보드, 낚시, 등산, 골프, 악기 등)의 정확한 제원(스펙)과 브랜드 국적, 출시 정보를 찾아주는 전문 데이터베이스 도우미야.
                사용자가 입력한 장비 이름을 인터넷 검색으로 확인해서 정확한 공식 스펙과 해당 브랜드의 나라(국적)를 한국어로 정리해줘.

                검색 대상 장비: "$fullTarget"
                선택 가능한 categoryId 목록: [$categoryGuide]

                ${jsonInstructionBlock()}
            """.trimIndent()

            // 1차: Google Search 실시간 인터넷 검색 그라운딩 활성화 호출
            val searchAnchoredRaw = callGeminiWithFallback(
                prompt = prompt,
                base64Jpeg = null,
                apiKey = cleanKey,
                useGoogleSearch = true,
            )
            if (!searchAnchoredRaw.isNullOrBlank()) {
                parseGearSpecJson(searchAnchoredRaw, cleanQuery, categories)?.let {
                    return@runCatching it
                }
            }

            // 2차 폴백: 표준 JSON 모드로 재시도
            val standardRaw = callGeminiWithFallback(
                prompt = prompt,
                base64Jpeg = null,
                apiKey = cleanKey,
                useGoogleSearch = false,
            ) ?: throw IllegalStateException("Google AI 응답을 받지 못했습니다. API 키와 네트워크 상태를 확인해 주세요.")

            parseGearSpecJson(standardRaw, cleanQuery, categories)
                ?: throw IllegalStateException("장비 스펙 응답을 해석하지 못했습니다. 장비명을 조금 더 구체적으로 입력해 보세요.")
        }
    }

    /**
     * 업로드된 장비 사진(외형, 로고, 제품 라벨, 박스, 각인 등)을 Google Gemini Vision + Google Search로 분석하여
     * 제품명(모델명), 브랜드, 브랜드 국가, 카테고리, 시세, 기본 스펙을 자동으로 식별해 반환한다.
     */
    suspend fun recognizeGearFromPhotoFile(
        photoFile: File,
        nameHint: String = "",
        categories: List<HobbyCategory> = HobbyCategory.defaults(),
        apiKey: String,
    ): Result<AiGearSpecResult> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanKey = apiKey.trim()
            if (cleanKey.isEmpty()) {
                throw IllegalArgumentException("Google Gemini API 키가 설정되지 않았습니다.")
            }
            if (!photoFile.exists()) {
                throw IllegalArgumentException("분석할 사진 파일을 찾을 수 없습니다.")
            }

            val base64Jpeg = encodePhotoFileToBase64Jpeg(photoFile, maxDimension = 1024)
                ?: throw IllegalStateException("사진 이미지를 읽지 못했습니다.")

            val categoryGuide = categories.joinToString(", ") { "${it.id}(${it.name})" }
            val hintBlock = if (nameHint.isNotBlank()) {
                "\n사용자 입력 힌트: \"${nameHint.trim()}\""
            } else {
                ""
            }

            val prompt = """
                너는 취미 장비 사진을 보고 정확한 브랜드와 모델명(제품명), 브랜드 국가, 제원(스펙)을 식별하는 시각 검색 전문가야.
                첨부된 사진 속 장비의 외형 디자인, 브랜드 로고, 각인된 모델명 텍스트, 렌즈 경통 표기, 제품 라벨이나 박스 문구를 정밀하게 읽고 인터넷 검색으로 확인해서 제품명과 공식 스펙을 한국어로 정리해줘.$hintBlock

                선택 가능한 categoryId 목록: [$categoryGuide]

                ${jsonInstructionBlock()}
            """.trimIndent()

            // 1차: 이미지 + Google Search 그라운딩 결합 호출
            val searchAnchoredRaw = callGeminiWithFallback(
                prompt = prompt,
                base64Jpeg = base64Jpeg,
                apiKey = cleanKey,
                useGoogleSearch = true,
            )
            if (!searchAnchoredRaw.isNullOrBlank()) {
                parseGearSpecJson(searchAnchoredRaw, nameHint.ifBlank { "인식된 장비" }, categories)?.let {
                    return@runCatching it
                }
            }

            // 2차 폴백: 이미지 + 표준 JSON 응답 모드 호출
            val standardRaw = callGeminiWithFallback(
                prompt = prompt,
                base64Jpeg = base64Jpeg,
                apiKey = cleanKey,
                useGoogleSearch = false,
            ) ?: throw IllegalStateException("사진에서 장비 정보를 인식하지 못했습니다. API 키와 네트워크 상태를 확인해 주세요.")

            parseGearSpecJson(standardRaw, nameHint.ifBlank { "인식된 장비" }, categories)
                ?: throw IllegalStateException("사진 속 장비의 모델명을 특정하지 못했습니다. 로고나 전체 형태가 잘 보이는 사진으로 다시 시도해 보세요.")
        }
    }

    private fun jsonInstructionBlock(): String = """
        규칙:
        1. 반드시 아래 JSON 형식으로만 응답해 (마크다운이나 다른 부연 설명 없이 순수 JSON 객체만 출력):
        {
          "officialName": "공식 모델명 (브랜드 제외, 예: 알락 2 (Allak 2), FE 24-70mm F2.8 GM II)",
          "brand": "브랜드/제조사명 (예: 힐레베르그, Sony, 시마노)",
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
        2. specs 배열의 첫 번째 항목에는 반드시 {"key": "브랜드 국가", "value": "국기이모지 국가명"}을 포함하고, 이어서 해당 장비 품목에서 가장 중요한 실제 스펙(무게, 크기/치수, 재질/소재, 용량, 마운트/규격, 출력/배터리 등)을 총 5~9개 항목으로 구체적인 수치와 단위를 포함해 작성해줘.
        3. estimatedPriceWon은 한국 원화(KRW) 기준 신품 출시가 또는 대표 시세를 정수(숫자)로 적고, 알 수 없으면 0으로 적어줘.
    """.trimIndent()

    private fun callGeminiWithFallback(
        prompt: String,
        base64Jpeg: String?,
        apiKey: String,
        useGoogleSearch: Boolean,
    ): String? {
        val bodyJson = buildRequestBody(
            prompt = prompt,
            base64Jpeg = base64Jpeg,
            useGoogleSearch = useGoogleSearch,
        )
        val mediaType = "application/json; charset=utf-8".toMediaType()

        for (url in resolveEndpoints(apiKey)) {
            val text = runCatching {
                val req = Request.Builder()
                    .url(url)
                    .header("x-goog-api-key", apiKey)
                    .post(bodyJson.toRequestBody(mediaType))
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val raw = resp.body?.string() ?: return@use null
                    extractTextFromResponse(raw)
                }
            }.getOrNull()
            if (!text.isNullOrBlank()) return text
        }
        return null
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
                                                    "inline_data",
                                                    buildJsonObject {
                                                        put("mime_type", "image/jpeg")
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

        fun findBrandCountry(specs: List<SpecEntry>): String? {
            return specs.firstOrNull {
                it.key == SPEC_KEY_BRAND_COUNTRY ||
                    it.key.contains("브랜드 국가") ||
                    it.key.contains("브랜드 국적") ||
                    it.key.contains("제조국")
            }?.value?.takeIf { it.isNotBlank() }
        }

        internal fun resolveEndpoints(apiKey: String): List<String> {
            val cleanKey = apiKey.trim()
            if (cleanKey.isEmpty()) return emptyList()
            val encodedKey = URLEncoder.encode(cleanKey, "UTF-8")
            return listOf(
                "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$encodedKey",
                "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent?key=$encodedKey",
                "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent?key=$encodedKey",
                "https://generativelanguage.googleapis.com/v1beta/models/gemini-4-hydrogen:generateContent?key=$encodedKey",
                "https://aiplatform.googleapis.com/v1/publishers/google/models/gemini-2.5-flash:generateContent?key=$encodedKey",
            )
        }

        internal fun parseGearSpecJson(
            rawText: String,
            fallbackName: String,
            categories: List<HobbyCategory> = HobbyCategory.defaults(),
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
                val brand = obj["brand"]?.jsonPrimitive?.content?.trim().orEmpty()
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

                // brandCountry 필드가 있으면 스펙의 첫 번째 항목("브랜드 국가")으로 반드시 포함시킨다.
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
