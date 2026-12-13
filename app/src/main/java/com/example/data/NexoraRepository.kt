package com.example.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.R
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.example.model.AiModelConfig
import com.example.model.BOOTSTRAPPED_OWNER_EMAIL
import com.example.model.CreditPackage
import com.example.model.CreditTransaction
import com.example.model.GenerationRecord
import com.example.model.MobileMoneyProvider
import com.example.model.PlatformConfig
import com.example.model.SystemLog
import com.example.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

class NexoraRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val downloadClient = OkHttpClient()

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    private fun isCurrentUserOwner(): Boolean {
        val email = auth.currentUser?.email ?: return false
        return email.equals(BOOTSTRAPPED_OWNER_EMAIL, ignoreCase = true)
    }

    // --- USER PROFILE ---
    suspend fun ensureUserProfile(): Result<UserProfile> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not authenticated"))
        val path = "users/$uid"
        return try {
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()
            if (snap.exists()) {
                val existing = snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: UserProfile(userId = uid)
                return Result.success(existing)
            }
            val currentUser = auth.currentUser!!
            val email = currentUser.email ?: "user@nexora.local"
            val displayName = (currentUser.displayName?.takeIf { it.isNotBlank() } ?: email.substringBefore("@"))
                .take(100)
            val isOwner = email.equals(BOOTSTRAPPED_OWNER_EMAIL, ignoreCase = true) && currentUser.isEmailVerified
            val payload = mapOf(
                "userId" to uid,
                "email" to email,
                "displayName" to displayName,
                "role" to if (isOwner) "owner" else "user",
                "creditsBalance" to if (isOwner) 10000L else 25L,
                "totalGenerations" to 0L,
                "preferredLanguage" to "en",
                "darkTheme" to true,
                "accountStatus" to "active",
                "subscriptionTier" to if (isOwner) "owner" else "free",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            docRef.set(payload).await()
            if (isOwner) {
                seedDefaultsIfMissing().getOrNull()
            }
            val created = docRef.get().await()
                .toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: UserProfile(userId = uid, email = email, displayName = displayName)
            Result.success(created)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "User ID mismatch" }
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { it.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun updatePreferences(userId: String, displayName: String, language: String, darkTheme: Boolean): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Cannot edit another user's preferences" }
            db.collection("users").document(uid).update(
                mapOf(
                    "displayName" to displayName.trim().ifBlank { "Creator" }.take(100),
                    "preferredLanguage" to if (language == "sw") "sw" else "en",
                    "darkTheme" to darkTheme,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- GENERATIONS & ATOMIC CREDIT ACCOUNTING ---
    fun observeGenerations(userId: String): Flow<List<GenerationRecord>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "users/$uid/generations"
        emitAll(
            db.collection("users").document(uid).collection("generations")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(60)
                .snapshots()
                .map { snap -> snap.toObjects(GenerationRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createGenerationWithDebit(
        profile: UserProfile,
        record: GenerationRecord,
        creditCost: Long,
    ): Result<String> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val genId = "gen_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val genPath = "users/$uid/generations/$genId"
        return try {
            val isOwner = profile.ownerOrAdmin() || isCurrentUserOwner()
            val effectiveCharge = if (isOwner) 0L else creditCost
            if (!isOwner && profile.creditsBalance < effectiveCharge) {
                return Result.failure(IllegalStateException("Insufficient credits ($effectiveCharge required, ${profile.creditsBalance} available)."))
            }

            val batch = db.batch()
            val userRef = db.collection("users").document(uid)
            val genRef = userRef.collection("generations").document(genId)

            val genPayload = record.copy(
                userId = uid,
                creditsCharged = effectiveCharge,
                refunded = false,
            ).toCreateMap()
            batch.set(genRef, genPayload)

            if (effectiveCharge > 0L) {
                batch.update(
                    userRef,
                    mapOf(
                        "creditsBalance" to (profile.creditsBalance - effectiveCharge),
                        "totalGenerations" to (profile.totalGenerations + 1L),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                val txId = "tx_${UUID.randomUUID().toString().replace("-", "").take(16)}"
                val txRef = userRef.collection("transactions").document(txId)
                batch.set(
                    txRef,
                    CreditTransaction(
                        userId = uid,
                        txType = "DEBIT",
                        creditsDelta = -effectiveCharge,
                        amountTzs = 0L,
                        paymentMethod = "NONE",
                        status = "completed",
                        note = "${record.mediaType.uppercase()} · ${record.modelId} (${record.mode})".take(500),
                    ).toCreateMap()
                )
            } else if (isOwner) {
                batch.update(
                    userRef,
                    mapOf(
                        "totalGenerations" to (profile.totalGenerations + 1L),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            }

            batch.commit().await()
            Result.success(genId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, genPath)
            Result.failure(e)
        }
    }

    suspend fun updateGenerationStatus(
        userId: String,
        generationId: String,
        status: String,
        progressPercent: Long,
        workerJobId: String? = null,
        outputUrl: String? = null,
        localFilePath: String? = null,
        errorMessage: String? = null,
    ): Result<Unit> {
        val path = "users/$userId/generations/$generationId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val updates = mutableMapOf<String, Any>(
                "status" to status,
                "progressPercent" to progressPercent.coerceIn(0L, 100L),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            workerJobId?.takeIf { it.isNotBlank() }?.let { updates["workerJobId"] = it }
            outputUrl?.takeIf { it.isNotBlank() }?.let { updates["outputUrl"] = it }
            localFilePath?.takeIf { it.isNotBlank() }?.let { updates["localFilePath"] = it }
            errorMessage?.takeIf { it.isNotBlank() }?.let { updates["errorMessage"] = it.take(1000) }

            db.collection("users").document(uid)
                .collection("generations").document(generationId)
                .update(updates)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun failGenerationAndRefund(
        profile: UserProfile,
        generationId: String,
        creditsCharged: Long,
        errorMessage: String,
    ): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val genPath = "users/$uid/generations/$generationId"
        return try {
            val userRef = db.collection("users").document(uid)
            val genRef = userRef.collection("generations").document(generationId)

            val currentUserSnap = userRef.get().await()
            val currentCredits = currentUserSnap.getLong("creditsBalance") ?: profile.creditsBalance
            val genSnap = genRef.get().await()
            val alreadyRefunded = genSnap.getBoolean("refunded") ?: false

            val batch = db.batch()
            val shouldRefund = creditsCharged > 0L && !alreadyRefunded
            batch.update(
                genRef,
                mapOf(
                    "status" to "failed",
                    "refunded" to shouldRefund,
                    "errorMessage" to errorMessage.take(1000),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            if (shouldRefund) {
                batch.update(
                    userRef,
                    mapOf(
                        "creditsBalance" to (currentCredits + creditsCharged),
                        "lastRefundedGenerationId" to generationId,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                val txId = "tx_${UUID.randomUUID().toString().replace("-", "").take(16)}"
                batch.set(
                    userRef.collection("transactions").document(txId),
                    CreditTransaction(
                        userId = uid,
                        txType = "REFUND",
                        creditsDelta = creditsCharged,
                        amountTzs = 0L,
                        paymentMethod = "NONE",
                        status = "completed",
                        note = "Automatic refund for failed job $generationId".take(500),
                    ).toCreateMap()
                )
            }
            batch.commit().await()
            logSystemEvent("error", "generation", "$generationId failed: ${errorMessage.take(500)}")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, genPath)
            Result.failure(e)
        }
    }

    // --- TRANSACTIONS & TZS MOBILE MONEY ---
    fun observeTransactions(userId: String): Flow<List<CreditTransaction>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "users/$uid/transactions"
        emitAll(
            db.collection("users").document(uid).collection("transactions")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(50)
                .snapshots()
                .map { snap -> snap.toObjects(CreditTransaction::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun submitTzsPaymentRequest(
        pkg: CreditPackage,
        provider: MobileMoneyProvider,
        phoneNumber: String,
    ): Result<String> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val txId = "tx_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val path = "users/$uid/transactions/$txId"
        return try {
            val cleanPhone = phoneNumber.trim()
            require(cleanPhone.length in 9..20) { "Enter a valid Tanzanian phone number (+255...)" }
            val ref = "NX-${provider.wire.take(4)}-${UUID.randomUUID().toString().take(6).uppercase()}"
            val payload = CreditTransaction(
                userId = uid,
                txType = "PURCHASE",
                creditsDelta = pkg.credits,
                amountTzs = pkg.priceTzs,
                paymentMethod = provider.wire,
                paymentReference = ref,
                phoneNumber = cleanPhone,
                status = "pending_verification",
                note = "Package: ${pkg.title} (${pkg.credits} credits / TZS ${pkg.priceTzs})",
            ).toCreateMap()
            db.collection("users").document(uid).collection("transactions").document(txId).set(payload).await()
            Result.success(ref)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    // --- SHARED CATALOGS & CONFIG ---
    fun observePackages(): Flow<List<CreditPackage>> =
        db.collection("credit_packages")
            .snapshots()
            .map { snap ->
                snap.toObjects(CreditPackage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedBy { it.priceTzs }
            }

    fun observeModels(): Flow<List<AiModelConfig>> =
        db.collection("ai_models")
            .snapshots()
            .map { snap ->
                snap.toObjects(AiModelConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedBy { it.category }
            }

    fun observePlatformConfig(): Flow<PlatformConfig> =
        db.collection("platform_config").document("settings")
            .snapshots()
            .map { snap ->
                snap.toObject(PlatformConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: PlatformConfig()
            }

    // --- OWNER ADMINISTRATION ---
    fun observeAllUsers(): Flow<List<UserProfile>> =
        db.collection("users")
            .snapshots()
            .map { snap ->
                snap.toObjects(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.creditsBalance }
            }

    fun observeSystemLogs(): Flow<List<SystemLog>> =
        db.collection("system_logs")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(40)
            .snapshots()
            .map { snap -> snap.toObjects(SystemLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }

    suspend fun updatePlatformConfig(config: PlatformConfig): Result<Unit> {
        val path = "platform_config/settings"
        return try {
            requireUserId()
            val map = mapOf(
                "publicRegistration" to config.publicRegistration,
                "workerBaseUrl" to config.workerBaseUrl.trim().take(500),
                "storageMode" to config.storageMode,
                "storageEndpoint" to config.storageEndpoint?.takeIf { it.isNotBlank() },
                "imageCostCredits" to config.imageCostCredits,
                "video5sCostCredits" to config.video5sCostCredits,
                "video15sCostCredits" to config.video15sCostCredits,
                "video60sCostCredits" to config.video60sCostCredits,
                "audioCostCredits" to config.audioCostCredits,
                "upscaleCostCredits" to config.upscaleCostCredits,
                "tzsPerCredit" to config.tzsPerCredit,
                "livePaymentsActive" to config.livePaymentsActive,
                "updatedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null } as Map<String, Any>
            db.collection("platform_config").document("settings").set(map).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun ownerAdjustUserCredits(targetUser: UserProfile, delta: Long, reason: String): Result<Unit> {
        val path = "users/${targetUser.userId}"
        return try {
            requireUserId()
            val newBal = (targetUser.creditsBalance + delta).coerceAtLeast(0L)
            val batch = db.batch()
            val userRef = db.collection("users").document(targetUser.userId)
            batch.update(
                userRef,
                mapOf(
                    "creditsBalance" to newBal,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            val txId = "tx_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            batch.set(
                userRef.collection("transactions").document(txId),
                CreditTransaction(
                    userId = targetUser.userId,
                    txType = if (delta >= 0) "ADMIN_GRANT" else "ADMIN_DEDUCT",
                    creditsDelta = delta,
                    amountTzs = 0L,
                    paymentMethod = "ADMIN",
                    status = "completed",
                    note = reason.take(500),
                ).toCreateMap()
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun fetchPendingTransactions(users: List<UserProfile>): List<CreditTransaction> {
        val pending = mutableListOf<CreditTransaction>()
        for (u in users) {
            try {
                val snap = db.collection("users").document(u.userId)
                    .collection("transactions")
                    .whereEqualTo("status", "pending_verification")
                    .get()
                    .await()
                pending.addAll(snap.toObjects(CreditTransaction::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
        return pending
    }

    suspend fun ownerResolvePendingPayment(tx: CreditTransaction, approve: Boolean): Result<Unit> {
        val path = "users/${tx.userId}/transactions/${tx.id}"
        return try {
            requireUserId()
            val userRef = db.collection("users").document(tx.userId)
            val txRef = userRef.collection("transactions").document(tx.id)
            val userSnap = userRef.get().await()
            val currentCredits = userSnap.getLong("creditsBalance") ?: 0L

            val batch = db.batch()
            batch.update(
                txRef,
                mapOf(
                    "status" to if (approve) "completed" else "rejected",
                )
            )
            if (approve && tx.creditsDelta > 0L) {
                batch.update(
                    userRef,
                    mapOf(
                        "creditsBalance" to (currentCredits + tx.creditsDelta),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun ownerToggleModelEnabled(model: AiModelConfig, enabled: Boolean): Result<Unit> {
        val path = "ai_models/${model.id}"
        return try {
            requireUserId()
            db.collection("ai_models").document(model.id).update(
                mapOf(
                    "enabled" to enabled,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun logSystemEvent(severity: String, component: String, message: String) {
        val uid = auth.currentUser?.uid ?: return
        val logId = "log_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        try {
            db.collection("system_logs").document(logId).set(
                mapOf(
                    "userId" to uid,
                    "severity" to severity,
                    "component" to component.take(64),
                    "message" to message.take(2000),
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            ).await()
        } catch (_: Exception) {
        }
    }

    suspend fun seedDefaultsIfMissing(): Result<Unit> {
        return try {
            requireUserId()
            val cfgRef = db.collection("platform_config").document("settings")
            if (!cfgRef.get().await().exists()) {
                updatePlatformConfig(PlatformConfig())
            }
            val pkgSnap = db.collection("credit_packages").limit(1).get().await()
            if (pkgSnap.isEmpty) {
                val packages = listOf(
                    "pkg_starter" to mapOf("title" to "Starter Studio", "credits" to 40L, "priceTzs" to 10000L, "badge" to "Starter", "active" to true, "updatedAt" to FieldValue.serverTimestamp()),
                    "pkg_creator" to mapOf("title" to "Creator Pro", "credits" to 150L, "priceTzs" to 32000L, "badge" to "Popular", "active" to true, "updatedAt" to FieldValue.serverTimestamp()),
                    "pkg_press" to mapOf("title" to "NEXORA Press Studio", "credits" to 500L, "priceTzs" to 95000L, "badge" to "Best Value", "active" to true, "updatedAt" to FieldValue.serverTimestamp()),
                    "pkg_enterprise" to mapOf("title" to "Enterprise Agency", "credits" to 1500L, "priceTzs" to 260000L, "badge" to "Enterprise", "active" to true, "updatedAt" to FieldValue.serverTimestamp()),
                )
                packages.forEach { (id, data) ->
                    db.collection("credit_packages").document(id).set(data).await()
                }
            }
            val modSnap = db.collection("ai_models").limit(1).get().await()
            if (modSnap.isEmpty) {
                val models = listOf(
                    "gemini_nano_banana" to mapOf("modelKey" to "gemini-nano-banana-2.1", "displayName" to "Nano Banana 2.1 (Image)", "category" to "image", "licenseName" to "Firebase AI Logic", "minVramGb" to 0L, "supportsQuantization" to false, "creditMultiplier" to 1.0, "enabled" to true, "runtimeHost" to "firebase_ai_logic", "notes" to "Cloud image synthesis & editing", "updatedAt" to FieldValue.serverTimestamp()),
                    "flux_1_schnell" to mapOf("modelKey" to "flux-1-schnell", "displayName" to "FLUX.1 Schnell (GPU)", "category" to "image", "licenseName" to "Apache-2.0", "minVramGb" to 8L, "supportsQuantization" to true, "creditMultiplier" to 1.0, "enabled" to true, "runtimeHost" to "self_hosted_gpu_worker", "notes" to "Self-hosted 4-step photorealistic & poster generation", "updatedAt" to FieldValue.serverTimestamp()),
                    "sdxl_base" to mapOf("modelKey" to "sdxl-base-1.0", "displayName" to "Stable Diffusion XL", "category" to "image", "licenseName" to "CreativeML Open RAIL++-M", "minVramGb" to 6L, "supportsQuantization" to true, "creditMultiplier" to 1.0, "enabled" to true, "runtimeHost" to "self_hosted_gpu_worker", "notes" to "Self-hosted portraits, product photography & img2img", "updatedAt" to FieldValue.serverTimestamp()),
                    "wan_2_2" to mapOf("modelKey" to "wan-2.2", "displayName" to "Wan 2.2 Cinematic", "category" to "video", "licenseName" to "Apache-2.0", "minVramGb" to 16L, "supportsQuantization" to true, "creditMultiplier" to 1.5, "enabled" to true, "runtimeHost" to "self_hosted_gpu_worker", "notes" to "Flagship open-source text/image-to-video", "updatedAt" to FieldValue.serverTimestamp()),
                    "wan_2_1" to mapOf("modelKey" to "wan-2.1", "displayName" to "Wan 2.1 Fast 1.3B", "category" to "video", "licenseName" to "Apache-2.0", "minVramGb" to 8L, "supportsQuantization" to true, "creditMultiplier" to 1.0, "enabled" to true, "runtimeHost" to "self_hosted_gpu_worker", "notes" to "Lightweight 8GB VRAM video engine", "updatedAt" to FieldValue.serverTimestamp()),
                    "ltx_video" to mapOf("modelKey" to "ltx-video", "displayName" to "LTX-Video DiT", "category" to "video", "licenseName" to "LTX-Video Open License", "minVramGb" to 8L, "supportsQuantization" to true, "creditMultiplier" to 1.0, "enabled" to true, "runtimeHost" to "self_hosted_gpu_worker", "notes" to "Fast DiT video with first & last frame control", "updatedAt" to FieldValue.serverTimestamp()),
                    "hunyuan_video" to mapOf("modelKey" to "hunyuan-video", "displayName" to "HunyuanVideo", "category" to "video", "licenseName" to "Tencent Community License", "minVramGb" to 20L, "supportsQuantization" to true, "creditMultiplier" to 1.8, "enabled" to true, "runtimeHost" to "self_hosted_gpu_worker", "notes" to "Realistic human animation & cinema", "updatedAt" to FieldValue.serverTimestamp()),
                    "cogvideox_2b" to mapOf("modelKey" to "cogvideox-2b", "displayName" to "CogVideoX-2B", "category" to "video", "licenseName" to "Apache-2.0", "minVramGb" to 10L, "supportsQuantization" to true, "creditMultiplier" to 1.0, "enabled" to true, "runtimeHost" to "self_hosted_gpu_worker", "notes" to "Balanced open-source video diffusion", "updatedAt" to FieldValue.serverTimestamp()),
                    "mms_tts_swh" to mapOf("modelKey" to "mms-tts-swh", "displayName" to "MMS-TTS Swahili", "category" to "audio", "licenseName" to "CC-BY-NC-4.0", "minVramGb" to 0L, "supportsQuantization" to false, "creditMultiplier" to 1.0, "enabled" to true, "runtimeHost" to "self_hosted_gpu_worker", "notes" to "Natural Tanzanian Swahili voice synthesis", "updatedAt" to FieldValue.serverTimestamp()),
                )
                models.forEach { (id, data) ->
                    db.collection("ai_models").document(id).set(data).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- ZERO-PERMISSION DEVICE DOWNLOADS (MediaStore) ---
    suspend fun saveBitmapToDownloads(context: Context, bitmap: Bitmap, fileName: String): Result<Uri> =
        withContext(Dispatchers.IO) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, "$fileName.png")
                        put(MediaStore.Downloads.MIME_TYPE, "image/png")
                        put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/NexoraAI")
                    }
                    val resolver = context.contentResolver
                    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: error("Failed to allocate MediaStore download")
                    resolver.openOutputStream(uri)?.use { out ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                    }
                    Result.success(uri)
                } else {
                    val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "NexoraAI").apply { mkdirs() }
                    val file = File(dir, "$fileName.png")
                    FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    Result.success(Uri.fromFile(file))
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun downloadRemoteFileToDownloads(
        context: Context,
        fullUrl: String,
        fileName: String,
        mimeType: String,
    ): Result<Uri> = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder().url(fullUrl).build()
            val resp = downloadClient.newCall(req).execute()
            if (!resp.isSuccessful) error("Download failed: HTTP ${resp.code}")
            val bytes = resp.body?.bytes() ?: error("Empty response body")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/NexoraAI")
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("Failed to allocate MediaStore download")
                resolver.openOutputStream(uri)?.use { it.write(bytes) }
                Result.success(uri)
            } else {
                val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "NexoraAI").apply { mkdirs() }
                val file = File(dir, fileName)
                file.writeBytes(bytes)
                Result.success(Uri.fromFile(file))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
