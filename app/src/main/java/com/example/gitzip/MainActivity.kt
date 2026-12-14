package com.example.gitzip

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { Surface(Modifier.fillMaxSize()) { App() } } }
    }
}

@Composable
fun App() {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val repoDir = remember { File(ctx.filesDir, "repo") }
    val scope = rememberCoroutineScope()

    var url by remember { mutableStateOf(prefs.url) }
    var token by remember { mutableStateOf(prefs.token) }
    var name by remember { mutableStateOf(prefs.name) }
    var email by remember { mutableStateOf(prefs.email) }
    var message by remember { mutableStateOf("Update from phone") }
    var strip by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var userCode by remember { mutableStateOf<String?>(null) }
    var verifyUri by remember { mutableStateOf("https://github.com/login/device") }
    var signInJob by remember { mutableStateOf<Job?>(null) }
    val log = remember { mutableStateListOf<String>() }

    fun save() = prefs.save(url.trim(), token.trim(), name.trim(), email.trim())
    fun git() = GitManager(repoDir, token.trim(), name.trim(), email.trim())
    fun openBrowser(uri: String) = ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)))

    fun task(label: String, block: suspend () -> String) {
        save()
        scope.launch {
            busy = true
            log.add("▶ $label…")
            try { log.add("✔ " + block()) }
            catch (e: Exception) { log.add("✖ " + (e.message ?: e.toString())) }
            busy = false
        }
    }

    fun signIn() {
        signInJob = scope.launch {
            try {
                val dc = GitHubAuth.requestCode()
                userCode = dc.userCode
                verifyUri = dc.verificationUri
                ctx.getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("GitHub code", dc.userCode))
                openBrowser(dc.verificationUri)
                token = GitHubAuth.awaitToken(dc)
                val u = GitHubAuth.fetchUser(token)
                if (name.isBlank()) name = u.name ?: u.login
                if (email.isBlank()) email = "${u.id}+${u.login}@users.noreply.github.com"
                save()
                log.add("✔ Signed in as ${u.login}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log.add("✖ " + (e.message ?: e.toString()))
            } finally {
                userCode = null
                signInJob = null
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) task("Applying zip") {
            check(git().isCloned()) { "Clone the repo first" }
            val r = withContext(Dispatchers.IO) { ZipUtil.overlay(ctx, uri, repoDir, strip) }
            "Wrote ${r.written} files (skipped ${r.skipped}). " + git().status()
        }
    }

    Column(
        Modifier.statusBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("GitZip", style = MaterialTheme.typography.headlineSmall)

        // --- Authentication ---
        if (signInJob != null) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Enter this code on GitHub:")
                    Text(
                        userCode ?: "Requesting code…",
                        style = MaterialTheme.typography.headlineMedium, fontFamily = FontFamily.Monospace
                    )
                    Text("The code is copied to your clipboard.", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { openBrowser(verifyUri) }) { Text("Open GitHub") }
                        OutlinedButton(onClick = { signInJob?.cancel() }) { Text("Cancel") }
                    }
                }
            }
        } else if (token.isBlank()) {
            Button(onClick = { signIn() }) { Text("Sign in with GitHub") }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Signed in ✓")
                TextButton(onClick = { token = ""; save() }) { Text("Sign out") }
            }
        }

        OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth(),
            label = { Text("Repo URL (https://github.com/you/repo.git)") }, singleLine = true)
        OutlinedTextField(token, { token = it }, Modifier.fillMaxWidth(),
            label = { Text("Token (filled by sign-in, or paste a PAT)") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(name, { name = it }, Modifier.weight(1f),
                label = { Text("Author name") }, singleLine = true)
            OutlinedTextField(email, { email = it }, Modifier.weight(1f),
                label = { Text("Author email") }, singleLine = true)
        }
        OutlinedTextField(message, { message = it }, Modifier.fillMaxWidth(),
            label = { Text("Commit message") })

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = !busy, onClick = {
                task("Cloning") {
                    check(url.isNotBlank()) { "Enter the repo URL" }
                    check(token.isNotBlank()) { "Sign in with GitHub first" }
                    check(!git().isCloned()) { "Already cloned. Delete the local clone to re-clone." }
                    git().clone(url.trim())
                }
            }) { Text("Clone") }
            Button(enabled = !busy, onClick = {
                task("Pulling") { check(git().isCloned()) { "Clone first" }; git().pull() }
            }) { Text("Pull") }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(strip, { strip = it })
            Text("Zip has a wrapper folder (strip it)")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = !busy, onClick = {
                picker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
            }) { Text("Pick zip & apply") }
            Button(enabled = !busy, onClick = {
                task("Commit & push") {
                    check(git().isCloned()) { "Clone first" }
                    git().commitAndPush(message.ifBlank { "Update from phone" })
                }
            }) { Text("Commit & push") }
        }
        OutlinedButton(enabled = !busy, onClick = {
            task("Deleting local clone") { git().deleteLocal(); "Deleted" }
        }) { Text("Delete local clone") }

        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                if (log.isEmpty()) Text("Log appears here.")
                log.asReversed().forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}
