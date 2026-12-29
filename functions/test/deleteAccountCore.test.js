"use strict";

const { describe, test } = require("node:test");
const assert = require("node:assert/strict");
const {
    validateRecentAuth,
    deleteAccountDataAndAuth,
    hashRecoveryToken,
    verifyDeletionRecovery
} = require("../deleteAccountCore");

function createFakeEnvironment({
    users = {},
    circles = {},
    authUsers = new Set(),
    deletionLocks = {},
    failRecursiveDelete = false,
    failMemberDelete = false,
    authDeleteError = null
} = {}) {
    const deletedPaths = [];
    const deletedAuthUsers = [];
    const callOrder = [];

    const firestore = {
        collection(name) {
            if (name === "circles") {
                return {
                    where(field, op, value) {
                        return {
                            limit(n) {
                                return {
                                    async get() {
                                        const matches = Object.entries(circles)
                                            .filter(([, data]) => field === "ownerUid" && op === "==" && data.ownerUid === value)
                                            .slice(0, n);
                                        return {
                                            empty: matches.length === 0,
                                            docs: matches.map(([id, data]) => ({ id, data: () => data }))
                                        };
                                    }
                                };
                            }
                        };
                    },
                    async get() {
                        return {
                            docs: Object.entries(circles).map(([id, data]) => ({
                                id,
                                data: () => data,
                                ref: {
                                    collection(subName) {
                                        return {
                                            doc(docId) {
                                                return {
                                                    async delete() {
                                                        const path = `circles/${id}/${subName}/${docId}`;
                                                        if (failMemberDelete && subName === "members") {
                                                            throw new Error("Simulated member delete failure");
                                                        }
                                                        deletedPaths.push(path);
                                                        callOrder.push(`delete:${path}`);
                                                        if (circles[id]?.[subName]) {
                                                            delete circles[id][subName][docId];
                                                        }
                                                    }
                                                };
                                            }
                                        };
                                    }
                                }
                            }))
                        };
                    }
                };
            }

            if (name === "users") {
                return {
                    doc(docId) {
                        return { path: `users/${docId}`, id: docId };
                    }
                };
            }

            if (name === "deletionLocks") {
                return {
                    where(field, op, value) {
                        return { limit() { return { async get() {
                            const matches = Object.values(deletionLocks)
                                .filter((data) => field === "requestId" && op === "==" && data.requestId === value);
                            return { empty: matches.length === 0, docs: matches.map((data) => ({ data: () => data })) };
                        } }; } };
                    },
                    doc(docId) {
                        return {
                            path: `deletionLocks/${docId}`,
                            id: docId,
                            async get() {
                                const data = deletionLocks[docId];
                                return {
                                    exists: Boolean(data),
                                    data: () => data
                                };
                            },
                            async set(value) {
                                deletionLocks[docId] = value;
                            },
                            async delete() {
                                delete deletionLocks[docId];
                            }
                        };
                    }
                };
            }

            throw new Error(`Unexpected collection: ${name}`);
        },
        async recursiveDelete(docRef) {
            callOrder.push(`recursiveDelete:${docRef.path}`);
            if (failRecursiveDelete) {
                throw new Error("Simulated Firestore recursiveDelete failure");
            }
            deletedPaths.push(docRef.path);
            delete users[docRef.id];
        }
    };

    const auth = {
        async deleteUser(uid) {
            callOrder.push(`authDelete:${uid}`);
            if (authDeleteError) {
                throw authDeleteError;
            }
            if (!authUsers.has(uid)) {
                const err = new Error("User not found");
                err.code = "auth/user-not-found";
                throw err;
            }
            authUsers.delete(uid);
            deletedAuthUsers.push(uid);
        }
    };

    return {
        firestore,
        auth,
        users,
        circles,
        authUsers,
        deletionLocks,
        deletedPaths,
        deletedAuthUsers,
        callOrder
    };
}

describe("validateRecentAuth", () => {
    test("accepts fresh auth_time and rejects missing/invalid/future/expired", () => {
        const now = 1_766_600_000;
        assert.doesNotThrow(() => validateRecentAuth(now - 60, now));
        assert.doesNotThrow(() => validateRecentAuth(now, now));

        assert.throws(() => validateRecentAuth(undefined, now), (err) => err.code === "unauthenticated");
        assert.throws(() => validateRecentAuth("not-a-number", now), (err) => err.code === "unauthenticated");
        assert.throws(() => validateRecentAuth(0, now), (err) => err.code === "unauthenticated");
        assert.throws(() => validateRecentAuth(now + 10, now), (err) => err.code === "unauthenticated");
        assert.throws(() => validateRecentAuth(now - 301, now), (err) => err.code === "unauthenticated");
    });
});

describe("deleteAccountDataAndAuth", () => {
    test("rejects unauthenticated request (missing uid)", async () => {
        const env = createFakeEnvironment();
        await assert.rejects(
            () => deleteAccountDataAndAuth({ uid: "", firestore: env.firestore, auth: env.auth }),
            (err) => err.code === "unauthenticated"
        );
    });

    test("rejects expired auth_time without deleting data or auth", async () => {
        const env = createFakeEnvironment({
            users: { "member-1": { email: "m@example.com" } },
            authUsers: new Set(["member-1"])
        });
        const now = Math.floor(Date.now() / 1000);

        await assert.rejects(
            () => deleteAccountDataAndAuth({
                uid: "member-1",
                authTimeSeconds: now - 600,
                nowSeconds: now,
                firestore: env.firestore,
                auth: env.auth
            }),
            (err) => err.code === "unauthenticated"
        );

        assert.ok(env.users["member-1"]);
        assert.ok(env.authUsers.has("member-1"));
    });

    test("rejects concurrent deletion when lock is already deleting", async () => {
        const env = createFakeEnvironment({
            users: { "member-1": { email: "m@example.com" } },
            authUsers: new Set(["member-1"]),
            deletionLocks: { "member-1": { uid: "member-1", status: "deleting", startedAt: Date.now() } }
        });

        await assert.rejects(
            () => deleteAccountDataAndAuth({
                uid: "member-1",
                skipAuthTimeCheck: true,
                firestore: env.firestore,
                auth: env.auth
            }),
            (err) => err.code === "aborted"
        );
        assert.ok(env.authUsers.has("member-1"));
    });

    test("rejects user who still owns a Circle without deleting data or auth", async () => {
        const env = createFakeEnvironment({
            users: { "owner-1": { email: "o@example.com" } },
            circles: { "c-1": { ownerUid: "owner-1", members: { "owner-1": {} }, progress: {} } },
            authUsers: new Set(["owner-1"])
        });

        await assert.rejects(
            () => deleteAccountDataAndAuth({
                uid: "owner-1",
                skipAuthTimeCheck: true,
                firestore: env.firestore,
                auth: env.auth
            }),
            (err) => err.code === "failed-precondition"
        );

        assert.ok(env.users["owner-1"]);
        assert.ok(env.circles["c-1"]);
        assert.ok(env.authUsers.has("owner-1"));
        assert.equal(env.deletionLocks["owner-1"], undefined);
        assert.equal(env.deletedPaths.length, 0);
        assert.equal(env.deletedAuthUsers.length, 0);
    });

    test("deletes user profile, Circle member/progress docs, and auth while preserving other users and Circle", async () => {
        const env = createFakeEnvironment({
            users: {
                "member-1": { email: "m@example.com", prayerCheckIns: { c1: {} }, streak: { current: {} }, devices: { d1: {} } },
                "other-1": { email: "other@example.com" }
            },
            circles: {
                "c-1": {
                    ownerUid: "other-1",
                    members: { "other-1": { status: "active" }, "member-1": { status: "active" } },
                    progress: { "other-1": { dailyOrangeStreak: 5 }, "member-1": { dailyOrangeStreak: 2 } }
                }
            },
            authUsers: new Set(["member-1", "other-1"])
        });

        const now = Math.floor(Date.now() / 1000);
        const result = await deleteAccountDataAndAuth({
            uid: "member-1",
            authTimeSeconds: now - 30,
            nowSeconds: now,
            firestore: env.firestore,
            auth: env.auth
        });

        assert.equal(result.success, true);
        assert.equal(result.uid, "member-1");
        assert.equal(result.authDeleted, true);
        assert.equal(env.deletionLocks["member-1"].status, "completed");
        assert.equal(env.users["member-1"], undefined);
        assert.ok(env.users["other-1"]);
        assert.ok(env.circles["c-1"]);
        assert.equal(env.circles["c-1"].members["member-1"], undefined);
        assert.ok(env.circles["c-1"].members["other-1"]);
        assert.equal(env.circles["c-1"].progress["member-1"], undefined);
        assert.ok(env.circles["c-1"].progress["other-1"]);
        assert.equal(env.authUsers.has("member-1"), false);
        assert.equal(env.authUsers.has("other-1"), true);

        const recursiveIdx = env.callOrder.indexOf("recursiveDelete:users/member-1");
        const authDeleteIdx = env.callOrder.indexOf("authDelete:member-1");
        assert.ok(recursiveIdx >= 0 && authDeleteIdx > recursiveIdx);
    });

    test("does NOT delete Auth account when Firestore recursiveDelete fails", async () => {
        const env = createFakeEnvironment({
            users: { "member-1": { email: "m@example.com" } },
            circles: {},
            authUsers: new Set(["member-1"]),
            failRecursiveDelete: true
        });

        await assert.rejects(
            () => deleteAccountDataAndAuth({
                uid: "member-1",
                skipAuthTimeCheck: true,
                firestore: env.firestore,
                auth: env.auth
            }),
            /Simulated Firestore recursiveDelete failure/
        );

        assert.equal(env.authUsers.has("member-1"), true);
        assert.equal(env.deletedAuthUsers.length, 0);
        assert.equal(env.deletionLocks["member-1"].status, "failed");
    });

    test("does NOT delete Auth account when Circle member doc deletion fails", async () => {
        const env = createFakeEnvironment({
            users: { "member-1": { email: "m@example.com" } },
            circles: {
                "c-1": {
                    ownerUid: "other-1",
                    members: { "member-1": { status: "active" } },
                    progress: { "member-1": { dailyOrangeStreak: 1 } }
                }
            },
            authUsers: new Set(["member-1"]),
            failMemberDelete: true
        });

        await assert.rejects(
            () => deleteAccountDataAndAuth({
                uid: "member-1",
                skipAuthTimeCheck: true,
                firestore: env.firestore,
                auth: env.auth
            }),
            /Simulated member delete failure/
        );

        assert.equal(env.authUsers.has("member-1"), true);
        assert.equal(env.deletedAuthUsers.length, 0);
        assert.ok(env.users["member-1"]);
    });

    test("reports error if Auth deletion fails after Firestore cleanup and allows retry", async () => {
        const transientErr = new Error("Simulated Auth deletion outage");
        transientErr.code = "auth/internal-error";

        const env = createFakeEnvironment({
            users: { "member-1": { email: "m@example.com" } },
            circles: {
                "c-1": {
                    ownerUid: "other-1",
                    members: { "member-1": { status: "active" } },
                    progress: {}
                }
            },
            authUsers: new Set(["member-1"]),
            authDeleteError: transientErr
        });

        await assert.rejects(
            () => deleteAccountDataAndAuth({
                uid: "member-1",
                skipAuthTimeCheck: true,
                firestore: env.firestore,
                auth: env.auth
            }),
            /Simulated Auth deletion outage/
        );

        assert.equal(env.users["member-1"], undefined);
        assert.equal(env.authUsers.has("member-1"), true);
        assert.equal(env.deletionLocks["member-1"].status, "pending_auth");

        const retryEnv = createFakeEnvironment({
            users: env.users,
            circles: env.circles,
            authUsers: env.authUsers,
            deletionLocks: env.deletionLocks
        });
        const nowSeconds = 1_766_600_000;
        const result = await deleteAccountDataAndAuth({
            uid: "member-1",
            authTimeSeconds: nowSeconds - 900,
            nowSeconds,
            firestore: retryEnv.firestore,
            auth: retryEnv.auth
        });
        assert.equal(result.success, true);
        assert.equal(result.authDeleted, true);
        assert.equal(retryEnv.deletionLocks["member-1"].status, "completed");
        assert.equal(env.authUsers.has("member-1"), false);
    });

    test("is idempotent on retry when Auth user was already deleted", async () => {
        const env = createFakeEnvironment({
            users: {},
            circles: {},
            authUsers: new Set()
        });

        const result = await deleteAccountDataAndAuth({
            uid: "already-gone",
            skipAuthTimeCheck: true,
            firestore: env.firestore,
            auth: env.auth
        });

        assert.equal(result.success, true);
        assert.equal(result.authDeleted, true);
    });

    test("reclaims expired deleting lease atomically with new attemptId", async () => {
        const nowMillis = 1_766_600_000_000;
        const env = createFakeEnvironment({
            users: { "stale-1": { email: "s@example.com" } },
            authUsers: new Set(["stale-1"]),
            deletionLocks: {
                "stale-1": {
                    uid: "stale-1",
                    status: "deleting",
                    attemptId: "old-attempt",
                    startedAt: nowMillis - 600_000,
                    leaseExpiresAt: nowMillis - 1_000
                }
            }
        });

        const result = await deleteAccountDataAndAuth({
            uid: "stale-1",
            attemptId: "new-attempt",
            nowMillis,
            skipAuthTimeCheck: true,
            firestore: env.firestore,
            auth: env.auth
        });

        assert.equal(result.success, true);
        assert.equal(result.authDeleted, true);
        assert.equal(env.deletionLocks["stale-1"].status, "completed");
        assert.equal(env.deletionLocks["stale-1"].attemptId, "new-attempt");
    });

    test("recovers a 24-hour legacy deleting lock that has only startedAt", async () => {
        const nowMillis = 1_766_600_000_000;
        const env = createFakeEnvironment({
            users: { "legacy-stale": { email: "legacy@example.com" } },
            authUsers: new Set(["legacy-stale"]),
            deletionLocks: {
                "legacy-stale": {
                    uid: "legacy-stale",
                    status: "deleting",
                    startedAt: nowMillis - 24 * 60 * 60 * 1000
                }
            }
        });

        const result = await deleteAccountDataAndAuth({
            uid: "legacy-stale",
            attemptId: "recovered-attempt",
            nowMillis,
            skipAuthTimeCheck: true,
            firestore: env.firestore,
            auth: env.auth
        });

        assert.equal(result.success, true);
        assert.equal(env.deletionLocks["legacy-stale"].status, "completed");
        assert.equal(env.deletionLocks["legacy-stale"].attemptId, "recovered-attempt");
    });

    test("never reclaims completed tombstone", async () => {
        const env = createFakeEnvironment({
            users: {},
            authUsers: new Set(),
            deletionLocks: {
                "done-1": {
                    uid: "done-1",
                    status: "completed",
                    attemptId: "first-attempt",
                    completedAt: 1_766_600_000_000
                }
            }
        });

        const result = await deleteAccountDataAndAuth({
            uid: "done-1",
            attemptId: "second-attempt",
            skipAuthTimeCheck: true,
            firestore: env.firestore,
            auth: env.auth
        });

        assert.equal(result.success, true);
        assert.equal(result.authDeleted, true);
        assert.equal(env.deletionLocks["done-1"].status, "completed");
        assert.equal(env.deletionLocks["done-1"].attemptId, "first-attempt");
    });

    test("recovery proof verifies completion without UID or Firebase session", async () => {
        const token = "a-secure-random-recovery-token-with-32-bytes";
        const requestId = "40de229c-988d-4abd-9fd5-4e223519b726";
        const env = createFakeEnvironment({
            users: { "private-uid": { email: "private@example.test" } },
            authUsers: new Set(["private-uid"])
        });
        await deleteAccountDataAndAuth({
            uid: "private-uid",
            authTimeSeconds: Math.floor(Date.now() / 1000),
            requestId,
            recoveryTokenHash: hashRecoveryToken(token),
            firestore: env.firestore,
            auth: env.auth
        });

        assert.deepEqual(await verifyDeletionRecovery({
            firestore: env.firestore, requestId, recoveryToken: token
        }), { status: "completed" });
        assert.deepEqual(await verifyDeletionRecovery({
            firestore: env.firestore, requestId, recoveryToken: `${token}-wrong`
        }), { status: "unknown" });
        assert.deepEqual(await verifyDeletionRecovery({
            firestore: env.firestore, requestId: "9bdc229c-988d-4abd-9fd5-4e223519b726", recoveryToken: token
        }), { status: "unknown" });
    });
});
