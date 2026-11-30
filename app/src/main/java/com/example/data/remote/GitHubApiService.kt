package com.example.data.remote

import android.util.Base64
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import okhttp3.Request
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class GitHubOwnerDto(
    val login: String = "",
    @Json(name = "avatar_url") val avatarUrl: String? = null
)

@JsonClass(generateAdapter = true)
data class GitHubRepoDto(
    val id: Long = 0L,
    val name: String = "",
    @Json(name = "full_name") val fullName: String = "",
    val description: String? = null,
    @Json(name = "html_url") val htmlUrl: String = "",
    @Json(name = "default_branch") val defaultBranch: String = "main",
    val language: String? = null,
    @Json(name = "stargazers_count") val stargazersCount: Int = 0,
    val owner: GitHubOwnerDto? = null
)

@JsonClass(generateAdapter = true)
data class GitHubSearchResponseDto(
    @Json(name = "total_count") val totalCount: Int = 0,
    val items: List<GitHubRepoDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class GitHubTreeItemDto(
    val path: String = "",
    val type: String = "",
    val sha: String = "",
    val size: Int? = null
)

@JsonClass(generateAdapter = true)
data class GitHubTreeResponseDto(
    val sha: String = "",
    val tree: List<GitHubTreeItemDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class GitHubContentDto(
    val name: String = "",
    val path: String = "",
    val sha: String = "",
    val size: Int = 0,
    val encoding: String? = null,
    val content: String? = null
) {
    fun decodeContent(): String {
        val raw = content ?: return ""
        return if (encoding.equals("base64", ignoreCase = true)) {
            val cleaned = raw.replace("\n", "").replace("\r", "")
            String(Base64.decode(cleaned, Base64.DEFAULT), Charsets.UTF_8)
        } else {
            raw
        }
    }
}

@JsonClass(generateAdapter = true)
data class GitHubPrHeadDto(
    val ref: String = "",
    val sha: String = ""
)

@JsonClass(generateAdapter = true)
data class GitHubPullRequestDto(
    val number: Int = 0,
    val title: String = "",
    val body: String? = null,
    val state: String = "open",
    @Json(name = "html_url") val htmlUrl: String = "",
    val head: GitHubPrHeadDto? = null
)

@JsonClass(generateAdapter = true)
data class GitHubPrFileDto(
    val filename: String = "",
    val status: String = "",
    val additions: Int = 0,
    val deletions: Int = 0,
    val patch: String? = null
)

interface GitHubApiService {
    @GET("search/repositories")
    suspend fun searchRepositories(
        @Query("q") query: String,
        @Query("sort") sort: String = "stars",
        @Query("per_page") perPage: Int = 12,
        @Header("Accept") accept: String = "application/vnd.github+json"
    ): GitHubSearchResponseDto

    @GET("repos/{owner}/{repo}")
    suspend fun getRepository(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Header("Accept") accept: String = "application/vnd.github+json"
    ): GitHubRepoDto

    @GET("repos/{owner}/{repo}/git/trees/{branch}")
    suspend fun getRepoTree(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("branch") branch: String,
        @Query("recursive") recursive: Int = 1,
        @Header("Accept") accept: String = "application/vnd.github+json"
    ): GitHubTreeResponseDto

    @GET("repos/{owner}/{repo}/contents/{path}")
    suspend fun getFileContent(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path(value = "path", encoded = true) path: String,
        @Header("Accept") accept: String = "application/vnd.github+json"
    ): GitHubContentDto

    @GET("repos/{owner}/{repo}/pulls")
    suspend fun getPullRequests(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Query("state") state: String = "open",
        @Query("per_page") perPage: Int = 8,
        @Header("Accept") accept: String = "application/vnd.github+json"
    ): List<GitHubPullRequestDto>

    @GET("repos/{owner}/{repo}/pulls/{number}/files")
    suspend fun getPullRequestFiles(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("number") number: Int,
        @Query("per_page") perPage: Int = 10,
        @Header("Accept") accept: String = "application/vnd.github+json"
    ): List<GitHubPrFileDto>
}

object ExternalForgeClient {
    val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val req = chain.request().newBuilder()
                    .header("User-Agent", "Kestrel-Forge-Android/2026")
                    .build()
                chain.proceed(req)
            }
            .build()
    }

    private val moshi: Moshi by lazy {
        Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()
    }

    val githubApi: GitHubApiService by lazy {
        Retrofit.Builder()
            .baseUrl("https://api.github.com/")
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(GitHubApiService::class.java)
    }

    /** Probes any federated remote instance URL (GitHub, Forgejo/Gitea, or custom HTTPS endpoint). */
    fun probeRemoteEndpoint(url: String): Pair<Boolean, Int> {
        val cleanUrl = url.trim().trimEnd('/')
        val target = when {
            cleanUrl.contains("api.github.com") -> "$cleanUrl/rate_limit"
            cleanUrl.startsWith("http") -> cleanUrl
            else -> "https://$cleanUrl"
        }
        val start = System.currentTimeMillis()
        return try {
            val request = Request.Builder().url(target).get().build()
            okHttpClient.newCall(request).execute().use { resp ->
                val elapsed = (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)
                (resp.code in 200..499) to elapsed
            }
        } catch (_: Exception) {
            false to (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)
        }
    }
}
