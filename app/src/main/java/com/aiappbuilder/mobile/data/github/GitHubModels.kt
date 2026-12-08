package com.aiappbuilder.mobile.data.github

enum class GhErrorKind { UNAUTHORIZED, FORBIDDEN, NOT_FOUND, RATE_LIMIT, VALIDATION, CONFLICT, NETWORK, CANCELLED, OTHER }

class GitHubException(val kind: GhErrorKind, message: String, val httpCode: Int? = null, cause: Throwable? = null) : Exception(message, cause)

data class GhUser(val login: String, val name: String?, val avatarUrl: String?)
data class GhRepo(val owner: String, val name: String, val isPrivate: Boolean, val defaultBranch: String, val htmlUrl: String, val canPush: Boolean) {
    val fullName get() = "$owner/$name"
}
data class GhBranch(val name: String, val sha: String)
data class GhCommit(val sha: String, val message: String, val author: String?, val dateIso: String?)
data class GhRun(val id: Long, val name: String, val status: String, val conclusion: String?, val branch: String?, val runNumber: Int, val htmlUrl: String, val createdAtIso: String?) {
    val isFinished get() = status == "completed"
    val isSuccess get() = isFinished && conclusion == "success"
}
data class GhJob(val id: Long, val name: String, val status: String, val conclusion: String?)
data class GhArtifact(val id: Long, val name: String, val sizeBytes: Long, val expired: Boolean)
data class GhRemoteFile(val path: String, val sha: String, val sizeBytes: Long)
data class GhPushFile(val path: String, val bytes: ByteArray)
data class GhPushResult(val commitSha: String, val uploaded: Int, val skippedUnchanged: Int, val deleted: Int)
data class DeviceCode(val deviceCode: String, val userCode: String, val verificationUri: String, val expiresInSec: Int, val intervalSec: Int)
