package com.splitmate.app.firebase

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.messaging.FirebaseMessaging
import com.splitmate.app.data.Repository

/**
 * Realtime layer on Firestore (chat rooms + push-notification events).
 * Everything here is a no-op until FirebaseConfig is filled in, so the
 * rest of the app never depends on Firebase being set up.
 *
 * Data layout (group id = the shared Drive file id):
 *   groups/{gid}/chats/{chatId}                       -> name, memberEmails[], createdBy
 *   groups/{gid}/chats/{chatId}/messages/{messageId}  -> senderEmail, text, timestamp
 *   groups/{gid}/events/{eventId}                     -> type, title, body (Cloud
 *                                                        Function fans these out as FCM)
 */
object FirebaseHub {

    data class ChatRoom(
        val id: String,
        val name: String,
        /** Empty list = everyone in the group. */
        val memberEmails: List<String>,
        val createdBy: String
    )

    data class ChatMsg(
        val id: String,
        val senderEmail: String,
        val text: String,
        val timestamp: Long
    )

    var chatRooms by mutableStateOf<List<ChatRoom>>(emptyList())
        private set
    var messages by mutableStateOf<List<ChatMsg>>(emptyList())
        private set
    var signedIn by mutableStateOf(false)
        private set

    private var roomsListener: ListenerRegistration? = null
    private var msgListener: ListenerRegistration? = null

    private val available: Boolean get() = FirebaseConfig.isConfigured

    private fun gid(): String? = Repository.state.driveFileId

    private fun db() = FirebaseFirestore.getInstance()

    /** Anonymous Firebase sign-in (enable Anonymous auth in the console). */
    fun ensureSignedIn(onReady: () -> Unit = {}) {
        if (!available) return
        val auth = FirebaseAuth.getInstance()
        if (auth.currentUser != null) {
            signedIn = true
            onReady()
            return
        }
        auth.signInAnonymously().addOnCompleteListener {
            signedIn = it.isSuccessful
            if (it.isSuccessful) onReady()
        }
    }

    /** Subscribe this phone to the group's push topic. */
    fun subscribePush() {
        if (!available) return
        val g = gid() ?: return
        runCatching { FirebaseMessaging.getInstance().subscribeToTopic("g_$g") }
    }

    /**
     * Writes an event doc; the Cloud Function (see firebase-functions/) sends
     * it to everyone's phones as a push notification. Fire-and-forget.
     */
    fun postEvent(type: String, title: String, body: String) {
        if (!available || !signedIn) return
        val g = gid() ?: return
        runCatching {
            db().collection("groups").document(g).collection("events").add(
                mapOf(
                    "type" to type,
                    "title" to title,
                    "body" to body,
                    "topic" to "g_$g",
                    "senderEmail" to (Repository.currentUserEmail ?: ""),
                    "timestamp" to FieldValue.serverTimestamp()
                )
            )
        }
    }

    // ---------------- Chat rooms ----------------

    fun startObservingRooms() {
        if (!available) return
        val g = gid() ?: return
        roomsListener?.remove()
        roomsListener = db().collection("groups").document(g).collection("chats")
            .addSnapshotListener { snap, _ ->
                if (snap == null) return@addSnapshotListener
                val me = Repository.currentUserEmail?.lowercase() ?: return@addSnapshotListener
                chatRooms = snap.documents.mapNotNull { d ->
                    val members = (d.get("memberEmails") as? List<*>)
                        ?.filterIsInstance<String>() ?: emptyList()
                    ChatRoom(
                        id = d.id,
                        name = d.getString("name") ?: "Chat",
                        memberEmails = members,
                        createdBy = d.getString("createdBy") ?: ""
                    )
                }.filter { room ->
                    // You see a chat if it's for everyone, you're in it,
                    // you created it, or you're the Admin.
                    room.memberEmails.isEmpty() ||
                        room.memberEmails.any { it.equals(me, true) } ||
                        room.createdBy.equals(me, true) ||
                        Repository.isAdmin
                }.sortedBy { it.name }
            }
    }

    fun stopObservingRooms() {
        roomsListener?.remove()
        roomsListener = null
    }

    fun createChat(name: String, memberEmails: List<String>) {
        if (!available || !signedIn) return
        val g = gid() ?: return
        val me = Repository.currentUserEmail?.lowercase() ?: return
        runCatching {
            db().collection("groups").document(g).collection("chats").add(
                mapOf(
                    "name" to name.trim().ifBlank { "Chat" },
                    "memberEmails" to memberEmails.map { it.lowercase() },
                    "createdBy" to me,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
        }
    }

    // ---------------- Messages ----------------

    fun startObservingMessages(chatId: String) {
        if (!available) return
        val g = gid() ?: return
        msgListener?.remove()
        messages = emptyList()
        msgListener = db().collection("groups").document(g)
            .collection("chats").document(chatId).collection("messages")
            .orderBy("timestamp", Query.Direction.ASCENDING)
            .limitToLast(200)
            .addSnapshotListener { snap, _ ->
                if (snap == null) return@addSnapshotListener
                messages = snap.documents.map { d ->
                    ChatMsg(
                        id = d.id,
                        senderEmail = d.getString("senderEmail") ?: "?",
                        text = d.getString("text") ?: "",
                        timestamp = d.getTimestamp("timestamp")?.toDate()?.time
                            ?: System.currentTimeMillis()
                    )
                }
            }
    }

    fun stopObservingMessages() {
        msgListener?.remove()
        msgListener = null
        messages = emptyList()
    }

    fun sendMessage(chatId: String, chatName: String, text: String) {
        if (!available || !signedIn) return
        val g = gid() ?: return
        val me = Repository.currentUserEmail?.lowercase() ?: return
        val t = text.trim()
        if (t.isEmpty()) return
        runCatching {
            db().collection("groups").document(g)
                .collection("chats").document(chatId).collection("messages").add(
                    mapOf(
                        "senderEmail" to me,
                        "text" to t,
                        "timestamp" to FieldValue.serverTimestamp()
                    )
                )
        }
        postEvent("chat", chatName, "${Repository.personNameByEmail(me)}: $t")
    }
}
