"use strict";

/**
 * Core server-side account deletion logic.
 *
 * Security & consistency guarantees:
 * 1. Target UID must always come from verified Firebase Auth context (never arbitrary client input).
 * 2. If the user owns any Circle, abort with FAILED_PRECONDITION so Circles are never orphaned silently.
 * 3. Delete user's Circle memberships & progress docs only (never delete other members' data or the Circle itself).
 * 4. Recursively delete /users/{uid} and its subcollections (prayerCheckIns, streak, devices).
 * 5. Only delete the Firebase Auth user AFTER all Firestore deletions succeed.
 * 6. Idempotent on retry: missing Auth user (auth/user-not-found) or already-deleted docs succeed cleanly.
 */
async function deleteAccountDataAndAuth({ uid, firestore, auth }) {
    if (!uid || typeof uid !== "string" || uid.trim().length === 0) {
        const error = new Error("Permintaan tidak terautentikasi.");
        error.code = "unauthenticated";
        throw error;
    }

    const normalizedUid = uid.trim();

    // 1. Guard against orphaning Circles owned by this user.
    const ownedCirclesSnap = await firestore
        .collection("circles")
        .where("ownerUid", "==", normalizedUid)
        .limit(1)
        .get();

    if (!ownedCirclesSnap.empty) {
        const error = new Error(
            "Akun masih menjadi pemilik Circle. Hapus atau alihkan kepemilikan Circle terlebih dahulu sebelum menghapus akun."
        );
        error.code = "failed-precondition";
        throw error;
    }

    // 2. Remove user's membership and progress documents from all Circles they joined.
    const circlesSnap = await firestore.collection("circles").get();
    const deletedCircleRefs = [];

    for (const circleDoc of circlesSnap.docs) {
        const memberRef = circleDoc.ref.collection("members").doc(normalizedUid);
        const progressRef = circleDoc.ref.collection("progress").doc(normalizedUid);

        await memberRef.delete();
        await progressRef.delete();
        deletedCircleRefs.push(circleDoc.id);
    }

    // 3. Recursively delete /users/{uid} and all subcollections (prayerCheckIns, streak, devices).
    const userRef = firestore.collection("users").doc(normalizedUid);
    await firestore.recursiveDelete(userRef);

    // 4. Delete Firebase Auth account ONLY after Firestore deletion succeeds.
    let authDeleted = false;
    try {
        await auth.deleteUser(normalizedUid);
        authDeleted = true;
    } catch (error) {
        if (error && error.code === "auth/user-not-found") {
            // Idempotent retry: user auth record was already removed.
            authDeleted = true;
        } else {
            throw error;
        }
    }

    return {
        success: true,
        uid: normalizedUid,
        cleanedCircles: deletedCircleRefs.length,
        authDeleted
    };
}

module.exports = {
    deleteAccountDataAndAuth
};
