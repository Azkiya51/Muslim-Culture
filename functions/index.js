"use strict";

const { onCall, onRequest, HttpsError } = require("firebase-functions/v2/https");
const admin = require("firebase-admin");
const {
    deleteAccountDataAndAuth,
    hashRecoveryToken,
    verifyDeletionRecovery
} = require("./deleteAccountCore");

if (!admin.apps.length) {
    admin.initializeApp();
}

/**
 * Authenticated callable Cloud Function to delete the caller's own account
 * and associated cloud data safely.
 *
 * The target UID and `auth_time` are ALWAYS derived from verified `request.auth`.
 * Any UID or timestamp passed in `request.data` is intentionally ignored.
 */
exports.deleteAccount = onCall({ region: "us-central1" }, async (request) => {
    if (!request.auth || !request.auth.uid) {
        throw new HttpsError(
            "unauthenticated",
            "Autentikasi diperlukan untuk menghapus akun."
        );
    }

    const uid = request.auth.uid;
    const authTimeSeconds = request.auth.token ? request.auth.token.auth_time : undefined;
    const requestId = request.data && request.data.requestId;
    const recoveryToken = request.data && request.data.recoveryToken;

    try {
        if (typeof requestId !== "string" || !/^[0-9a-f-]{36}$/i.test(requestId)) {
            throw new HttpsError("invalid-argument", "ID permintaan penghapusan tidak valid.");
        }
        const recoveryTokenHash = hashRecoveryToken(recoveryToken);
        return await deleteAccountDataAndAuth({
            uid,
            authTimeSeconds,
            requestId,
            recoveryTokenHash,
            firestore: admin.firestore(),
            auth: admin.auth()
        });
    } catch (error) {
        if (error instanceof HttpsError) {
            throw error;
        }

        const code = error && error.code;
        if (code === "invalid-argument") {
            throw new HttpsError("invalid-argument", error.message);
        }
        if (code === "unauthenticated") {
            throw new HttpsError("unauthenticated", error.message);
        }
        if (code === "failed-precondition") {
            throw new HttpsError("failed-precondition", error.message);
        }
        if (code === "aborted") {
            throw new HttpsError("aborted", error.message);
        }

        console.error("deleteAccount failed for uid", uid, error);
        throw new HttpsError(
            "internal",
            "Gagal menghapus akun dan data cloud. Silakan coba lagi."
        );
    }
});

/** Opaque proof endpoint: returns no UID, account data, or personal details. */
exports.verifyDeletionRecovery = onRequest({ region: "us-central1" }, async (request, response) => {
    if (request.method !== "POST") {
        response.status(405).json({ status: "unknown" });
        return;
    }
    try {
        const result = await verifyDeletionRecovery({
            firestore: admin.firestore(),
            requestId: request.body && request.body.requestId,
            recoveryToken: request.body && request.body.recoveryToken
        });
        response.status(200).json(result);
    } catch (error) {
        console.error("Deletion recovery verification failed", error);
        response.status(503).json({ status: "unknown" });
    }
});
