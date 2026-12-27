"use strict";

const { onCall, HttpsError } = require("firebase-functions/v2/https");
const admin = require("firebase-admin");
const { deleteAccountDataAndAuth } = require("./deleteAccountCore");

if (!admin.apps.length) {
    admin.initializeApp();
}

/**
 * Authenticated callable Cloud Function to delete the caller's own account
 * and associated cloud data safely.
 *
 * The target UID is ALWAYS derived from `request.auth.uid`.
 * Any UID passed in `request.data` is intentionally ignored.
 */
exports.deleteAccount = onCall({ region: "us-central1" }, async (request) => {
    if (!request.auth || !request.auth.uid) {
        throw new HttpsError(
            "unauthenticated",
            "Autentikasi diperlukan untuk menghapus akun."
        );
    }

    const uid = request.auth.uid;

    try {
        return await deleteAccountDataAndAuth({
            uid,
            firestore: admin.firestore(),
            auth: admin.auth()
        });
    } catch (error) {
        if (error instanceof HttpsError) {
            throw error;
        }

        const code = error && error.code;
        if (code === "unauthenticated") {
            throw new HttpsError("unauthenticated", error.message);
        }
        if (code === "failed-precondition") {
            throw new HttpsError("failed-precondition", error.message);
        }

        console.error("deleteAccount failed for uid", uid, error);
        throw new HttpsError(
            "internal",
            "Gagal menghapus akun dan data cloud. Silakan coba lagi."
        );
    }
});
