package vn.udn.ute.tripmate.data.remote.firestore

import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import vn.udn.ute.tripmate.utils.CrashReporter

/** Snapshot listener bọc callbackFlow: awaitClose luôn gỡ listener, không rò rỉ (quy tắc 2, Mục 2.3). */
fun Query.snapshotFlow(): Flow<QuerySnapshot> =
    callbackFlow {
        val registration =
            addSnapshotListener { snapshot, error ->
                if (error != null) {
                    CrashReporter.recordNonFatal(error) // Mục 12.8: non-fatal cho mọi FirebaseFirestoreException
                    close(error) // PERMISSION_DENIED: SessionViewModel bắt và đưa về Trang chủ
                } else if (snapshot != null) {
                    trySend(snapshot)
                }
            }
        awaitClose { registration.remove() }
    }

fun DocumentReference.snapshotFlow(): Flow<DocumentSnapshot> =
    callbackFlow {
        val registration =
            addSnapshotListener { snapshot, error ->
                if (error != null) {
                    CrashReporter.recordNonFatal(error)
                    close(error)
                } else if (snapshot != null) {
                    trySend(snapshot)
                }
            }
        awaitClose { registration.remove() }
    }
