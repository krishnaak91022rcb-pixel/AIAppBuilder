package com.aiappbuilder.mobile.data.github

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.Base64

/** Thin client for the GitHub REST API. A 401 clears the stored token through [onUnauthorized]. */
class GitHubApi(
    private val http: GitHubHttp,
    private val token: () -> String?,
    private val onUnauthorized: () -> Unit = {},
    private val base: String = "https://api.github.com"
) {
    private fun headers(auth: Boolean = true): Map<String, String> = buildMap {
        put("Accept", "application/vnd.github+json")
        put("X-GitHub-Api-Version", "2022-11-28")
        put("User-Agent", GitHubAuth.UA)
        if (auth) put("Authorization", "Bearer " + (token() ?: throw GitHubException(GhErrorKind.UNAUTHORIZED, "Not connected to GitHub.")))
    }

    private suspend fun call(method: String, path: String, body: JSONObject? = null, okCodes: Set<Int> = setOf(200, 201, 202, 204)): GhResponse {
        val r = try { http.request(method, base + path, headers(), body?.toString()) }
        catch (e: IOException) { throw GitHubException(GhErrorKind.NETWORK, "No connection to GitHub.", cause = e) }
        if (r.code in okCodes) return r
        throw error(r)
    }

    private fun error(r: GhResponse): GitHubException {
        val msg = try { JSONObject(r.body).optString("message") } catch (e: Exception) { "" }
        return when (r.code) {
            401 -> { onUnauthorized(); GitHubException(GhErrorKind.UNAUTHORIZED, "GitHub sign-in expired or was revoked. Connect again.", 401) }
            403, 429 -> if (r.headers["x-ratelimit-remaining"] == "0" || r.code == 429 || msg.contains("rate limit", true))
                GitHubException(GhErrorKind.RATE_LIMIT, "GitHub rate limit reached. Try again later.", r.code)
            else GitHubException(GhErrorKind.FORBIDDEN, "No permission: ${msg.ifEmpty { "access denied" }}", r.code)
            404 -> GitHubException(GhErrorKind.NOT_FOUND, "Not found (or no access): ${msg}".trim(), 404)
            409 -> GitHubException(GhErrorKind.CONFLICT, msg.ifEmpty { "Conflict" }, 409)
            422 -> GitHubException(GhErrorKind.VALIDATION, msg.ifEmpty { "Invalid request" }, 422)
            else -> GitHubException(GhErrorKind.OTHER, "GitHub error ${r.code}: $msg".trim(), r.code)
        }
    }

    private fun obj(r: GhResponse) = JSONObject(r.body)
    private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
    private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20")
    private fun encPath(s: String) = s.split('/').joinToString("/") { enc(it) }

    // ---- account / repos -------------------------------------------------------------------------------
    suspend fun currentUser(): GhUser = obj(call("GET", "/user")).let { GhUser(it.getString("login"), it.optString("name").ifEmpty { null }, it.optString("avatar_url").ifEmpty { null }) }

    suspend fun listRepos(): List<GhRepo> =
        JSONArray(call("GET", "/user/repos?per_page=100&sort=pushed&affiliation=owner,collaborator").body).objects().map(::repo)

    suspend fun getRepo(owner: String, name: String): GhRepo = repo(obj(call("GET", "/repos/${enc(owner)}/${enc(name)}")))

    suspend fun createRepo(name: String, isPrivate: Boolean, description: String = ""): GhRepo {
        require(REPO_NAME.matches(name)) { "Invalid repository name" }
        return repo(obj(call("POST", "/user/repos", JSONObject().put("name", name).put("private", isPrivate)
            .put("description", description).put("auto_init", true))))
    }

    private fun repo(j: JSONObject) = GhRepo(j.getJSONObject("owner").getString("login"), j.getString("name"), j.optBoolean("private"),
        j.optString("default_branch", "main"), j.optString("html_url"), j.optJSONObject("permissions")?.optBoolean("push", false) ?: true)

    // ---- branches / commits -----------------------------------------------------------------------------
    suspend fun listBranches(r: GhRepo): List<GhBranch> =
        JSONArray(call("GET", "/repos/${r.fullName}/branches?per_page=100").body).objects().map { GhBranch(it.getString("name"), it.getJSONObject("commit").getString("sha")) }

    suspend fun createBranch(r: GhRepo, newName: String, fromSha: String): GhBranch {
        call("POST", "/repos/${r.fullName}/git/refs", JSONObject().put("ref", "refs/heads/$newName").put("sha", fromSha))
        return GhBranch(newName, fromSha)
    }

    suspend fun deleteBranch(r: GhRepo, name: String) { call("DELETE", "/repos/${r.fullName}/git/refs/heads/${encPath(name)}") }

    suspend fun recentCommits(r: GhRepo, branch: String, limit: Int = 20): List<GhCommit> =
        JSONArray(call("GET", "/repos/${r.fullName}/commits?sha=${enc(branch)}&per_page=$limit").body).objects().map {
            val c = it.getJSONObject("commit")
            GhCommit(it.getString("sha"), c.optString("message").lineSequence().first(), c.optJSONObject("author")?.optString("name"), c.optJSONObject("author")?.optString("date"))
        }

    // ---- push / pull ---------------------------------------------------------------------------------------
    /** Lists all files on [branch] (path, blob sha). Empty list for an empty repository. */
    suspend fun remoteTree(r: GhRepo, branch: String): List<GhRemoteFile> {
        val ref = try { obj(call("GET", "/repos/${r.fullName}/git/ref/heads/${encPath(branch)}")) } catch (e: GitHubException) {
            if (e.kind == GhErrorKind.NOT_FOUND || e.kind == GhErrorKind.CONFLICT) return emptyList() else throw e
        }
        val tree = obj(call("GET", "/repos/${r.fullName}/git/trees/${ref.getJSONObject("object").getString("sha")}?recursive=1"))
        if (tree.optBoolean("truncated")) throw GitHubException(GhErrorKind.OTHER, "The repository is too large to list completely.")
        return tree.getJSONArray("tree").objects().filter { it.getString("type") == "blob" }.map { GhRemoteFile(it.getString("path"), it.getString("sha"), it.optLong("size")) }
    }

    suspend fun fetchBlob(r: GhRepo, sha: String): ByteArray {
        val j = obj(call("GET", "/repos/${r.fullName}/git/blobs/$sha"))
        return Base64.getMimeDecoder().decode(j.getString("content"))
    }

    /**
     * Commits [files] to [branch] as ONE commit (git data API). Files whose content is identical to the remote are skipped.
     * When [deleteMissing] is true, remote files absent from [files] are removed. Creates the branch from the default branch if needed.
     */
    suspend fun push(r: GhRepo, branch: String, message: String, files: List<GhPushFile>, deleteMissing: Boolean = false): GhPushResult {
        require(message.isNotBlank()) { "Commit message is empty" }
        require(files.isNotEmpty()) { "Nothing to upload" }
        val refPath = "/repos/${r.fullName}/git/ref/heads/${encPath(branch)}"
        var parent: String? = try { obj(call("GET", refPath)).getJSONObject("object").getString("sha") } catch (e: GitHubException) {
            if (e.kind != GhErrorKind.NOT_FOUND && e.kind != GhErrorKind.CONFLICT) throw e else null
        }
        if (parent == null) { // new branch (or empty repo)
            val def = try { obj(call("GET", "/repos/${r.fullName}/git/ref/heads/${encPath(r.defaultBranch)}")).getJSONObject("object").getString("sha") } catch (e: GitHubException) {
                if (e.kind == GhErrorKind.NOT_FOUND || e.kind == GhErrorKind.CONFLICT) null else throw e
            }
            if (def == null) { // empty repository: the git data API needs a first commit
                call("PUT", "/repos/${r.fullName}/contents/.gitkeep", JSONObject().put("message", "Initialize repository").put("content", "").put("branch", branch))
                parent = obj(call("GET", refPath)).getJSONObject("object").getString("sha")
            } else {
                call("POST", "/repos/${r.fullName}/git/refs", JSONObject().put("ref", "refs/heads/$branch").put("sha", def))
                parent = def
            }
        }
        val remote = remoteTree(r, branch).associateBy { it.path }
        val entries = JSONArray()
        var uploaded = 0; var skipped = 0
        for (f in files) {
            require(safePath(f.path)) { "Unsafe path: ${f.path}" }
            if (remote[f.path]?.sha == GitSha.blob(f.bytes)) { skipped++; continue }
            val blob = obj(call("POST", "/repos/${r.fullName}/git/blobs", JSONObject().put("content", Base64.getEncoder().encodeToString(f.bytes)).put("encoding", "base64")))
            entries.put(JSONObject().put("path", f.path).put("mode", "100644").put("type", "blob").put("sha", blob.getString("sha")))
            uploaded++
        }
        var deleted = 0
        if (deleteMissing) {
            val keep = files.map { it.path }.toSet()
            for (p in remote.keys) if (p !in keep) { entries.put(JSONObject().put("path", p).put("mode", "100644").put("type", "blob").put("sha", JSONObject.NULL)); deleted++ }
        }
        if (entries.length() == 0) return GhPushResult(parent!!, 0, skipped, 0)
        val parentCommit = obj(call("GET", "/repos/${r.fullName}/git/commits/$parent"))
        val tree = obj(call("POST", "/repos/${r.fullName}/git/trees", JSONObject().put("base_tree", parentCommit.getJSONObject("tree").getString("sha")).put("tree", entries)))
        val commit = obj(call("POST", "/repos/${r.fullName}/git/commits", JSONObject().put("message", message).put("tree", tree.getString("sha")).put("parents", JSONArray().put(parent))))
        call("PATCH", "/repos/${r.fullName}/git/refs/heads/${encPath(branch)}", JSONObject().put("sha", commit.getString("sha")).put("force", false))
        return GhPushResult(commit.getString("sha"), uploaded, skipped, deleted)
    }

    // ---- Actions -----------------------------------------------------------------------------------------------
    suspend fun listWorkflowFiles(r: GhRepo): List<Pair<Long, String>> =
        obj(call("GET", "/repos/${r.fullName}/actions/workflows")).getJSONArray("workflows").objects().map { it.getLong("id") to it.getString("path") }

    suspend fun dispatchWorkflow(r: GhRepo, workflowFile: String, ref: String, inputs: Map<String, String> = emptyMap()) {
        val body = JSONObject().put("ref", ref)
        if (inputs.isNotEmpty()) body.put("inputs", JSONObject(inputs))
        call("POST", "/repos/${r.fullName}/actions/workflows/${enc(workflowFile)}/dispatches", body)
    }

    suspend fun listRuns(r: GhRepo, workflowFile: String? = null, branch: String? = null, limit: Int = 20): List<GhRun> {
        val base = if (workflowFile != null) "/repos/${r.fullName}/actions/workflows/${enc(workflowFile)}/runs" else "/repos/${r.fullName}/actions/runs"
        val q = "?per_page=$limit" + (branch?.let { "&branch=${enc(it)}" } ?: "")
        return obj(call("GET", base + q)).getJSONArray("workflow_runs").objects().map(::run)
    }

    suspend fun getRun(r: GhRepo, runId: Long): GhRun = run(obj(call("GET", "/repos/${r.fullName}/actions/runs/$runId")))

    suspend fun cancelRun(r: GhRepo, runId: Long) { call("POST", "/repos/${r.fullName}/actions/runs/$runId/cancel") }

    private fun run(j: JSONObject) = GhRun(j.getLong("id"), j.optString("name"), j.getString("status"), j.optString("conclusion").takeIf { it.isNotEmpty() && it != "null" },
        j.optString("head_branch").ifEmpty { null }, j.optInt("run_number"), j.optString("html_url"), j.optString("created_at").ifEmpty { null })

    suspend fun listJobs(r: GhRepo, runId: Long): List<GhJob> =
        obj(call("GET", "/repos/${r.fullName}/actions/runs/$runId/jobs")).getJSONArray("jobs").objects()
            .map { GhJob(it.getLong("id"), it.getString("name"), it.getString("status"), it.optString("conclusion").takeIf { c -> c.isNotEmpty() && c != "null" }) }

    /** Plain-text log of one job. GitHub answers with a redirect to a short-lived URL, which is fetched WITHOUT the token. */
    suspend fun jobLog(r: GhRepo, jobId: Long): String {
        val first = http.requestSafe("GET", "$base/repos/${r.fullName}/actions/jobs/$jobId/logs", headers())
        if (first.code == 200) return first.body
        if (first.code == 302) return http.requestSafe("GET", first.headers["location"] ?: throw GitHubException(GhErrorKind.OTHER, "No log location"), mapOf("User-Agent" to GitHubAuth.UA)).body
        throw error(first)
    }

    suspend fun listArtifacts(r: GhRepo, runId: Long): List<GhArtifact> =
        obj(call("GET", "/repos/${r.fullName}/actions/runs/$runId/artifacts")).getJSONArray("artifacts").objects()
            .map { GhArtifact(it.getLong("id"), it.getString("name"), it.optLong("size_in_bytes"), it.optBoolean("expired")) }

    /** Downloads an artifact ZIP to [dest]. The redirect target is fetched without the Authorization header. */
    suspend fun downloadArtifact(r: GhRepo, artifactId: Long, dest: File, maxBytes: Long = 300L * 1024 * 1024) {
        val url = "$base/repos/${r.fullName}/actions/artifacts/$artifactId/zip"
        val first = try { http.download(url, headers(), dest, maxBytes) } catch (e: IOException) { throw GitHubException(GhErrorKind.NETWORK, "Download failed.", cause = e) }
        if (first.code == 200) return
        if (first.code != 302) throw error(first)
        val loc = first.headers["location"] ?: throw GitHubException(GhErrorKind.OTHER, "No download location")
        val second = try { http.download(loc, mapOf("User-Agent" to GitHubAuth.UA), dest, maxBytes) } catch (e: IOException) { throw GitHubException(GhErrorKind.NETWORK, "Download failed.", cause = e) }
        if (second.code != 200) throw GitHubException(GhErrorKind.OTHER, "Download failed (HTTP ${second.code}).", second.code)
    }

    private suspend fun GitHubHttp.requestSafe(m: String, u: String, h: Map<String, String>) =
        try { request(m, u, h) } catch (e: IOException) { throw GitHubException(GhErrorKind.NETWORK, "No connection to GitHub.", cause = e) }

    companion object {
        val REPO_NAME = Regex("[A-Za-z0-9._-]{1,100}")
        fun safePath(p: String) = p.isNotEmpty() && !p.startsWith("/") && !p.contains('\\') && p.split('/').none { it.isEmpty() || it == "." || it == ".." }
    }
}
