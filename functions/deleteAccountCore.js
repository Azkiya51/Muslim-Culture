"use strict";

const crypto = require("node:crypto");

const MAX_REAUTH_AGE_SECONDS = 300; // 5 minutes
const DELETION_LOCK_LEASE_MS = 5 * 60 * 1000; // 5 minutes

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
 * - deleting:     Lock acquired with `attemptId` & `leaseExpiresAt`.
 *                 Can only be reclaimed after `leaseExpiresAt <= nowMillis`.
 * - failed:       Firestore deletion failed before Auth deletion; safe to retry.
 * - pending_auth: Firestore data deleted; about to delete (or retrying) Firebase Auth.
 * - completed:    Permanent tombstone; NEVER reclaimed or deleted.
 */
async function acquireDeletionLock(
    firestore,
    uid,
    {
        nowMillis = Date.now(),
        leaseMs = DELETION_LOCK_LEASE_MS,
        attemptId = crypto.randomUUID()
    } = {}
) {
    const lockRef = firestore.collection("deletionLocks").doc(uid);

    const evaluateAndClaim = (existingData) => {
        if (existingData) {
            if (existingData.status === "completed") {
                return { status: "completed", attemptId: existingData.attemptId || attemptId };
            }
            if (existingData.status === "deleting") {
                const startedAt = Number(existingData.startedAt || 0);
                const leaseExpiresAt = Number(
                    existingData.leaseExpiresAt ||
                        (startedAt > 0 ? startedAt + leaseMs : 0)
                );
                // Legacy locks have startedAt but no explicit lease. Recover
                // them after one lease interval; malformed locks stay blocked.
                if (leaseExpiresAt <= 0 || leaseExpiresAt > nowMillis) {
                    const err = new Error(
                        "Proses penghapusan akun sedang berjalan. Silakan tunggu beberapa saat."
                    );
                    err.code = "aborted";
                    throw err;
                }
                // Lease expired: reclaim atomically with new attemptId.
                return {
                    status: "deleting",
                    attemptId,
                    write: {
                        uid,
                        status: "deleting",
                        attemptId,
                        startedAt: nowMillis,
                        leaseExpiresAt: nowMillis + leaseMs
                    }
                };
            }
            if (existingData.status === "pending_auth") {
                // Firestore cleanup is already complete. Auth deletion is
                // idempotent (user-not-found counts as success), so a retry
                // can safely take ownership immediately after a response loss.
                return {
                    status: "pending_auth", // resume after Firestore cleanup
                    attemptId,
                    write: {
                        uid,
                        status: "pending_auth",
                        attemptId,
                        updatedAt: nowMillis,
                        leaseExpiresAt: nowMillis + leaseMs
                    }
                };
            }
        }

        return {
            status: "deleting",
            attemptId,
            write: {
                uid,
                status: "deleting",
                attemptId,
                startedAt: nowMillis,
                leaseExpiresAt: nowMillis + leaseMs
            }
        };
    };

    if (typeof firestore.runTransaction === "function") {
        return firestore.runTransaction(async (tx) => {
            const snap = await tx.get(lockRef);
            const decision = evaluateAndClaim(snap.exists ? snap.data() || {} : null);
            if (decision.write) {
                tx.set(lockRef, decision.write);
            }
            return { ref: lockRef, status: decision.status, attemptId: decision.attemptId };
        });
    }

    const snap = await lockRef.get();
    const decision = evaluateAndClaim(snap && snap.exists ? snap.data() || {} : null);
    if (decision.write) {
        await lockRef.set(decision.write);
    }
    return { ref: lockRef, status: decision.status, attemptId: decision.attemptId };
}

/**
 * Transitions the deletion lock ONLY if the caller still owns `attemptId`
 * and the lock has not already reached `completed`.
 */
async function transitionLockIfOwner(firestore, lockRef, attemptId, nextData) {
    const apply = (current) => {
        if (!current) return false;
        if (current.status === "completed") return false;
        if (current.attemptId && current.attemptId !== attemptId) {
            const err = new Error("Deletion lock sudah diambil alih oleh percobaan lain.");
            err.code = "aborted";
            throw err;
        }
        return true;
    };

    if (typeof firestore.runTransaction === "function") {
        return firestore.runTransaction(async (tx) => {
            const snap = await tx.get(lockRef);
            const shouldWrite = apply(snap.exists ? snap.data() || {} : null);
            if (shouldWrite) {
                tx.set(lockRef, nextData);
            }
            return shouldWrite;
        });
    }

    const snap = await lockRef.get();
    const shouldWrite = apply(snap && snap.exists ? snap.data() || {} : null);
    if (shouldWrite) {
        await lockRef.set(nextData);
    }
    return shouldWrite;
}

async function renewLockLease(firestore, lockRef, attemptId, nowMillis, leaseMs) {
    if (typeof firestore.runTransaction === "function") {
        return firestore.runTransaction(async (tx) => {
            const snap = await tx.get(lockRef);
            const current = snap.exists ? snap.data() || {} : null;
            if (!current || current.status !== "deleting" || current.attemptId !== attemptId) {
                const err = new Error("Deletion lease tidak lagi dimiliki oleh proses ini.");
                err.code = "aborted";
                throw err;
            }
            tx.set(lockRef, { ...current, leaseExpiresAt: nowMillis + leaseMs });
        });
    }
    const snap = await lockRef.get();
    const current = snap && snap.exists ? snap.data() || {} : null;
    if (!current || current.status !== "deleting" || current.attemptId !== attemptId) {
        const err = new Error("Deletion lease tidak lagi dimiliki oleh proses ini.");
        err.code = "aborted";
        throw err;
    }
    await lockRef.set({ ...current, leaseExpiresAt: nowMillis + leaseMs });
}

/**
 * Releases the deletion lock (used ONLY for Circle-owner FAILED_PRECONDITION)
 * if and only if the caller still owns `attemptId`.
 */
async function releaseLockIfOwner(firestore, lockRef, attemptId) {
    const canDelete = (current) =>
        current &&
        current.status === "deleting" &&
        (!current.attemptId || current.attemptId === attemptId);

    if (typeof firestore.runTransaction === "function") {
        return firestore.runTransaction(async (tx) => {
            const snap = await tx.get(lockRef);
            if (canDelete(snap.exists ? snap.data() || {} : null)) {
                tx.delete(lockRef);
            }
        });
    }

    const snap = await lockRef.get();
    if (canDelete(snap && snap.exists ? snap.data() || {} : null)) {
        await lockRef.delete();
    }
}

/**
 * Core server-side account deletion logic.
 */
async function deleteAccountDataAndAuth({
    uid,
    authTimeSeconds,
    nowSeconds = Math.floor(Date.now() / 1000),
    nowMillis = Date.now(),
    leaseMs = DELETION_LOCK_LEASE_MS,
    attemptId = crypto.randomUUID(),
    firestore,
    auth,
    skipAuthTimeCheck = false
}) {
    if (!uid || typeof uid !== "string" || uid.trim().length === 0) {
        const error = new Error("Permintaan tidak terautentikasi.");
        error.code = "unauthenticated";
        throw error;
    }

    const normalizedUid = uid.trim();

    // A previous authenticated attempt already created a server lock. Its
    // owner may need to resume after a timeout/restart, even when auth_time
    // has since aged out. The token is still verified by callable auth, and
    // only pre-existing deletion states qualify for this recovery path.
    const existingLock = await firestore
        .collection("deletionLocks")
        .doc(normalizedUid)
        .get();
    const existingStatus = existingLock && existingLock.exists
        ? (existingLock.data() || {}).status
        : null;
    const isResumingDeletion = ["deleting", "failed", "pending_auth", "completed"]
        .includes(existingStatus);

    if (!skipAuthTimeCheck && !isResumingDeletion) {
        validateRecentAuth(authTimeSeconds, nowSeconds);
    }

    // 1. Atomically acquire deletion lock FIRST so Rules block any new Circle
    //    creation/update or user write before we inspect Circle ownership.
    const lock = await acquireDeletionLock(firestore, normalizedUid, {
        nowMillis,
        leaseMs,
        attemptId
    });
    const lockRef = lock.ref;
    const ownerAttemptId = lock.attemptId;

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
                // Release lock only if we still own it, so the user can retry later.
                await releaseLockIfOwner(firestore, lockRef, ownerAttemptId);
                const error = new Error(
                    "Akun masih menjadi pemilik Circle. Hapus atau alihkan kepemilikan Circle terlebih dahulu sebelum menghapus akun."
                );
                error.code = "failed-precondition";
                throw error;
            }

            // 3. Remove user's membership and progress docs from Circles they joined.
            const circlesSnap = await firestore.collection("circles").get();
            for (const circleDoc of circlesSnap.docs) {
                await renewLockLease(firestore, lockRef, ownerAttemptId, Date.now(), leaseMs);
                const memberRef = circleDoc.ref.collection("members").doc(normalizedUid);
                const progressRef = circleDoc.ref.collection("progress").doc(normalizedUid);
                await memberRef.delete();
                await progressRef.delete();
                deletedCirclesCount++;
            }

            // 4. Recursively delete /users/{uid} and all subcollections (prayerCheckIns, streak, devices).
            const userRef = firestore.collection("users").doc(normalizedUid);
            await firestore.recursiveDelete(userRef);

            await renewLockLease(firestore, lockRef, ownerAttemptId, Date.now(), leaseMs);

            // 5. Transition lock to pending_auth ONLY if we still own this attemptId.
            await transitionLockIfOwner(firestore, lockRef, ownerAttemptId, {
                uid: normalizedUid,
                status: "pending_auth",
                attemptId: ownerAttemptId,
                updatedAt: Date.now(),
                leaseExpiresAt: Date.now() + leaseMs
            });
        }

        // 6. Delete Firebase Auth account ONLY after Firestore deletion succeeds.
        //    Idempotent when lock is already "completed" or Auth user is not found.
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

        // 7. Mark deletion lock as permanent completed tombstone.
        if (lock.status !== "completed") {
            await transitionLockIfOwner(firestore, lockRef, ownerAttemptId, {
                uid: normalizedUid,
                status: "completed",
                attemptId: ownerAttemptId,
                completedAt: Date.now()
            });
        }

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
                const data = current && current.exists ? current.data() || {} : null;
                if (data && data.status === "deleting" && data.attemptId === ownerAttemptId) {
                    await transitionLockIfOwner(firestore, lockRef, ownerAttemptId, {
                        uid: normalizedUid,
                        status: "failed",
                        attemptId: ownerAttemptId,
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
    DELETION_LOCK_LEASE_MS,
    validateRecentAuth,
    acquireDeletionLock,
    transitionLockIfOwner,
    renewLockLease,
    releaseLockIfOwner,
    deleteAccountDataAndAuth
};
