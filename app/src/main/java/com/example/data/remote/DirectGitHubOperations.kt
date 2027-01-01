package com.example.data.remote

import android.util.Base64
import com.example.domain.model.BuildJobStep
import com.example.domain.model.BuildRecord
import com.example.domain.model.BuildSource
import com.example.domain.model.BuildStatus
import com.example.domain.model.BuildVariant
import com.example.domain.model.LogLevel
import com.example.domain.model.LogLine
import com.example.domain.model.ReleaseAssetItem
import com.example.domain.model.VirtualProjectFile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DirectDispatchResult(
    val repoFullName: String,
    val branch: String,
    val commitSha: String,
    val htmlUrl: String
)

object DirectGitHubOperations {

    suspend fun ensurePushAndDispatch(
        api: DirectGitHubApiService,
        ownerHint: String,
        projectName: String,
        variant: BuildVariant,
        releaseTag: String?,
        files: List<VirtualProjectFile>
    ): DirectDispatchResult {
        val repoSlug = projectName.lowercase()
            .replace(Regex("[^a-z0-9-]+"), "-")
            .trim('-')
            .ifBlank { "aibuild-app" }

        val existingRes = api.getRepository(ownerHint, repoSlug)
        val repo = if (existingRes.isSuccessful && existingRes.body() != null) {
            existingRes.body()!!
        } else {
            val createRes = api.createRepository(GitHubCreateRepoRequest(name = repoSlug, private = true, autoInit = true))
            if (!createRes.isSuccessful || createRes.body() == null) {
                throw IllegalStateException("Could not create GitHub repo \"$repoSlug\" (HTTP ${createRes.code()}). Ensure token has repo & workflow scopes.")
            }
            createRes.body()!!
        }

        val owner = repo.fullName.substringBefore('/')
        val repoName = repo.fullName.substringAfter('/')
        val branch = repo.defaultBranch.orEmpty().ifBlank { "main" }

        // Resolve HEAD commit & base tree (if brand-new empty repo, seed README first)
        var refRes = api.getBranchRef(owner, repoName, branch)
        if (!refRes.isSuccessful || refRes.body() == null) {
            val seedBytes = Base64.encodeToString("# $projectName\n".toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
            api.putFileContent(
                owner, repoName, "README.md",
                GitHubContentPutRequest(message = "AI-BUILD: initialize repository", content = seedBytes, branch = branch)
            )
            refRes = api.getBranchRef(owner, repoName, branch)
        }
        val baseCommitSha = refRes.body()?.obj?.sha
            ?: throw IllegalStateException("Could not resolve branch ref '$branch' on ${repo.fullName}.")
        val baseCommitRes = api.getCommit(owner, repoName, baseCommitSha)
        val baseTreeSha = baseCommitRes.body()?.tree?.sha
            ?: throw IllegalStateException("Could not resolve base tree on ${repo.fullName}.")

        val treeEntries = mutableListOf<GitHubTreeEntryRequest>()
        files.forEach { file ->
            val blobRes = api.createBlob(owner, repoName, GitHubCreateBlobRequest(content = file.content, encoding = "utf-8"))
            val blobSha = blobRes.body()?.sha
                ?: throw IllegalStateException("Failed to upload ${file.path} (HTTP ${blobRes.code()}).")
            treeEntries.add(
                GitHubTreeEntryRequest(
                    path = file.path,
                    mode = if (file.isExecutable) "100755" else "100644",
                    type = "blob",
                    sha = blobSha
                )
            )
        }

        val treeRes = api.createTree(owner, repoName, GitHubCreateTreeRequest(baseTree = baseTreeSha, tree = treeEntries))
        val newTreeSha = treeRes.body()?.sha
            ?: throw IllegalStateException("Failed to create Git tree (HTTP ${treeRes.code()}).")

        val commitRes = api.createCommit(
            owner, repoName,
            GitHubCreateCommitRequest(
                message = "AI-BUILD: push $projectName (${files.size} files)",
                tree = newTreeSha,
                parents = listOf(baseCommitSha)
            )
        )
        val newCommitSha = commitRes.body()?.sha
            ?: throw IllegalStateException("Failed to commit Git tree (HTTP ${commitRes.code()}).")

        val patchRef = api.updateBranchRef(owner, repoName, branch, GitHubUpdateRefRequest(sha = newCommitSha))
        if (!patchRef.isSuccessful) {
            throw IllegalStateException("Failed to update branch $branch (HTTP ${patchRef.code()}).")
        }

        // Dispatch workflow (best-effort; push itself already triggers `on: push: branches: [main]`)
        val inputs = buildMap {
            put("build_variant", if (variant == BuildVariant.RELEASE) "release" else "debug")
            put("create_release", "true")
            if (!releaseTag.isNullOrBlank()) put("release_tag", releaseTag)
        }
        runCatching {
            api.dispatchWorkflow(owner, repoName, GitHubWorkflowDispatchRequest(ref = branch, inputs = inputs))
        }

        return DirectDispatchResult(
            repoFullName = repo.fullName,
            branch = branch,
            commitSha = newCommitSha.take(7),
            htmlUrl = "${repo.htmlUrl}/actions"
        )
    }

    suspend fun fetchRuns(
        api: DirectGitHubApiService,
        owner: String,
        repo: String,
        mapStatus: (String, String?) -> BuildStatus
    ): List<BuildRecord> {
        val runsRes = api.listWorkflowRuns(owner, repo, perPage = 15)
        if (!runsRes.isSuccessful || runsRes.body() == null) return emptyList()
        return runsRes.body()!!.workflowRuns.map { dto ->
            val mapped = mapStatus(dto.status, dto.conclusion)
            val jobsRes = runCatching { api.listRunJobs(owner, repo, dto.id) }.getOrNull()
            val steps = jobsRes?.body()?.jobs?.firstOrNull()?.steps.orEmpty().map { step ->
                BuildJobStep(
                    number = step.number,
                    name = step.name,
                    status = mapStatus(step.status, step.conclusion)
                )
            }
            BuildRecord(
                id = "gh-${dto.id}",
                projectName = repo,
                repoFullName = "$owner/$repo",
                branch = dto.headBranch,
                commitSha = dto.headSha.take(7),
                runNumber = dto.runNumber,
                githubRunId = dto.id,
                source = BuildSource.ZIP_UPLOAD,
                variant = BuildVariant.DEBUG,
                status = mapped,
                durationSeconds = 0,
                createdAtLabel = dto.createdAt.take(16).replace("T", " "),
                createdAtEpochMs = System.currentTimeMillis(),
                htmlUrl = dto.htmlUrl,
                releaseTag = null,
                errorSummary = if (mapped == BuildStatus.FAILURE) "Workflow failed on GitHub Actions. Open the run URL for full logs." else null,
                steps = steps,
                logs = listOf(
                    LogLine(
                        SimpleDateFormat("HH:mm:ss", Locale.US).format(Date()),
                        if (mapped == BuildStatus.SUCCESS) LogLevel.SUCCESS else if (mapped == BuildStatus.FAILURE) LogLevel.ERROR else LogLevel.INFO,
                        "GitHub Actions run #${dto.runNumber} status: ${dto.status}${dto.conclusion?.let { " ($it)" } ?: ""}"
                    )
                )
            )
        }
    }

    suspend fun fetchReleases(
        api: DirectGitHubApiService,
        owner: String,
        repo: String
    ): List<ReleaseAssetItem> {
        val relRes = api.listReleases(owner, repo)
        if (!relRes.isSuccessful || relRes.body() == null) return emptyList()
        return relRes.body()!!.flatMap { rel ->
            rel.assets
                .filter { it.name.endsWith(".apk", ignoreCase = true) }
                .map { asset ->
                    ReleaseAssetItem(
                        id = "gh-rel-${asset.id}",
                        tag = rel.tagName,
                        repoFullName = "$owner/$repo",
                        apkFileName = asset.name,
                        variant = if (asset.name.contains("release", true)) BuildVariant.RELEASE else BuildVariant.DEBUG,
                        sizeBytes = asset.size,
                        sha256Checksum = "",
                        publishedAtLabel = rel.publishedAt.orEmpty().take(10),
                        downloadUrl = asset.browserDownloadUrl,
                        notes = rel.body.orEmpty()
                    )
                }
        }
    }
}
