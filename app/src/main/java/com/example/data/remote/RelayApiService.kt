package com.example.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class OAuthExchangeRequest(
    val code: String,
    @Json(name = "code_verifier") val codeVerifier: String,
    val state: String,
    @Json(name = "redirect_uri") val redirectUri: String
)

@JsonClass(generateAdapter = true)
data class OAuthExchangeResponse(
    @Json(name = "session_token") val sessionToken: String,
    val username: String,
    @Json(name = "avatar_url") val avatarUrl: String? = null,
    @Json(name = "installation_id") val installationId: String? = null
)

@JsonClass(generateAdapter = true)
data class RelayRepoDto(
    @Json(name = "full_name") val fullName: String,
    @Json(name = "default_branch") val defaultBranch: String = "main",
    val private: Boolean = true,
    @Json(name = "html_url") val htmlUrl: String
)

@JsonClass(generateAdapter = true)
data class EnsureRepoRequest(
    val name: String,
    val private: Boolean = true,
    val description: String = "Android app built via AI-BUILD"
)

@JsonClass(generateAdapter = true)
data class TreeFilePayload(
    val path: String,
    val content: String,
    val mode: String = "100644"
)

@JsonClass(generateAdapter = true)
data class PushTreeRequest(
    val branch: String = "main",
    @Json(name = "commit_message") val commitMessage: String,
    val files: List<TreeFilePayload>
)

@JsonClass(generateAdapter = true)
data class PushTreeResponse(
    @Json(name = "commit_sha") val commitSha: String,
    val branch: String
)

@JsonClass(generateAdapter = true)
data class DispatchWorkflowRequest(
    val ref: String = "main",
    @Json(name = "build_variant") val buildVariant: String,
    @Json(name = "release_tag") val releaseTag: String? = null,
    @Json(name = "create_release") val createRelease: Boolean = true
)

@JsonClass(generateAdapter = true)
data class DispatchWorkflowResponse(
    @Json(name = "run_id") val runId: Long,
    @Json(name = "run_number") val runNumber: Int,
    @Json(name = "html_url") val htmlUrl: String? = null
)

@JsonClass(generateAdapter = true)
data class WorkflowStepDto(
    val number: Int,
    val name: String,
    val status: String,
    val conclusion: String? = null
)

@JsonClass(generateAdapter = true)
data class WorkflowRunDto(
    val id: Long,
    @Json(name = "run_number") val runNumber: Int,
    val status: String,
    val conclusion: String? = null,
    @Json(name = "head_sha") val headSha: String,
    @Json(name = "head_branch") val headBranch: String,
    @Json(name = "html_url") val htmlUrl: String? = null,
    @Json(name = "created_at") val createdAt: String,
    val steps: List<WorkflowStepDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class ReleaseAssetDto(
    val id: Long,
    val tag: String,
    @Json(name = "apk_file_name") val apkFileName: String,
    val variant: String = "debug",
    @Json(name = "size_bytes") val sizeBytes: Long,
    val sha256: String,
    @Json(name = "published_at") val publishedAt: String,
    @Json(name = "download_url") val downloadUrl: String,
    val notes: String = ""
)

interface RelayApiService {
    @POST("v1/auth/github/exchange")
    suspend fun exchangeOAuthCode(@Body body: OAuthExchangeRequest): Response<OAuthExchangeResponse>

    @DELETE("v1/auth/session")
    suspend fun revokeSession(): Response<Unit>

    @GET("v1/repos")
    suspend fun listRepositories(): Response<List<RelayRepoDto>>

    @POST("v1/repos/ensure")
    suspend fun ensureRepository(@Body body: EnsureRepoRequest): Response<RelayRepoDto>

    @POST("v1/repos/{owner}/{repo}/push-tree")
    suspend fun pushTree(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Body body: PushTreeRequest
    ): Response<PushTreeResponse>

    @POST("v1/repos/{owner}/{repo}/dispatch")
    suspend fun dispatchBuild(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Body body: DispatchWorkflowRequest
    ): Response<DispatchWorkflowResponse>

    @GET("v1/repos/{owner}/{repo}/runs")
    suspend fun listWorkflowRuns(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Query("per_page") perPage: Int = 20
    ): Response<List<WorkflowRunDto>>

    @Streaming
    @GET("v1/repos/{owner}/{repo}/runs/{runId}/logs")
    suspend fun streamRunLogs(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("runId") runId: Long
    ): Response<ResponseBody>

    @GET("v1/repos/{owner}/{repo}/releases")
    suspend fun listReleases(
        @Path("owner") owner: String,
        @Path("repo") repo: String
    ): Response<List<ReleaseAssetDto>>
}

data class RateLimitSnapshot(
    val remaining: Int?,
    val resetEpochSec: Long?
)

class RelayApiClient(
    private val baseUrlProvider: () -> String,
    private val sessionTokenProvider: () -> String?,
    private val onRateLimitUpdated: (RateLimitSnapshot) -> Unit = {}
) {
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val authAndRateInterceptor = Interceptor { chain ->
        val original = chain.request()
        val token = sessionTokenProvider()
        val reqBuilder = original.newBuilder()
            .header("Accept", "application/json")
        if (!token.isNullOrBlank()) {
            reqBuilder.header("Authorization", "Bearer $token")
        }
        val response = chain.proceed(reqBuilder.build())
        val remaining = response.header("X-RateLimit-Remaining")?.toIntOrNull()
        val reset = response.header("X-RateLimit-Reset")?.toLongOrNull()
        if (remaining != null || reset != null) {
            onRateLimitUpdated(RateLimitSnapshot(remaining, reset))
        }
        response
    }

    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(authAndRateInterceptor)
        .addInterceptor(
            HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BASIC
                redactHeader("Authorization")
            }
        )
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    fun serviceOrNull(): RelayApiService? {
        val raw = baseUrlProvider().trim()
        if (!OAuthPkceHelper.isSafeHttpsUrl(raw)) return null
        val normalized = if (raw.endsWith("/")) raw else "$raw/"
        return Retrofit.Builder()
            .baseUrl(normalized)
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(RelayApiService::class.java)
    }
}
