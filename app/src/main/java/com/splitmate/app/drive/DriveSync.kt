package com.splitmate.app.drive

import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.Scope
import com.google.api.client.http.javanet.NetHttpTransport
import com.google.api.client.googleapis.extensions.android.gms.auth.GoogleAccountCredential
import com.google.api.client.http.ByteArrayContent
import com.google.api.client.json.gson.GsonFactory
import com.google.api.services.drive.Drive
import com.google.api.services.drive.DriveScopes
import com.splitmate.app.data.Repository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * Thin wrapper around Google Sign-In and the Drive v3 REST API.
 * The shared database is a single JSON file on the Admin's Drive,
 * shared (via Drive) with every roommate's Google account.
 */
object DriveSync {

    fun signInClient(context: Context): GoogleSignInClient {
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .requestScopes(Scope(DriveScopes.DRIVE))
            .build()
        return GoogleSignIn.getClient(context, gso)
    }

    fun signInIntent(context: Context): Intent = signInClient(context).signInIntent

    fun signedInEmail(context: Context): String? =
        GoogleSignIn.getLastSignedInAccount(context)?.email

    fun signOut(context: Context, onDone: () -> Unit) {
        signInClient(context).signOut().addOnCompleteListener { onDone() }
    }

    private fun driveService(context: Context): Drive {
        val account = GoogleSignIn.getLastSignedInAccount(context)
            ?: error("Not signed in to Google")
        val credential = GoogleAccountCredential
            .usingOAuth2(context, listOf(DriveScopes.DRIVE))
        credential.selectedAccount = account.account
        return Drive.Builder(
            NetHttpTransport(),
            GsonFactory.getDefaultInstance(),
            credential
        ).setApplicationName("SplitMate").build()
    }

    /** Creates the shared database file on the signed-in account's Drive. Returns file id. */
    suspend fun createSharedFile(context: Context, initialJson: String): String =
        withContext(Dispatchers.IO) {
            val drive = driveService(context)
            val meta = com.google.api.services.drive.model.File().apply {
                name = "splitmate-shared.json"
                mimeType = "application/json"
            }
            val content = ByteArrayContent("application/json", initialJson.toByteArray(Charsets.UTF_8))
            drive.files().create(meta, content).setFields("id").execute().id
        }

    suspend fun download(context: Context, fileId: String): String =
        withContext(Dispatchers.IO) {
            val drive = driveService(context)
            val out = ByteArrayOutputStream()
            drive.files().get(fileId).executeMediaAndDownloadTo(out)
            out.toString("UTF-8")
        }

    suspend fun upload(context: Context, fileId: String, json: String) {
        withContext(Dispatchers.IO) {
            val drive = driveService(context)
            val content = ByteArrayContent("application/json", json.toByteArray(Charsets.UTF_8))
            drive.files().update(fileId, null, content).execute()
        }
    }

    /**
     * Creates the shared media folder on the Admin's Drive. Payment proofs and
     * receipt photos are uploaded INTO this folder; because the Admin shares
     * the folder with every roommate, files inside inherit that permission and
     * are viewable by everyone.
     */
    suspend fun createFolder(context: Context, name: String): String =
        withContext(Dispatchers.IO) {
            val drive = driveService(context)
            val meta = com.google.api.services.drive.model.File().apply {
                this.name = name
                mimeType = "application/vnd.google-apps.folder"
            }
            drive.files().create(meta).setFields("id").execute().id
        }

    /** Uploads an image into the shared media folder. Returns the Drive file id. */
    suspend fun uploadImage(
        context: Context,
        folderId: String,
        bytes: ByteArray,
        mime: String,
        name: String
    ): String = withContext(Dispatchers.IO) {
        val drive = driveService(context)
        val meta = com.google.api.services.drive.model.File().apply {
            this.name = name
            parents = listOf(folderId)
        }
        val content = ByteArrayContent(mime, bytes)
        drive.files().create(meta, content).setFields("id").execute().id
    }

    /** Browser link anyone with folder access can open. */
    fun viewLink(driveId: String): String = "https://drive.google.com/file/d/$driveId/view"

    // One sync at a time across the whole app. The periodic pull loop and the
    // post-edit debounced sync both call this; without the lock they could
    // download/upload concurrently and one merge would clobber the other.
    private val syncMutex = kotlinx.coroutines.sync.Mutex()

    /**
     * Full sync: download remote -> merge with local (union by id, tombstoned
     * deletes) -> upload merged result. Safe to run from any device; if three
     * roommates each add expenses, everyone converges to the union of all.
     */
    suspend fun sync(context: Context): Result<Unit> = runCatching {
        val fileId = Repository.state.driveFileId ?: error("No shared file connected")
        syncMutex.withLock {
            val remoteJson = download(context, fileId)
            val mergedJson = Repository.mergeRemote(remoteJson)
            upload(context, fileId, mergedJson)
        }
    }
}
