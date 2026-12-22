package com.woojin.sharedcalendar.data

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import kotlinx.coroutines.tasks.await
import java.util.Locale
import kotlin.random.Random

/** 그룹 문서(groups/{groupId}) */
data class GroupData(
    val id: String = "",
    val name: String = "",
    val inviteCode: String = "",
    val ownerUid: String = "",
    val members: List<String> = emptyList(),
    val memberNames: Map<String, String> = emptyMap()
)

/** 공유 일정 문서(groups/{groupId}/events/{uid}_{calendarId}_{eventId}_{startMillis}) */
data class SharedEvent(
    val docId: String = "",
    val ownerUid: String = "",
    val ownerName: String = "",
    val calendarId: Long = 0L,
    val eventId: Long = 0L,
    val title: String = "",
    val startMillis: Long = 0L,
    val endMillis: Long = 0L,
    val allDay: Boolean = false,
    /** 속한 캘린더의 기본 색상(ARGB). 없거나 구버전 문서면 null입니다. */
    val calendarColor: Int? = null,
    /** 공휴일 캘린더 일정인지 여부. 날짜 칸 음영으로만 표시합니다. */
    val isHoliday: Boolean = false
)

/** 날짜별 추억 메모/사진 문서(groups/{groupId}/memories/{docId}) */
data class DayMemory(
    val docId: String = "",
    val date: String = "", // yyyy-MM-dd
    val text: String = "",
    /** 압축·리사이즈한 JPEG의 base64. 사진이 없으면 빈 문자열입니다. */
    val photoBase64: String = "",
    val authorUid: String = "",
    val authorName: String = "",
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L
)

/**
 * Firebase Auth(이메일/비밀번호)와 Firestore 그룹/일정 관리.
 *
 * Firestore 구조
 *  - invites/{code}                     : { groupId, createdBy, createdAt }
 *  - groups/{groupId}                   : { name, inviteCode, ownerUid, members[], memberNames{}, createdAt }
 *  - groups/{groupId}/events/{docId}    : { ownerUid, ownerName, calendarId, eventId, title, startMillis, endMillis, allDay, updatedAt }
 *      docId = "${ownerUid}_${calendarId}_${eventId}_${startMillis}" (반복 일정 회차 구분)
 *  - groups/{groupId}/memories/{docId}  : { date(yyyy-MM-dd), text, photoBase64?, authorUid, authorName, createdAt, updatedAt }
 *      날짜에 붙이는 추억 메모/사진. 사진은 압축한 JPEG base64로 문서 안에 저장합니다(문서 1MB 제한 고려).
 */
class GroupRepository {

    private val auth: FirebaseAuth
        get() = FirebaseAuth.getInstance()
    private val db: FirebaseFirestore
        get() = FirebaseFirestore.getInstance()

    val currentUid: String?
        get() = auth.currentUser?.uid

    // ---------------------------------------------------------------------
    // 인증
    // ---------------------------------------------------------------------

    suspend fun signIn(email: String, password: String): FirebaseUser {
        val result = auth.signInWithEmailAndPassword(email.trim(), password).await()
        return result.user ?: throw IllegalStateException("로그인 결과에 사용자 정보가 없습니다.")
    }

    suspend fun signUp(email: String, password: String, nickname: String): FirebaseUser {
        val cleanNickname = nickname.trim()
        val result = auth.createUserWithEmailAndPassword(email.trim(), password).await()
        val user = result.user ?: throw IllegalStateException("회원가입 결과에 사용자 정보가 없습니다.")
        try {
            val profile = UserProfileChangeRequest.Builder().setDisplayName(cleanNickname).build()
            user.updateProfile(profile).await()
        } catch (_: Exception) {
            // 닉네임은 로컬(AppPreferences)에도 저장되므로 실패해도 가입은 계속 진행합니다.
        }
        return user
    }

    fun signOut() {
        auth.signOut()
    }

    // ---------------------------------------------------------------------
    // 그룹 생성 / 참여 / 나가기
    // ---------------------------------------------------------------------

    /**
     * 새 그룹을 만들고 6자리 초대코드를 발급합니다.
     * 보안 규칙이 "초대 문서가 먼저 존재"할 것을 요구하므로 초대 문서를 먼저 쓰고 그룹 문서를 씁니다.
     */
    suspend fun createGroup(groupName: String, nickname: String): GroupData {
        val uid = auth.currentUser?.uid ?: throw IllegalStateException("로그인이 필요합니다.")
        val cleanName = groupName.trim()
        if (cleanName.isEmpty()) throw IllegalArgumentException("그룹 이름을 입력해 주세요.")
        if (cleanName.length > 40) throw IllegalArgumentException("그룹 이름은 40자 이내로 입력해 주세요.")
        val cleanNickname = nickname.trim().ifEmpty { "내 닉네임" }

        var code = ""
        var groupId = ""
        for (attempt in 0 until 8) {
            val candidate = generateInviteCode()
            val inviteRef = db.collection(COLLECTION_INVITES).document(candidate)
            val existing = inviteRef.get().await()
            if (existing.exists()) continue
            groupId = db.collection(COLLECTION_GROUPS).document().id
            inviteRef.set(
                mapOf(
                    "groupId" to groupId,
                    "createdBy" to uid,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            code = candidate
            break
        }
        if (code.isEmpty() || groupId.isEmpty()) {
            throw IllegalStateException("초대코드를 만들지 못했습니다. 잠시 후 다시 시도해 주세요.")
        }

        val memberNames = mapOf(uid to cleanNickname)
        val groupData = mapOf(
            "name" to cleanName,
            "inviteCode" to code,
            "ownerUid" to uid,
            "members" to listOf(uid),
            "memberNames" to memberNames,
            "createdAt" to FieldValue.serverTimestamp()
        )
        try {
            db.collection(COLLECTION_GROUPS).document(groupId).set(groupData).await()
        } catch (e: Exception) {
            // 그룹 문서 생성에 실패하면 초대 문서를 남기지 않도록 정리합니다.
            try {
                db.collection(COLLECTION_INVITES).document(code).delete().await()
            } catch (_: Exception) {
            }
            throw e
        }
        return GroupData(
            id = groupId,
            name = cleanName,
            inviteCode = code,
            ownerUid = uid,
            members = listOf(uid),
            memberNames = memberNames
        )
    }

    /**
     * 초대코드로 기존 그룹에 참여합니다.
     * invites/{code}에서 groupId를 찾은 뒤, 내 uid만 members에 추가하도록 그룹 문서를 갱신합니다.
     */
    suspend fun joinGroup(rawCode: String, nickname: String): GroupData {
        val uid = auth.currentUser?.uid ?: throw IllegalStateException("로그인이 필요합니다.")
        val code = rawCode.trim().uppercase(Locale.ROOT)
        if (code.length != INVITE_CODE_LENGTH) {
            throw IllegalArgumentException("초대코드는 6자리입니다.")
        }
        val cleanNickname = nickname.trim().ifEmpty { "멤버" }

        val inviteSnap = db.collection(COLLECTION_INVITES).document(code).get().await()
        if (!inviteSnap.exists()) {
            throw IllegalStateException("초대코드를 찾을 수 없습니다. 코드를 확인해 주세요.")
        }
        val groupId = inviteSnap.getString("groupId")
            ?: throw IllegalStateException("초대코드 정보가 올바르지 않습니다.")
        val groupRef = db.collection(COLLECTION_GROUPS).document(groupId)

        // 멤버만 그룹 문서를 읽을 수 있으므로, 읽힌다면 이미 이 그룹의 멤버입니다.
        val existingSnap: DocumentSnapshot? = try {
            groupRef.get().await()
        } catch (e: FirebaseFirestoreException) {
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) null else throw e
        }
        if (existingSnap != null && existingSnap.exists()) {
            return existingSnap.toGroupData(groupId)
        }

        try {
            groupRef.update(
                mapOf(
                    "members" to FieldValue.arrayUnion(uid),
                    "memberNames.$uid" to cleanNickname
                )
            ).await()
        } catch (e: FirebaseFirestoreException) {
            when (e.code) {
                FirebaseFirestoreException.Code.NOT_FOUND ->
                    throw IllegalStateException("그룹이 존재하지 않습니다. 초대코드를 다시 확인해 주세요.")
                FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                    throw IllegalStateException("이 초대코드로는 참여할 수 없습니다. (그룹이 삭제되었거나 정원이 찼을 수 있습니다.)")
                else -> throw e
            }
        }

        val joinedSnap = groupRef.get().await()
        return joinedSnap.toGroupData(groupId)
    }

    /**
     * 그룹에서 나가기 전에 내가 올린 일정 문서(ownerUid == uid)를 모두 삭제합니다.
     * 그룹 멤버 자격이 사라지면 아래 일정 삭제가 거부되므로 반드시 멤버십 해제보다 먼저 호출합니다.
     */
    suspend fun deleteMyEvents(groupId: String, uid: String) {
        val eventsCol = db.collection(COLLECTION_GROUPS).document(groupId).collection(COLLECTION_EVENTS)
        val myDocs = eventsCol.whereEqualTo("ownerUid", uid).get().await().documents
        if (myDocs.isEmpty()) return
        for (chunk in myDocs.chunked(BATCH_LIMIT)) {
            val batch = db.batch()
            for (doc in chunk) {
                batch.delete(doc.reference)
            }
            batch.commit().await()
        }
    }

    /**
     * 그룹 나가기: 내가 올린 일정을 모두 지우고 멤버 명단에서 나를 뺍니다.
     * 마지막 남은 멤버라면 초대코드(내가 만든 경우)와 그룹 문서도 정리합니다.
     */
    suspend fun leaveGroup(groupId: String) {
        val uid = auth.currentUser?.uid ?: return
        deleteMyEvents(groupId, uid)
        deleteMyMemories(groupId, uid)

        val groupRef = db.collection(COLLECTION_GROUPS).document(groupId)
        val snap: DocumentSnapshot? = try {
            groupRef.get().await()
        } catch (_: Exception) {
            null
        }
        val members = snap?.let { membersOf(it) } ?: emptyList()
        if (snap != null && snap.exists() && members.size <= 1) {
            val code = snap.getString("inviteCode")
            if (!code.isNullOrEmpty()) {
                try {
                    db.collection(COLLECTION_INVITES).document(code).delete().await()
                } catch (_: Exception) {
                    // 초대 문서는 만든 사람만 지울 수 있습니다. 지우지 못해도 그룹 정리는 계속합니다.
                }
            }
            try {
                groupRef.delete().await()
            } catch (_: Exception) {
            }
            return
        }

        try {
            groupRef.update(
                mapOf(
                    "members" to FieldValue.arrayRemove(uid),
                    "memberNames.$uid" to FieldValue.delete()
                )
            ).await()
        } catch (e: FirebaseFirestoreException) {
            // 이미 나간 상태(멤버 아님)이거나 그룹이 없으면 성공으로 간주합니다.
            if (e.code != FirebaseFirestoreException.Code.PERMISSION_DENIED &&
                e.code != FirebaseFirestoreException.Code.NOT_FOUND
            ) {
                throw e
            }
        }
    }

    // ---------------------------------------------------------------------
    // 날짜별 추억 메모/사진
    // ---------------------------------------------------------------------

    /** 날짜(yyyy-MM-dd)에 메모/사진을 추가합니다. 사진은 압축된 JPEG base64 문자열입니다. */
    suspend fun addMemory(
        groupId: String,
        date: String,
        text: String,
        photoBase64: String?,
        authorName: String
    ) {
        val uid = auth.currentUser?.uid ?: throw IllegalStateException("로그인이 필요합니다.")
        val data = mutableMapOf<String, Any>(
            "date" to date,
            "text" to text.trim().take(MAX_MEMORY_TEXT_LENGTH),
            "authorUid" to uid,
            "authorName" to authorName.trim().ifEmpty { "멤버" }.take(MAX_AUTHOR_NAME_LENGTH),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        if (!photoBase64.isNullOrEmpty()) {
            require(photoBase64.length <= MAX_PHOTO_BASE64_LENGTH) { "사진이 너무 큽니다." }
            data["photoBase64"] = photoBase64
        }
        db.collection(COLLECTION_GROUPS).document(groupId)
            .collection(COLLECTION_MEMORIES).add(data).await()
    }

    /**
     * 내 메모를 수정합니다. photoBase64가 null이면 기존 사진을 유지하고,
     * 빈 문자열이면 사진을 제거합니다.
     */
    suspend fun updateMemory(
        groupId: String,
        memoryId: String,
        text: String,
        photoBase64: String?
    ) {
        val uid = auth.currentUser?.uid ?: throw IllegalStateException("로그인이 필요합니다.")
        val data = mutableMapOf<String, Any>(
            "text" to text.trim().take(MAX_MEMORY_TEXT_LENGTH),
            "authorUid" to uid,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        when {
            photoBase64 == null -> Unit // 기존 사진 유지
            photoBase64.isEmpty() -> data["photoBase64"] = FieldValue.delete()
            else -> {
                require(photoBase64.length <= MAX_PHOTO_BASE64_LENGTH) { "사진이 너무 큽니다." }
                data["photoBase64"] = photoBase64
            }
        }
        db.collection(COLLECTION_GROUPS).document(groupId)
            .collection(COLLECTION_MEMORIES).document(memoryId).update(data).await()
    }

    suspend fun deleteMemory(groupId: String, memoryId: String) {
        db.collection(COLLECTION_GROUPS).document(groupId)
            .collection(COLLECTION_MEMORIES).document(memoryId).delete().await()
    }

    /** 그룹 나가기 전에 내가 남긴 메모/사진을 모두 삭제합니다. */
    suspend fun deleteMyMemories(groupId: String, uid: String) {
        val col = db.collection(COLLECTION_GROUPS).document(groupId).collection(COLLECTION_MEMORIES)
        val myDocs = col.whereEqualTo("authorUid", uid).get().await().documents
        if (myDocs.isEmpty()) return
        for (chunk in myDocs.chunked(BATCH_LIMIT)) {
            val batch = db.batch()
            for (doc in chunk) batch.delete(doc.reference)
            batch.commit().await()
        }
    }

    /** 그룹 전체의 추억 메모/사진을 날짜 오름차순으로 실시간 구독합니다. */
    fun listenMemories(
        groupId: String,
        onData: (List<DayMemory>) -> Unit,
        onError: (String) -> Unit
    ): ListenerRegistration {
        return db.collection(COLLECTION_GROUPS).document(groupId).collection(COLLECTION_MEMORIES)
            .orderBy("date", Query.Direction.ASCENDING)
            .addSnapshotListener { snap, error ->
                if (error != null) {
                    onError(error.localizedMessage ?: "추억 메모를 불러오지 못했습니다.")
                    return@addSnapshotListener
                }
                val memories = snap?.documents?.map { d ->
                    DayMemory(
                        docId = d.id,
                        date = d.getString("date") ?: "",
                        text = d.getString("text") ?: "",
                        photoBase64 = d.getString("photoBase64") ?: "",
                        authorUid = d.getString("authorUid") ?: "",
                        authorName = d.getString("authorName") ?: "멤버",
                        createdAtMillis = d.getTimestamp("createdAt")?.toDate()?.time ?: 0L,
                        updatedAtMillis = d.getTimestamp("updatedAt")?.toDate()?.time ?: 0L
                    )
                }.orEmpty()
                    .sortedWith(compareBy({ it.date }, { it.createdAtMillis }))
                onData(memories)
            }
    }

    // ---------------------------------------------------------------------
    // 실시간 구독
    // ---------------------------------------------------------------------

    fun listenGroup(
        groupId: String,
        onData: (GroupData?) -> Unit,
        onError: (String) -> Unit
    ): ListenerRegistration {
        return db.collection(COLLECTION_GROUPS).document(groupId)
            .addSnapshotListener { snap, error ->
                if (error != null) {
                    onError(error.localizedMessage ?: "그룹 정보를 불러오지 못했습니다.")
                    return@addSnapshotListener
                }
                if (snap == null || !snap.exists()) {
                    onData(null)
                } else {
                    onData(snap.toGroupData(groupId))
                }
            }
    }

    /** 그룹 멤버 전체의 공유 일정을 시작 시각 오름차순으로 실시간 구독합니다. */
    fun listenEvents(
        groupId: String,
        onData: (List<SharedEvent>) -> Unit,
        onError: (String) -> Unit
    ): ListenerRegistration {
        return db.collection(COLLECTION_GROUPS).document(groupId).collection(COLLECTION_EVENTS)
            .orderBy("startMillis", Query.Direction.ASCENDING)
            .addSnapshotListener { snap, error ->
                if (error != null) {
                    onError(error.localizedMessage ?: "공유 일정을 불러오지 못했습니다.")
                    return@addSnapshotListener
                }
                val events = snap?.documents?.map { d ->
                    val start = d.getLong("startMillis") ?: 0L
                    SharedEvent(
                        docId = d.id,
                        ownerUid = d.getString("ownerUid") ?: "",
                        ownerName = d.getString("ownerName") ?: "멤버",
                        calendarId = d.getLong("calendarId") ?: 0L,
                        eventId = d.getLong("eventId") ?: 0L,
                        title = d.getString("title") ?: "(제목 없음)",
                        startMillis = start,
                        endMillis = d.getLong("endMillis") ?: start,
                        allDay = d.getBoolean("allDay") ?: false,
                        calendarColor = d.getLong("calendarColor")?.toInt()?.takeIf { it != 0 },
                        isHoliday = d.getBoolean("isHoliday") ?: false
                    )
                }.orEmpty()
                    // 중복 방지: 문서 ID가 같거나 같은 일정(멤버+캘린더+일정+시작 시각)이
                    // 겹쳐 들어와도 화면에는 한 번만 보여줍니다.
                    .distinctBy { it.docId }
                    .distinctBy { listOf(it.ownerUid, it.calendarId, it.eventId, it.startMillis) }
                onData(events)
            }
    }

    // ---------------------------------------------------------------------
    // 내부 도우미
    // ---------------------------------------------------------------------

    private fun DocumentSnapshot.toGroupData(groupId: String): GroupData {
        val rawNames = get("memberNames") as? Map<*, *>
        val names = rawNames?.entries?.associate { entry ->
            entry.key.toString() to (entry.value?.toString() ?: "")
        } ?: emptyMap()
        return GroupData(
            id = groupId,
            name = getString("name") ?: "공유 캘린더",
            inviteCode = getString("inviteCode") ?: "",
            ownerUid = getString("ownerUid") ?: "",
            members = membersOf(this),
            memberNames = names
        )
    }

    private fun membersOf(snap: DocumentSnapshot): List<String> {
        val raw = snap.get("members") as? List<*> ?: return emptyList()
        return raw.filterIsInstance<String>()
    }

    private fun generateInviteCode(): String {
        val builder = StringBuilder(INVITE_CODE_LENGTH)
        repeat(INVITE_CODE_LENGTH) {
            builder.append(INVITE_ALPHABET[Random.nextInt(INVITE_ALPHABET.length)])
        }
        return builder.toString()
    }

    private companion object {
        const val COLLECTION_GROUPS = "groups"
        const val COLLECTION_EVENTS = "events"
        const val COLLECTION_MEMORIES = "memories"
        const val MAX_MEMORY_TEXT_LENGTH = 500
        const val MAX_AUTHOR_NAME_LENGTH = 30
        // Firestore 문서 1MB 제한을 고려한 base64 상한(약 487KB 바이너리)
        const val MAX_PHOTO_BASE64_LENGTH = 650_000
        const val COLLECTION_INVITES = "invites"
        const val INVITE_CODE_LENGTH = 6
        const val BATCH_LIMIT = 400
        // 헷갈리는 문자(0/O, 1/I)를 뺀 32문자 집합
        const val INVITE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    }
}
