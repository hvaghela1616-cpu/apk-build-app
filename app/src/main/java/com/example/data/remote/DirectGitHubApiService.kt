package com.example.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.GET
import retrofit2.http.Headers
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

// ---- Direct GitHub REST API v3 DTOs ----

@JsonClass(generateAdapter = true)
data class GitHubUserDto(
    val login: String,
    @Json(name = "avatar_url") val avatarUrl: String? = null
)

@JsonClass(generateAdapter = true)
data class GitHubRepoDto(
    val name: String,
    @Json(name = "full_name") val fullName: String,
    @Json(name = "default_branch") val defaultBranch: String? = "main",
    val private: Boolean = false,
    @Json(name = "html_url") val htmlUrl: String
)

@JsonClass(generateAdapter = true)
data class GitHubCreateRepoRequest(
    val name: String,
    val private: Boolean = true,
    val description: String = "Android app built via AI-BUILD",
    @Json(name = "auto_init") val autoInit: Boolean = true
)

@JsonClass(generateAdapter = true)
data class GitHubContentPutRequest(
    val message: String,
    val content: String, // base64
    val branch: String? = null,
    val sha: String? = null
)

@JsonClass(generateAdapter = true)
data class GitHubRefObjectDto(
    val sha: String
)

@JsonClass(generateAdapter = true)
data class GitHubRefDto(
    val ref: String,
    @Json(name = "object") val obj: GitHubRefObjectDto
)

@JsonClass(generateAdapter = true)
data class GitHubCommitDetailDto(
    val sha: String,
    val tree: GitHubRefObjectDto
)

@JsonClass(generateAdapter = true)
data class GitHubCreateBlobRequest(
    val content: String,
    val encoding: String = "utf-8"
)

@JsonClass(generateAdapter = true)
data class GitHubShaResponseDto(
    val sha: String
)

@JsonClass(generateAdapter = true)
data class GitHubTreeEntryRequest(
    val path: String,
    val mode: String = "100644",
    val type: String = "blob",
    val sha: String
)

@JsonClass(generateAdapter = true)
data class GitHubCreateTreeRequest(
    @Json(name = "base_tree") val baseTree: String,
    val tree: List<GitHubTreeEntryRequest>
)

@JsonClass(generateAdapter = true)
data class GitHubCreateCommitRequest(
    val message: String,
    val tree: String,
    val parents: List<String>
)

@JsonClass(generateAdapter = true)
data class GitHubUpdateRefRequest(
    val sha: String,
    val force: Boolean = false
)

@JsonClass(generateAdapter = true)
data class GitHubWorkflowDispatchRequest(
    val ref: String = "main",
    val inputs: Map<String, String>
)

@JsonClass(generateAdapter = true)
data class GitHubActionsRunsResponseDto(
    @Json(name = "workflow_runs") val workflowRuns: List<GitHubActionsRunDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class GitHubActionsRunDto(
    val id: Long,
    @Json(name = "run_number") val runNumber: Int,
    val status: String,
    val conclusion: String? = null,
    @Json(name = "head_sha") val headSha: String = "",
    @Json(name = "head_branch") val headBranch: String = "main",
    @Json(name = "html_url") val htmlUrl: String? = null,
    @Json(name = "created_at") val createdAt: String = ""
)

@JsonClass(generateAdapter = true)
data class GitHubJobsResponseDto(
    val jobs: List<GitHubJobDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class GitHubJobDto(
    val name: String,
    val status: String,
    val conclusion: String? = null,
    val steps: List<GitHubJobStepDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class GitHubJobStepDto(
    val number: Int,
    val name: String,
    val status: String,
    val conclusion: String? = null
)

@JsonClass(generateAdapter = true)
data class GitHubReleaseAssetDto(
    val id: Long,
    val name: String,
    val size: Long,
    @Json(name = "browser_download_url") val browserDownloadUrl: String
)

@JsonClass(generateAdapter = true)
data class GitHubReleaseDto(
    val id: Long,
    @Json(name = "tag_name") val tagName: String,
    val body: String? = null,
    @Json(name = "published_at") val publishedAt: String? = null,
    val assets: List<GitHubReleaseAssetDto> = emptyList()
)

// ---- GitHub OAuth Device Flow DTOs ----

@JsonClass(generateAdapter = true)
data class DeviceCodeResponseDto(
    @Json(name = "device_code") val deviceCode: String,
    @Json(name = "user_code") val userCode: String,
    @Json(name = "verification_uri") val verificationUri: String,
    @Json(name = "expires_in") val expiresIn: Int = 900,
    val interval: Int = 5
)

@JsonClass(generateAdapter = true)
data class DeviceTokenResponseDto(
    @Json(name = "access_token") val accessToken: String? = null,
    @Json(name = "token_type") val tokenType: String? = null,
    val scope: String? = null,
    val error: String? = null,
    @Json(name = "error_description") val errorDescription: String? = null
)

interface DirectGitHubApiService {
    @GET("user")
    suspend fun getAuthenticatedUser(): Response<GitHubUserDto>

    @GET("user/repos")
    suspend fun listUserRepos(
        @Query("sort") sort: String = "updated",
        @Query("per_page") perPage: Int = 30
    ): Response<List<GitHubRepoDto>>

    @GET("repos/{owner}/{repo}")
    suspend fun getRepository(
        @Path("owner") owner: String,
        @Path("repo") repo: String
    ): Response<GitHubRepoDto>

    @POST("user/repos")
    suspend fun createRepository(@Body body: GitHubCreateRepoRequest): Response<GitHubRepoDto>

    @PUT("repos/{owner}/{repo}/contents/{path}")
    suspend fun putFileContent(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("path", encoded = true) path: String,
        @Body body: GitHubContentPutRequest
    ): Response<Unit>

    @GET("repos/{owner}/{repo}/git/ref/heads/{branch}")
    suspend fun getBranchRef(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("branch") branch: String
    ): Response<GitHubRefDto>

    @GET("repos/{owner}/{repo}/git/commits/{sha}")
    suspend fun getCommit(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("sha") sha: String
    ): Response<GitHubCommitDetailDto>

    @POST("repos/{owner}/{repo}/git/blobs")
    suspend fun createBlob(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Body body: GitHubCreateBlobRequest
    ): Response<GitHubShaResponseDto>

    @POST("repos/{owner}/{repo}/git/trees")
    suspend fun createTree(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Body body: GitHubCreateTreeRequest
    ): Response<GitHubShaResponseDto>

    @POST("repos/{owner}/{repo}/git/commits")
    suspend fun createCommit(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Body body: GitHubCreateCommitRequest
    ): Response<GitHubShaResponseDto>

    @PATCH("repos/{owner}/{repo}/git/refs/heads/{branch}")
    suspend fun updateBranchRef(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("branch") branch: String,
        @Body body: GitHubUpdateRefRequest
    ): Response<GitHubRefDto>

    @POST("repos/{owner}/{repo}/actions/workflows/android-build.yml/dispatches")
    suspend fun dispatchWorkflow(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Body body: GitHubWorkflowDispatchRequest
    ): Response<Unit>

    @GET("repos/{owner}/{repo}/actions/runs")
    suspend fun listWorkflowRuns(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Query("per_page") perPage: Int = 20
    ): Response<GitHubActionsRunsResponseDto>

    @GET("repos/{owner}/{repo}/actions/runs/{runId}/jobs")
    suspend fun listRunJobs(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("runId") runId: Long
    ): Response<GitHubJobsResponseDto>

    @GET("repos/{owner}/{repo}/releases")
    suspend fun listReleases(
        @Path("owner") owner: String,
        @Path("repo") repo: String
    ): Response<List<GitHubReleaseDto>>
}

interface GitHubDeviceOAuthService {
    @Headers("Accept: application/json")
    @FormUrlEncoded
    @POST("login/device/code")
    suspend fun requestDeviceCode(
        @Field("client_id") clientId: String,
        @Field("scope") scope: String = "repo workflow"
    ): Response<DeviceCodeResponseDto>

    @Headers("Accept: application/json")
    @FormUrlEncoded
    @POST("login/oauth/access_token")
    suspend fun pollAccessToken(
        @Field("client_id") clientId: String,
        @Field("device_code") deviceCode: String,
        @Field("grant_type") grantType: String = "urn:ietf:params:oauth:grant-type:device_code"
    ): Response<DeviceTokenResponseDto>
}

class DirectGitHubApiClient(
    private val tokenProvider: () -> String?,
    private val onRateLimitUpdated: (RateLimitSnapshot) -> Unit = {}
) {
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val authInterceptor = Interceptor { chain ->
        val token = tokenProvider()
        val req = chain.request().newBuilder()
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .apply {
                if (!token.isNullOrBlank()) {
                    header("Authorization", "Bearer $token")
                }
            }
            .build()
        val res = chain.proceed(req)
        val remaining = res.header("X-RateLimit-Remaining")?.toIntOrNull()
        val reset = res.header("X-RateLimit-Reset")?.toLongOrNull()
        if (remaining != null || reset != null) {
            onRateLimitUpdated(RateLimitSnapshot(remaining, reset))
        }
        res
    }

    private val logging = HttpLoggingInterceptor().apply {
        level = HttpLoggingInterceptor.Level.BASIC
        redactHeader("Authorization")
    }

    private val apiHttpClient: OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(authInterceptor)
        .addInterceptor(logging)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val oauthHttpClient: OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(logging)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    val api: DirectGitHubApiService by lazy {
        Retrofit.Builder()
            .baseUrl("https://api.github.com/")
            .client(apiHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(DirectGitHubApiService::class.java)
    }

    val deviceOAuth: GitHubDeviceOAuthService by lazy {
        Retrofit.Builder()
            .baseUrl("https://github.com/")
            .client(oauthHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(GitHubDeviceOAuthService::class.java)
    }

    fun apiWithToken(overrideToken: String): DirectGitHubApiService {
        val client = apiHttpClient.newBuilder()
            .apply { interceptors().clear() }
            .addInterceptor { chain ->
                val req = chain.request().newBuilder()
                    .header("Accept", "application/vnd.github+json")
                    .header("X-GitHub-Api-Version", "2022-11-28")
                    .header("Authorization", "Bearer ${overrideToken.trim()}")
                    .build()
                val res = chain.proceed(req)
                val remaining = res.header("X-RateLimit-Remaining")?.toIntOrNull()
                val reset = res.header("X-RateLimit-Reset")?.toLongOrNull()
                if (remaining != null || reset != null) {
                    onRateLimitUpdated(RateLimitSnapshot(remaining, reset))
                }
                res
            }
            .addInterceptor(logging)
            .build()
        return Retrofit.Builder()
            .baseUrl("https://api.github.com/")
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(DirectGitHubApiService::class.java)
    }
}
