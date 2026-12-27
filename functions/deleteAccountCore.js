"use strict";

const MAX_REAUTH_AGE_SECONDS = 300; // 5 minutes

/**
 * Validates that the verified Firebase ID token's `auth_time` claim represents
 * a recent authentication.
 *
 * Never trusts timestamps passed from client request bodies.
 */
function validateRecentAuth(
    authTimeSeconds,
    nowSeconds = Math.floor(Date.now() / 1000),
    maxAgeSeconds = MAX_REAUTH_AGE_SECONDS
) {
    if (
        typeof authTimeSeconds !== "number" ||
        !Number.isFinite(authTimeSeconds) ||
        authTimeSeconds <= 0
    ) {
        const error = new Error(
            "Klaim auth_time tidak tersedia atau tidak valid. Silakan login ulang."
        );
        error.code = "unauthenticated";
        throw error;
    }

    if (authTimeSeconds > nowSeconds) {
        const error = new Error(
            "Waktu autentikasi tidak valid (berada di masa depan). Silakan login ulang."
        );
        error.code = "unauthenticated";
        throw error;
    }

    if (nowSeconds - authTimeSeconds > maxAgeSeconds) {
        const error = new Error(
            "Sesi autentikasi sudah terlalu lama. Silakan verifikasi ulang kata sandi Anda."
        );
        error.code = "unauthenticated";
        throw error;
    }
}

/**
 * Acquires an atomic deletion lock / tombstone at /deletionLocks/{uid}.
 *
 * Status lifecycle:
 * - deleting:     Lock acquired, checking Circle ownership & deleting Firestore data.
 * - failed:       Firestore deletion failed before Auth deletion; safe to retry from start.
 * - pending_auth: Firestore data deleted, about to delete (or retrying) Firebase Auth.
 * - completed:    Tombstone kept permanently to block any stale client/worker writes.
 */
async function acquireDeletionLock(firestore, uid, nowMillis = Date.now()) {
    const lockRef = firestore.collection("deletionLocks").doc(uid);

    if (typeof firestore.runTransaction === "function") {
        return firestore.runTransaction(async (tx) => {
            const snap = await tx.get(lockRef);
            if (snap.exists) {
                const data = snap.data() || {};
                if (data.status === "deleting") {
                    const err = new Error(
                        "Proses penghapusan akun sedang berjalan. Silakan tunggu beberapa saat."
                    );
                    err.code = "aborted";
                    throw err;
                }
                if (data.status === "completed") {
                    return { ref: lockRef, status: "completed" };
                }
                if (data.status === "pending_auth") {
                    return { ref: lockRef, status: "pending_auth" };
                }
            }

            tx.set(lockRef, {
                uid,
                status: "deleting",
                startedAt: nowMillis
            });
            return { ref: lockRef, status: "deleting" };
        });
    }

    // Fallback for lightweight unit-test doubles without runTransaction.
    const snap = await lockRef.get();
    if (snap && snap.exists) {
        const data = snap.data() || {};
        if (data.status === "deleting") {
            const err = new Error(
                "Proses penghapusan akun sedang berjalan. Silakan tunggu beberapa saat."
            );
            err.code = "aborted";
            throw err;
        }
        if (data.status === "completed") {
            return { ref: lockRef, status: "completed" };
        }
        if (data.status === "pending_auth") {
            return { ref: lockRef, status: "pending_auth" };
        }
    }
    await lockRef.set({
        uid,
        status: "deleting",
        startedAt: nowMillis
    });
    return { ref: lockRef, status: "deleting" };
}

/**
 * Core server-side account deletion logic.
 */
async function deleteAccountDataAndAuth({
    uid,
    authTimeSeconds,
    nowSeconds = Math.floor(Date.now() / 1000),
    firestore,
    auth,
    skipAuthTimeCheck = false
}) {
    if (!uid || typeof uid !== "string" || uid.trim().length === 0) {
        const error = new Error("Permintaan tidak terautentikasi.");
        error.code = "unauthenticated";
        throw error;
    }

    if (!skipAuthTimeCheck) {
        validateRecentAuth(authTimeSeconds, nowSeconds);
    }

    const normalizedUid = uid.trim();

    // 1. Atomically acquire deletion lock FIRST so Rules block any new Circle
    //    creation/update or user write before we inspect Circle ownership.
    const lock = await acquireDeletionLock(firestore, normalizedUid);
    const lockRef = lock.ref;

    let deletedCirclesCount = 0;

    try {
        if (lock.status === "deleting") {
            // 2. Check Circle ownership while lock is active.
            const ownedCirclesSnap = await firestore
                .collection("circles")
                .where("ownerUid", "==", normalizedUid)
                .limit(1)
                .get();

            if (!ownedCirclesSnap.empty) {
                // Release lock so the user can transfer/delete their Circle and retry later.
                await lockRef.delete();
                const error = new Error(
                    "Akun masih menjadi pemilik Circle. Hapus atau alihkan kepemilikan Circle terlebih dahulu sebelum menghapus akun."
                );
                error.code = "failed-precondition";
                throw error;
            }

            // 3. Remove user's membership and progress docs from Circles they joined.
            const circlesSnap = await firestore.collection("circles").get();
            for (const circleDoc of circlesSnap.docs) {
                const memberRef = circleDoc.ref.collection("members").doc(normalizedUid);
                const progressRef = circleDoc.ref.collection("progress").doc(normalizedUid);
                await memberRef.delete();
                await progressRef.delete();
                deletedCirclesCount++;
            }

            // 4. Recursively delete /users/{uid} and all subcollections (prayerCheckIns, streak, devices).
            const userRef = firestore.collection("users").doc(normalizedUid);
            await firestore.recursiveDelete(userRef);

            // 5. Transition lock to pending_auth before deleting Firebase Auth user.
            await lockRef.set({
                uid: normalizedUid,
                status: "pending_auth",
                updatedAt: Date.now()
            });
        }

        // 6. Delete Firebase Auth account ONLY after Firestore deletion succeeds.
        //    If lock was already "pending_auth" or "completed", this step is idempotent.
        let authDeleted = false;
        if (lock.status === "completed") {
            authDeleted = true;
        } else {
            try {
                await auth.deleteUser(normalizedUid);
                authDeleted = true;
            } catch (error) {
                if (error && error.code === "auth/user-not-found") {
                    authDeleted = true;
                } else {
                    throw error;
                }
            }
        }

        // 7. Mark deletion lock as completed tombstone (never deleted).
        //    If this write fails, the lock stays in "pending_auth" and still blocks writes.
        await lockRef.set({
            uid: normalizedUid,
            status: "completed",
            completedAt: Date.now()
        });

        return {
            success: true,
            uid: normalizedUid,
            cleanedCircles: deletedCirclesCount,
            authDeleted
        };
    } catch (error) {
        if (
            error &&
            error.code !== "aborted" &&
            error.code !== "failed-precondition"
        ) {
            try {
                const current = await lockRef.get();
                const status = current && current.exists ? (current.data() || {}).status : null;
                if (status === "deleting") {
                    await lockRef.set({
                        uid: normalizedUid,
                        status: "failed",
                        updatedAt: Date.now()
                    });
                }
            } catch (_) {
                // Preserve original error
            }
        }
        throw error;
    }
}

module.exports = {
    MAX_REAUTH_AGE_SECONDS,
    validateRecentAuth,
    acquireDeletionLock,
    deleteAccountDataAndAuth
};
