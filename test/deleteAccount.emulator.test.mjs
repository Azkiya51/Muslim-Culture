import assert from "node:assert/strict";
import { describe, test } from "node:test";
import { createHash, randomBytes, randomUUID } from "node:crypto";

const PROJECT_ID = process.env.GCLOUD_PROJECT || "muslim-culture-emu-test";
const AUTH_HOST = process.env.FIREBASE_AUTH_EMULATOR_HOST || "127.0.0.1:9099";
const FIRESTORE_HOST = process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8080";
const FUNCTIONS_BASE = `http://127.0.0.1:5001/${PROJECT_ID}/us-central1`;

const ADMIN_HEADERS = {
    "Content-Type": "application/json",
    Authorization: "Bearer owner"
};

async function createAuthUser(email, password) {
    const res = await fetch(
        `http://${AUTH_HOST}/identitytoolkit.googleapis.com/v1/accounts:signUp?key=fake-api-key`,
        {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ email, password, returnSecureToken: true })
        }
    );
    const data = await res.json();
    assert.equal(res.status, 200, `signUp failed: ${JSON.stringify(data)}`);
    return { uid: data.localId, idToken: data.idToken };
}

async function lookupAuthUser(idToken) {
    const res = await fetch(
        `http://${AUTH_HOST}/identitytoolkit.googleapis.com/v1/accounts:lookup?key=fake-api-key`,
        {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ idToken })
        }
    );
    return { status: res.status, body: await res.json() };
}

async function firestoreSet(path, fields) {
    const url = `http://${FIRESTORE_HOST}/v1/projects/${PROJECT_ID}/databases/(default)/documents/${path}`;
    const res = await fetch(url, {
        method: "PATCH",
        headers: ADMIN_HEADERS,
        body: JSON.stringify({ fields })
    });
    assert.equal(res.status, 200, `firestoreSet ${path} failed: ${res.status}`);
}

async function firestoreGet(path) {
    const url = `http://${FIRESTORE_HOST}/v1/projects/${PROJECT_ID}/databases/(default)/documents/${path}`;
    const res = await fetch(url, { headers: ADMIN_HEADERS });
    if (res.status === 404) return null;
    assert.equal(res.status, 200, `firestoreGet ${path} failed: ${res.status}`);
    return res.json();
}

async function callDeleteAccount(
    idToken,
    requestId = randomUUID(),
    recoveryToken = randomBytes(32).toString("base64url")
) {
    const headers = { "Content-Type": "application/json" };
    if (idToken) {
        headers.Authorization = `Bearer ${idToken}`;
    }
    const res = await fetch(`${FUNCTIONS_BASE}/deleteAccount`, {
        method: "POST",
        headers,
        body: JSON.stringify({
            data: {
                requestId,
                recoveryToken
            }
        })
    });
    const body = await res.json();
    return { status: res.status, body, requestId, recoveryToken };
}

async function verifyDeletionRecovery(requestId, recoveryToken) {
    const res = await fetch(`${FUNCTIONS_BASE}/verifyDeletionRecovery`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ requestId, recoveryToken })
    });
    return { status: res.status, body: await res.json() };
}

describe("deleteAccount callable E2E (Firebase Emulator)", () => {
    test("rejects unauthenticated request", async () => {
        const res = await callDeleteAccount(null);
        assert.equal(res.status, 401);
        assert.equal(res.body?.error?.status, "UNAUTHENTICATED");
    });

    test("deletes member Firestore data, Circle membership/progress, and Auth while preserving other user & Circle", async () => {
        const other = await createAuthUser("other-e2e@example.com", "secret123");
        const member = await createAuthUser("member-e2e@example.com", "secret123");

        await firestoreSet(`users/${other.uid}`, {
            displayName: { stringValue: "Other" },
            email: { stringValue: "other-e2e@example.com" }
        });
        await firestoreSet(`users/${member.uid}`, {
            displayName: { stringValue: "Member" },
            email: { stringValue: "member-e2e@example.com" }
        });
        await firestoreSet(`users/${member.uid}/prayerCheckIns/c1`, {
            prayerType: { stringValue: "SUBUH" }
        });
        await firestoreSet(`users/${member.uid}/streak/current`, {
            dailyOrangeStreak: { integerValue: "2" }
        });
        await firestoreSet(`users/${member.uid}/devices/d1`, {
            token: { stringValue: "fake-fcm" }
        });
        await firestoreSet("circles/circle-e2e", {
            name: { stringValue: "E2E Circle" },
            ownerUid: { stringValue: other.uid }
        });
        await firestoreSet(`circles/circle-e2e/members/${other.uid}`, {
            uid: { stringValue: other.uid },
            role: { stringValue: "owner" },
            status: { stringValue: "active" }
        });
        await firestoreSet(`circles/circle-e2e/members/${member.uid}`, {
            uid: { stringValue: member.uid },
            role: { stringValue: "member" },
            status: { stringValue: "active" }
        });
        await firestoreSet(`circles/circle-e2e/progress/${member.uid}`, {
            dailyOrangeStreak: { integerValue: "2" },
            onTimeBlueStreak: { integerValue: "1" },
            hasPrayedCurrentTime: { booleanValue: true },
            updatedAt: { integerValue: "1766600000000" }
        });

        const res = await callDeleteAccount(member.idToken);
        assert.equal(res.status, 200, `Expected 200, got ${res.status}: ${JSON.stringify(res.body)}`);
        assert.equal(res.body?.result?.success, true);
        assert.equal(res.body?.result?.uid, member.uid);
        assert.equal(res.body?.result?.authDeleted, true);

        // Deleted user data & Circle member/progress gone
        assert.equal(await firestoreGet(`users/${member.uid}`), null);
        assert.equal(await firestoreGet(`users/${member.uid}/prayerCheckIns/c1`), null);
        assert.equal(await firestoreGet(`users/${member.uid}/streak/current`), null);
        assert.equal(await firestoreGet(`users/${member.uid}/devices/d1`), null);
        assert.equal(await firestoreGet(`circles/circle-e2e/members/${member.uid}`), null);
        assert.equal(await firestoreGet(`circles/circle-e2e/progress/${member.uid}`), null);

        // Deletion lock marked completed
        const lock = await firestoreGet(`deletionLocks/${member.uid}`);
        assert.equal(lock?.fields?.status?.stringValue, "completed");

        // Other user and Circle remain intact
        assert.ok(await firestoreGet(`users/${other.uid}`));
        assert.ok(await firestoreGet("circles/circle-e2e"));
        assert.ok(await firestoreGet(`circles/circle-e2e/members/${other.uid}`));

        // Auth user removed
        const lookup = await lookupAuthUser(member.idToken);
        assert.ok(lookup.status !== 200 || !(lookup.body?.users?.length > 0));
    });

    test("rejects Circle owner with FAILED_PRECONDITION and releases deletion lock", async () => {
        const owner = await createAuthUser("owner-e2e@example.com", "secret123");
        await firestoreSet(`users/${owner.uid}`, {
            displayName: { stringValue: "Owner" },
            email: { stringValue: "owner-e2e@example.com" }
        });
        await firestoreSet("circles/circle-owner-e2e", {
            name: { stringValue: "Owner Circle" },
            ownerUid: { stringValue: owner.uid }
        });

        const res = await callDeleteAccount(owner.idToken);
        assert.equal(res.status, 400);
        assert.equal(res.body?.error?.status, "FAILED_PRECONDITION");

        // Lock released, user & Circle intact
        assert.equal(await firestoreGet(`deletionLocks/${owner.uid}`), null);
        assert.ok(await firestoreGet(`users/${owner.uid}`));
        assert.ok(await firestoreGet("circles/circle-owner-e2e"));
    });

    test("rejects concurrent deletion when lock status is deleting", async () => {
        const locked = await createAuthUser("locked-e2e@example.com", "secret123");
        await firestoreSet(`deletionLocks/${locked.uid}`, {
            uid: { stringValue: locked.uid },
            status: { stringValue: "deleting" },
            startedAt: { integerValue: String(Date.now()) }
        });

        const res = await callDeleteAccount(locked.idToken);
        assert.equal(res.status, 409);
        assert.equal(res.body?.error?.status, "ABORTED");
    });

    test("recovers a legacy deleting lock whose startedAt is 24 hours old", async () => {
        const stale = await createAuthUser("legacy-stale-e2e@example.com", "secret123");
        await firestoreSet(`deletionLocks/${stale.uid}`, {
            uid: { stringValue: stale.uid },
            status: { stringValue: "deleting" },
            startedAt: { integerValue: String(Date.now() - 24 * 60 * 60 * 1000) }
        });

        const res = await callDeleteAccount(stale.idToken);
        assert.equal(res.status, 200, JSON.stringify(res.body));
        assert.equal(res.body?.result?.success, true);
        const lock = await firestoreGet(`deletionLocks/${stale.uid}`);
        assert.equal(lock?.fields?.status?.stringValue, "completed");
    });

    test("resumes pending_auth idempotently while its previous lease is still active", async () => {
        const pending = await createAuthUser("pending-lease-e2e@example.com", "secret123");
        const requestId = randomUUID();
        const recoveryToken = randomBytes(32).toString("base64url");
        const recoveryTokenHash = createHash("sha256").update(recoveryToken).digest("hex");
        await firestoreSet(`deletionLocks/${pending.uid}`, {
            uid: { stringValue: pending.uid },
            status: { stringValue: "pending_auth" },
            attemptId: { stringValue: "still-running" },
            requestId: { stringValue: requestId },
            recoveryTokenHash: { stringValue: recoveryTokenHash },
            leaseExpiresAt: { integerValue: String(Date.now() + 60_000) }
        });

        // A retry must use the same opaque credentials as the original request.
        const res = await callDeleteAccount(pending.idToken, requestId, recoveryToken);
        assert.equal(res.status, 200, JSON.stringify(res.body));
        assert.equal(res.body?.result?.success, true);
        assert.equal((await firestoreGet(`deletionLocks/${pending.uid}`))?.fields?.status?.stringValue, "completed");

        assert.deepEqual(
            await verifyDeletionRecovery(requestId, recoveryToken),
            { status: 200, body: { status: "completed" } }
        );
        assert.deepEqual(
            await verifyDeletionRecovery(requestId, `${recoveryToken}-wrong`),
            { status: 200, body: { status: "unknown" } }
        );
        assert.deepEqual(
            await verifyDeletionRecovery(randomUUID(), recoveryToken),
            { status: 200, body: { status: "unknown" } }
        );
    });

    test("recovers an expired pending_auth lease and completes Auth deletion", async () => {
        const pending = await createAuthUser("pending-stale-e2e@example.com", "secret123");
        await firestoreSet(`deletionLocks/${pending.uid}`, {
            uid: { stringValue: pending.uid },
            status: { stringValue: "pending_auth" },
            attemptId: { stringValue: "timed-out-attempt" },
            leaseExpiresAt: { integerValue: String(Date.now() - 60_000) }
        });

        const res = await callDeleteAccount(pending.idToken);
        assert.equal(res.status, 200, JSON.stringify(res.body));
        assert.equal(res.body?.result?.success, true);
        const lock = await firestoreGet(`deletionLocks/${pending.uid}`);
        assert.equal(lock?.fields?.status?.stringValue, "completed");
    });

    test("Firestore Rules block all client writes while deletion lock is active and after completion", async () => {
        const locked = await createAuthUser("locked-rules@example.com", "secret123");
        const normal = await createAuthUser("normal-rules@example.com", "secret123");

        async function userWrite(idToken, path, fields) {
            const url = `http://${FIRESTORE_HOST}/v1/projects/${PROJECT_ID}/databases/(default)/documents/${path}`;
            const res = await fetch(url, {
                method: "PATCH",
                headers: {
                    "Content-Type": "application/json",
                    Authorization: `Bearer ${idToken}`
                },
                body: JSON.stringify({ fields })
            });
            return res.status;
        }

        await firestoreSet(`deletionLocks/${locked.uid}`, {
            uid: { stringValue: locked.uid },
            status: { stringValue: "deleting" },
            startedAt: { integerValue: String(Date.now()) }
        });

        assert.equal(
            await userWrite(locked.idToken, `users/${locked.uid}`, {
                displayName: { stringValue: "Blocked" },
                email: { stringValue: "locked-rules@example.com" }
            }),
            403
        );
        assert.equal(
            await userWrite(locked.idToken, `users/${locked.uid}/prayerCheckIns/c1`, {
                prayerType: { stringValue: "SUBUH" }
            }),
            403
        );
        assert.equal(
            await userWrite(locked.idToken, `users/${locked.uid}/streak/current`, {
                dailyOrangeStreak: { integerValue: "1" }
            }),
            403
        );
        assert.equal(
            await userWrite(locked.idToken, `users/${locked.uid}/devices/d1`, {
                token: { stringValue: "tok" }
            }),
            403
        );
        assert.equal(
            await userWrite(locked.idToken, "circles/blocked-circle", {
                name: { stringValue: "Blocked Circle" },
                ownerUid: { stringValue: locked.uid }
            }),
            403
        );

        // Normal user without deletion lock can still write their own profile
        assert.equal(
            await userWrite(normal.idToken, `users/${normal.uid}`, {
                displayName: { stringValue: "Normal" },
                email: { stringValue: "normal-rules@example.com" }
            }),
            200
        );

        // After lock transitions to completed, stale token still cannot recreate data
        await firestoreSet(`deletionLocks/${locked.uid}`, {
            uid: { stringValue: locked.uid },
            status: { stringValue: "completed" },
            completedAt: { integerValue: String(Date.now()) }
        });
        assert.equal(
            await userWrite(locked.idToken, `users/${locked.uid}/prayerCheckIns/recreated`, {
                prayerType: { stringValue: "DZUHUR" }
            }),
            403
        );
    });
});
