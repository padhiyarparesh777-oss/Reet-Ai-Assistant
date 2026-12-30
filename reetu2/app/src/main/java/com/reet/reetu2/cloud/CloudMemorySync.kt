package com.reet.reetu2.cloud

import com.reet.reetu2.ai.JsonHttp
import com.reet.reetu2.ai.MemoryEngine
import com.reet.reetu2.ai.ProviderFactory
import com.reet.reetu2.core.AppSettings
import com.reet.reetu2.core.MemoryItem
import com.reet.reetu2.core.MemorySyncSummary
import com.reet.reetu2.data.MemoryRepository
import com.reet.reetu2.security.SecretsStore
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

/**
 * Pure REST Cloud Sync supporting:
 * 1) Firebase Realtime Database REST (`https://<project>.firebaseio.com`)
 * 2) Firebase Identity Toolkit + Cloud Firestore REST API
 * 3) Reetu2.0 backend proxy (`/v1/memories`)
 */
class CloudMemorySync(
    private val memoryRepository: MemoryRepository,
    private val secretsStore: SecretsStore,
) {
    data class AuthSession(
        val email: String,
        val userId: String,
    )

    fun firebaseApiKey(): String = secretsStore.get(SecretsStore.KEY_FIREBASE_API_KEY)
    fun setFirebaseApiKey(key: String) = secretsStore.put(SecretsStore.KEY_FIREBASE_API_KEY, key.trim())

    fun firebaseDbSecret(): String = secretsStore.get(SecretsStore.KEY_FIREBASE_DB_SECRET)
    fun setFirebaseDbSecret(secret: String) = secretsStore.put(SecretsStore.KEY_FIREBASE_DB_SECRET, secret.trim())

    fun isSignedIn(settings: AppSettings): Boolean =
        settings.firebaseUserId.isNotBlank() &&
            (secretsStore.has(SecretsStore.KEY_FIREBASE_ID_TOKEN) || secretsStore.has(SecretsStore.KEY_FIREBASE_REFRESH_TOKEN))

    fun signOut() {
        secretsStore.remove(SecretsStore.KEY_FIREBASE_ID_TOKEN)
        secretsStore.remove(SecretsStore.KEY_FIREBASE_REFRESH_TOKEN)
    }

    suspend fun signUpFirebase(email: String, password: String): AuthSession =
        authenticateFirebase("accounts:signUp", email, password)

    suspend fun signInFirebase(email: String, password: String): AuthSession =
        authenticateFirebase("accounts:signInWithPassword", email, password)

    /** Links a real Google ID token to Firebase Auth so cloud sync can use it. */
    suspend fun signInWithGoogle(idToken: String): AuthSession {
        val apiKey = firebaseApiKey()
        require(apiKey.isNotBlank()) { "Save a Firebase Web API key first to link Google sign-in with cloud sync." }
        val resp = JsonHttp.post(
            url = "https://identitytoolkit.googleapis.com/v1/accounts:signInWithIdp?key=${enc(apiKey)}",
            body = ProfileIdentity.buildFirebaseIdpRequestJson(idToken),
            timeoutMs = 20_000,
        )
        if (!resp.ok) {
            val msg = ProfileIdentity.parseFirebaseError(resp.body).ifBlank { "HTTP ${resp.code}" }
            throw IllegalStateException("Firebase Google sign-in failed: $msg")
        }
        val session = ProfileIdentity.parseFirebaseIdpResponse(resp.body)
            ?: throw IllegalStateException("Firebase Google sign-in returned an incomplete response.")
        secretsStore.put(SecretsStore.KEY_FIREBASE_ID_TOKEN, session.idToken)
        if (session.refreshToken.isNotBlank()) {
            secretsStore.put(SecretsStore.KEY_FIREBASE_REFRESH_TOKEN, session.refreshToken)
        }
        return AuthSession(email = session.email, userId = session.userId)
    }

    private suspend fun authenticateFirebase(endpoint: String, email: String, password: String): AuthSession {
        val apiKey = firebaseApiKey()
        require(apiKey.isNotBlank()) { "Save your Firebase Web API key first." }
        val payload = JSONObject()
            .put("email", email.trim())
            .put("password", password)
            .put("returnSecureToken", true)
        val resp = JsonHttp.post(
            url = "https://identitytoolkit.googleapis.com/v1/$endpoint?key=${enc(apiKey)}",
            body = payload.toString(),
        )
        val json = runCatching { JSONObject(resp.body) }.getOrNull()
        if (!resp.ok) {
            val msg = json?.optJSONObject("error")?.optString("message").orEmpty().ifBlank { "HTTP ${resp.code}" }
            throw IllegalStateException("Firebase Auth failed: $msg")
        }
        val idToken = json?.optString("idToken").orEmpty()
        val refreshToken = json?.optString("refreshToken").orEmpty()
        val uid = json?.optString("localId").orEmpty()
        val resolvedEmail = json?.optString("email").orEmpty().ifBlank { email.trim() }
        require(idToken.isNotBlank() && uid.isNotBlank()) { "Firebase Auth returned an incomplete response." }
        secretsStore.put(SecretsStore.KEY_FIREBASE_ID_TOKEN, idToken)
        if (refreshToken.isNotBlank()) {
            secretsStore.put(SecretsStore.KEY_FIREBASE_REFRESH_TOKEN, refreshToken)
        }
        return AuthSession(email = resolvedEmail, userId = uid)
    }

    private suspend fun freshIdToken(): String {
        val current = secretsStore.get(SecretsStore.KEY_FIREBASE_ID_TOKEN)
        val refresh = secretsStore.get(SecretsStore.KEY_FIREBASE_REFRESH_TOKEN)
        val apiKey = firebaseApiKey()
        if (refresh.isBlank() || apiKey.isBlank()) return current

        val payload = JSONObject()
            .put("grant_type", "refresh_token")
            .put("refresh_token", refresh)
        val resp = JsonHttp.post(
            url = "https://securetoken.googleapis.com/v1/token?key=${enc(apiKey)}",
            body = payload.toString(),
            timeoutMs = 20_000,
        )
        if (!resp.ok) return current
        val json = runCatching { JSONObject(resp.body) }.getOrNull() ?: return current
        val newId = json.optString("id_token")
        val newRefresh = json.optString("refresh_token")
        if (newId.isNotBlank()) secretsStore.put(SecretsStore.KEY_FIREBASE_ID_TOKEN, newId)
        if (newRefresh.isNotBlank()) secretsStore.put(SecretsStore.KEY_FIREBASE_REFRESH_TOKEN, newRefresh)
        return newId.ifBlank { current }
    }

    suspend fun syncMemories(settings: AppSettings): MemorySyncSummary {
        return when {
            settings.firebaseDbUrl.isNotBlank() -> syncRealtimeDb(settings)
            settings.firebaseProjectId.isNotBlank() && firebaseApiKey().isNotBlank() && settings.firebaseUserId.isNotBlank() ->
                syncFirestore(settings)
            settings.proxyEnabled && settings.proxyUrl.isNotBlank() -> syncProxy(settings)
            else -> throw IllegalStateException(
                "Configure Firebase Realtime DB URL, Firebase Project + Sign-in, or Backend Proxy first.",
            )
        }
    }

    private suspend fun syncRealtimeDb(settings: AppSettings): MemorySyncSummary {
        val baseUrl = settings.firebaseDbUrl.trim().trimEnd('/')
        val uid = settings.firebaseUserId.trim().ifBlank { "default_user" }
        val authToken = firebaseDbSecret().ifBlank { freshIdToken() }
        val authQuery = if (authToken.isNotBlank()) "?auth=${enc(authToken)}" else ""
        val nodeUrl = "$baseUrl/reet_memories/$uid.json$authQuery"

        val local = memoryRepository.list()
        val remoteResp = JsonHttp.get(nodeUrl)
        if (!remoteResp.ok) {
            throw IllegalStateException("Firebase Realtime DB GET failed (HTTP ${remoteResp.code}): ${remoteResp.body.take(200)}")
        }

        val remoteMap = parseRtdbMemories(remoteResp.body)
        val merged = mergeMemories(local, remoteMap.values)
        var pulled = 0
        merged.toPull.forEach { item ->
            memoryRepository.upsertRemote(item)
            pulled++
        }

        val pushObj = JSONObject()
        merged.toPush.forEach { item ->
            pushObj.put(
                item.docId,
                JSONObject()
                    .put("fact", item.fact)
                    .put("category", item.category)
                    .put("keywords", item.keywords)
                    .put("source", item.source)
                    .put("createdAt", item.createdAt)
                    .put("updatedAt", item.updatedAt),
            )
        }
        if (merged.toPush.isNotEmpty()) {
            val patchResp = JsonHttp.patch(nodeUrl, body = pushObj.toString())
            if (!patchResp.ok) {
                throw IllegalStateException("Firebase Realtime DB save failed (HTTP ${patchResp.code}): ${patchResp.body.take(200)}")
            }
            memoryRepository.markSynced(merged.toPush.map { it.docId })
        }

        return MemorySyncSummary(
            pushed = merged.toPush.size,
            pulled = pulled,
            providerLabel = "Firebase Realtime DB",
        )
    }

    private suspend fun syncFirestore(settings: AppSettings): MemorySyncSummary {
        val idToken = freshIdToken()
        require(idToken.isNotBlank()) { "Sign in to Firebase Auth first." }
        val headers = mapOf("Authorization" to "Bearer $idToken")
        val collectionUrl =
            "https://firestore.googleapis.com/v1/projects/${enc(settings.firebaseProjectId.trim())}" +
                "/databases/(default)/documents/users/${enc(settings.firebaseUserId.trim())}/memories?pageSize=200"

        val remoteResp = JsonHttp.get(collectionUrl, headers)
        if (!remoteResp.ok) {
            throw IllegalStateException("Firestore read failed (HTTP ${remoteResp.code}): ${remoteResp.body.take(240)}")
        }
        val remoteItems = parseFirestoreList(remoteResp.body)
        val local = memoryRepository.list()
        val merged = mergeMemories(local, remoteItems)

        var pulled = 0
        merged.toPull.forEach { item ->
            memoryRepository.upsertRemote(item)
            pulled++
        }

        var pushed = 0
        merged.toPush.forEach { item ->
            val docUrl =
                "https://firestore.googleapis.com/v1/projects/${enc(settings.firebaseProjectId.trim())}" +
                    "/databases/(default)/documents/users/${enc(settings.firebaseUserId.trim())}/memories/${enc(item.docId)}"
            val docBody = JSONObject().put(
                "fields",
                JSONObject()
                    .put("fact", JSONObject().put("stringValue", item.fact))
                    .put("category", JSONObject().put("stringValue", item.category))
                    .put("keywords", JSONObject().put("stringValue", item.keywords))
                    .put("source", JSONObject().put("stringValue", item.source))
                    .put("createdAt", JSONObject().put("integerValue", item.createdAt.toString()))
                    .put("updatedAt", JSONObject().put("integerValue", item.updatedAt.toString())),
            )
            val resp = JsonHttp.patch(docUrl, headers, docBody.toString())
            if (!resp.ok) {
                throw IllegalStateException("Firestore write failed (HTTP ${resp.code}): ${resp.body.take(200)}")
            }
            memoryRepository.markSynced(listOf(item.docId))
            pushed++
        }

        return MemorySyncSummary(
            pushed = pushed,
            pulled = pulled,
            providerLabel = "Firebase Firestore",
        )
    }

    private suspend fun syncProxy(settings: AppSettings): MemorySyncSummary {
        val base = ProviderFactory.proxyBaseUrl(settings.proxyUrl)
        val url = "$base/memories"
        val token = secretsStore.get(SecretsStore.KEY_PROXY)
        val headers = if (token.isNotBlank()) mapOf("Authorization" to "Bearer $token") else emptyMap()

        val remoteResp = JsonHttp.get(url, headers)
        if (!remoteResp.ok) {
            throw IllegalStateException("Backend memory sync failed (HTTP ${remoteResp.code}): ${remoteResp.body.take(200)}")
        }
        val remoteJson = JSONObject(remoteResp.body)
        val arr = remoteJson.optJSONArray("memories") ?: JSONArray()
        val remoteItems = buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val fact = obj.optString("fact").trim()
                if (fact.isEmpty()) continue
                val docId = obj.optString("doc_id").ifBlank { MemoryEngine.stableDocId(fact) }
                add(
                    MemoryItem(
                        docId = docId,
                        fact = fact,
                        category = obj.optString("category", MemoryEngine.inferCategory(fact)),
                        keywords = obj.optString("keywords", MemoryEngine.extractKeywords(fact)),
                        source = obj.optString("source", "cloud"),
                        createdAt = obj.optLong("created_at", System.currentTimeMillis()),
                        updatedAt = obj.optLong("updated_at", System.currentTimeMillis()),
                        synced = true,
                    ),
                )
            }
        }

        val merged = mergeMemories(memoryRepository.list(), remoteItems)
        var pulled = 0
        merged.toPull.forEach { item ->
            memoryRepository.upsertRemote(item)
            pulled++
        }

        if (merged.toPush.isNotEmpty()) {
            val pushArr = JSONArray()
            merged.toPush.forEach { item ->
                pushArr.put(
                    JSONObject()
                        .put("doc_id", item.docId)
                        .put("fact", item.fact)
                        .put("category", item.category)
                        .put("keywords", item.keywords)
                        .put("source", item.source)
                        .put("created_at", item.createdAt)
                        .put("updated_at", item.updatedAt),
                )
            }
            val postResp = JsonHttp.post(url, headers, JSONObject().put("memories", pushArr).toString())
            if (!postResp.ok) {
                throw IllegalStateException("Backend memory save failed (HTTP ${postResp.code}): ${postResp.body.take(200)}")
            }
            memoryRepository.markSynced(merged.toPush.map { it.docId })
        }

        return MemorySyncSummary(
            pushed = merged.toPush.size,
            pulled = pulled,
            providerLabel = "Reet Backend Proxy",
        )
    }

    private data class MergePlan(
        val toPull: List<MemoryItem>,
        val toPush: List<MemoryItem>,
    )

    private fun mergeMemories(local: List<MemoryItem>, remote: Collection<MemoryItem>): MergePlan {
        val localByDoc = local.associateBy { it.docId }
        val remoteByDoc = remote.associateBy { it.docId }

        val toPull = remote.filter { r ->
            val l = localByDoc[r.docId]
            l == null || r.updatedAt > l.updatedAt
        }
        val toPush = local.filter { l ->
            val r = remoteByDoc[l.docId]
            r == null || l.updatedAt > r.updatedAt || !l.synced
        }
        return MergePlan(toPull = toPull, toPush = toPush)
    }

    private fun parseRtdbMemories(body: String): Map<String, MemoryItem> {
        val trimmed = body.trim()
        if (trimmed.isEmpty() || trimmed == "null") return emptyMap()
        val root = runCatching { JSONObject(trimmed) }.getOrNull() ?: return emptyMap()
        val out = linkedMapOf<String, MemoryItem>()
        val keys = root.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val obj = root.optJSONObject(key) ?: continue
            val fact = obj.optString("fact").trim()
            if (fact.isEmpty()) continue
            val docId = key.ifBlank { MemoryEngine.stableDocId(fact) }
            out[docId] = MemoryItem(
                docId = docId,
                fact = fact,
                category = obj.optString("category", MemoryEngine.inferCategory(fact)),
                keywords = obj.optString("keywords", MemoryEngine.extractKeywords(fact)),
                source = obj.optString("source", "cloud"),
                createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                updatedAt = obj.optLong("updatedAt", System.currentTimeMillis()),
                synced = true,
            )
        }
        return out
    }

    private fun parseFirestoreList(body: String): List<MemoryItem> {
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return emptyList()
        val docs = root.optJSONArray("documents") ?: return emptyList()
        return buildList {
            for (i in 0 until docs.length()) {
                val doc = docs.optJSONObject(i) ?: continue
                val fields = doc.optJSONObject("fields") ?: continue
                val fact = fields.optJSONObject("fact")?.optString("stringValue")?.trim().orEmpty()
                if (fact.isEmpty()) continue
                val docId = doc.optString("name").substringAfterLast('/').ifBlank { MemoryEngine.stableDocId(fact) }
                add(
                    MemoryItem(
                        docId = docId,
                        fact = fact,
                        category = fields.optJSONObject("category")?.optString("stringValue") ?: MemoryEngine.inferCategory(fact),
                        keywords = fields.optJSONObject("keywords")?.optString("stringValue") ?: MemoryEngine.extractKeywords(fact),
                        source = fields.optJSONObject("source")?.optString("stringValue") ?: "cloud",
                        createdAt = fields.optJSONObject("createdAt")?.optString("integerValue")?.toLongOrNull()
                            ?: System.currentTimeMillis(),
                        updatedAt = fields.optJSONObject("updatedAt")?.optString("integerValue")?.toLongOrNull()
                            ?: System.currentTimeMillis(),
                        synced = true,
                    ),
                )
            }
        }
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")
}
