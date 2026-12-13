package com.example.gitzip

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.transport.RemoteRefUpdate
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider
import java.io.File

class GitManager(
    private val repoDir: File,
    token: String,
    name: String,
    email: String
) {
    private val creds = UsernamePasswordCredentialsProvider("x-access-token", token)
    private val authorName = name.ifBlank { "GitZip" }
    private val authorEmail = email.ifBlank { "gitzip@users.noreply.github.com" }

    fun isCloned() = File(repoDir, ".git").exists()

    suspend fun clone(url: String): String = withContext(Dispatchers.IO) {
        if (repoDir.exists()) repoDir.deleteRecursively()
        Git.cloneRepository().setURI(url).setDirectory(repoDir)
            .setCredentialsProvider(creds).call().close()
        "Cloned into app storage"
    }

    suspend fun pull(): String = withContext(Dispatchers.IO) {
        Git.open(repoDir).use { git ->
            val r = git.pull().setCredentialsProvider(creds).call()
            if (r.isSuccessful) "Pull OK (${r.mergeResult?.mergeStatus ?: "done"})"
            else error("Pull failed: ${r.mergeResult?.mergeStatus ?: r.rebaseResult?.status}. " +
                    "Resolve conflicts elsewhere or delete the local clone and re-clone.")
        }
    }

    suspend fun status(): String = withContext(Dispatchers.IO) {
        Git.open(repoDir).use { git ->
            val s = git.status().call()
            "New: ${s.untracked.size + s.added.size}, " +
                "modified: ${s.modified.size + s.changed.size}, deleted: ${s.missing.size + s.removed.size}"
        }
    }

    suspend fun commitAndPush(message: String): String = withContext(Dispatchers.IO) {
        Git.open(repoDir).use { git ->
            git.add().addFilepattern(".").call()                 // new + modified
            git.add().addFilepattern(".").setUpdate(true).call() // deletions
            if (git.status().call().isClean) return@withContext "Nothing to commit"

            git.commit().setMessage(message)
                .setAuthor(authorName, authorEmail)
                .setCommitter(authorName, authorEmail).call()

            val bad = git.push().setCredentialsProvider(creds).call()
                .flatMap { it.remoteUpdates }
                .filter { it.status != RemoteRefUpdate.Status.OK && it.status != RemoteRefUpdate.Status.UP_TO_DATE }
            if (bad.isNotEmpty()) {
                error("Push rejected: " + bad.joinToString { "${it.remoteName} ${it.status} ${it.message ?: ""}" } +
                        ". Try Pull first.")
            }
            "Committed and pushed"
        }
    }

    fun deleteLocal() { repoDir.deleteRecursively() }
}
