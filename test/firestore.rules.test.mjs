import fs from "node:fs";
import {
    after,
    before,
    test
} from "node:test";

import {
    initializeTestEnvironment,
    assertFails,
    assertSucceeds
} from "@firebase/rules-unit-testing";

import {
    doc,
    getDoc,
    setDoc,
    updateDoc
} from "firebase/firestore";

let testEnv;

before(async () => {
    testEnv = await initializeTestEnvironment({
        projectId: "muslim-culture-rules-test",
        firestore: {
            rules: fs.readFileSync(
                new URL("../firestore.rules", import.meta.url),
                "utf8"
            )
        }
    });

    await testEnv.withSecurityRulesDisabled(async (context) => {
        const db = context.firestore();

        await setDoc(doc(db, "users/user-a"), {
            displayName: "Pengguna A",
            email: "a@example.com"
        });

        await setDoc(doc(db, "users/user-b"), {
            displayName: "Pengguna B",
            email: "b@example.com"
        });

        await setDoc(
            doc(db, "users/user-a/prayerCheckIns/checkin-1"),
            {
                prayerType: "SUBUH",
                prayerDate: "2026-12-25"
            }
        );

        await setDoc(
            doc(db, "users/user-b/prayerCheckIns/checkin-1"),
            {
                prayerType: "SUBUH",
                prayerDate: "2026-12-25"
            }
        );

        await setDoc(
            doc(db, "users/user-a/streak/current"),
            {
                dailyOrangeStreak: 5,
                onTimeBlueStreak: 3
            }
        );

        await setDoc(
            doc(db, "users/user-b/streak/current"),
            {
                dailyOrangeStreak: 8,
                onTimeBlueStreak: 4
            }
        );

        await setDoc(doc(db, "circles/circle-1"), {
            name: "Circle Pengujian",
            ownerUid: "user-a"
        });

        await setDoc(
            doc(db, "circles/circle-1/members/user-a"),
            {
                uid: "user-a",
                role: "owner",
                status: "active"
            }
        );

        await setDoc(
            doc(db, "circles/circle-1/members/user-b"),
            {
                uid: "user-b",
                role: "member",
                status: "active"
            }
        );

        await setDoc(
            doc(db, "circles/circle-1/members/user-c"),
            {
                uid: "user-c",
                role: "member",
                status: "inactive"
            }
        );

        await setDoc(
            doc(db, "circles/circle-1/members/user-blocked"),
            {
                uid: "user-blocked",
                role: "member",
                status: "blocked"
            }
        );

        await setDoc(
            doc(db, "circles/circle-1/progress/user-a"),
            {
                dailyOrangeStreak: 5,
                onTimeBlueStreak: 3,
                hasPrayedCurrentTime: true,
                updatedAt: 1766600000000
            }
        );

        await setDoc(
            doc(db, "circles/circle-1/progress/user-b"),
            {
                dailyOrangeStreak: 8,
                onTimeBlueStreak: 4,
                hasPrayedCurrentTime: false,
                updatedAt: 1766600000000
            }
        );

        await setDoc(
            doc(db, "circles/circle-1/progress/user-c"),
            {
                dailyOrangeStreak: 2,
                onTimeBlueStreak: 1,
                hasPrayedCurrentTime: false,
                updatedAt: 1766600000000
            }
        );
    });
});

after(async () => {
    if (testEnv) {
        await testEnv.cleanup();
    }
});

// ==========================================
// PROFIL PENGGUNA
// ==========================================

test("pengguna dapat membaca profil sendiri", async () => {
    const db = testEnv.authenticatedContext("user-a").firestore();

    await assertSucceeds(
        getDoc(doc(db, "users/user-a"))
    );
});

test("pengguna dapat mengubah nama profil sendiri", async () => {
    const db = testEnv.authenticatedContext("user-a").firestore();

    await assertSucceeds(
        updateDoc(doc(db, "users/user-a"), {
            displayName: "Nama Baru"
        })
    );
});

test("pengguna tidak dapat membaca profil orang lain", async () => {
    const db = testEnv.authenticatedContext("user-a").firestore();

    await assertFails(
        getDoc(doc(db, "users/user-b"))
    );
});

test("pengguna tidak dapat mengubah profil orang lain", async () => {
    const db = testEnv.authenticatedContext("user-a").firestore();

    await assertFails(
        updateDoc(doc(db, "users/user-b"), {
            displayName: "Diubah oleh A"
        })
    );
});

test("pengguna tidak dapat mengganti UID profil sendiri", async () => {
    const db = testEnv.authenticatedContext("user-a").firestore();

    await assertFails(
        updateDoc(doc(db, "users/user-a"), {
            uid: "user-b"
        })
    );
});

test("pengguna tidak dapat mengganti email profil melalui rules profil", async () => {
    const db = testEnv.authenticatedContext("user-a").firestore();

    await assertFails(
        updateDoc(doc(db, "users/user-a"), {
            email: "email-baru@example.com"
        })
    );
});

// ==========================================
// CHECK-IN DAN STREAK PRIBADI
// ==========================================

test("pengguna dapat membaca check-in sendiri", async () => {
    const db = testEnv.authenticatedContext("user-a").firestore();

    await assertSucceeds(
        getDoc(doc(db, "users/user-a/prayerCheckIns/checkin-1"))
    );
});

test("pengguna tidak dapat membaca check-in orang lain", async () => {
    const db = testEnv.authenticatedContext("user-a").firestore();

    await assertFails(
        getDoc(doc(db, "users/user-b/prayerCheckIns/checkin-1"))
    );
});

test("pengguna dapat membaca streak sendiri", async () => {
    const db = testEnv.authenticatedContext("user-a").firestore();

    await assertSucceeds(
        getDoc(doc(db, "users/user-a/streak/current"))
    );
});

test("pengguna tidak dapat membaca streak orang lain", async () => {
    const db = testEnv.authenticatedContext("user-a").firestore();

    await assertFails(
        getDoc(doc(db, "users/user-b/streak/current"))
    );
});

test("pengguna tidak dapat membuat check-in untuk akun lain", async () => {
    const db = testEnv.authenticatedContext("user-a").firestore();

    await assertFails(
        setDoc(doc(db, "users/user-b/prayerCheckIns/checkin-2"), {
            prayerType: "DZUHUR",
            prayerDate: "2026-12-26"
        })
    );
});

test("pengguna tidak dapat mengubah check-in akun lain", async () => {
    const db = testEnv.authenticatedContext("user-a").firestore();

    await assertFails(
        updateDoc(doc(db, "users/user-b/prayerCheckIns/checkin-1"), {
            prayerType: "DZUHUR"
        })
    );
});

test("pengguna tidak dapat membuat streak untuk akun lain", async () => {
    const db = testEnv.authenticatedContext("user-a").firestore();

    await assertFails(
        setDoc(doc(db, "users/user-b/streak/new-streak"), {
            dailyOrangeStreak: 100,
            onTimeBlueStreak: 100
        })
    );
});

test("pengguna tidak dapat mengubah streak akun lain", async () => {
    const db = testEnv.authenticatedContext("user-a").firestore();

    await assertFails(
        updateDoc(doc(db, "users/user-b/streak/current"), {
            dailyOrangeStreak: 999
        })
    );
});

test("pengguna tanpa autentikasi tidak dapat membaca check-in", async () => {
    const db = testEnv.unauthenticatedContext().firestore();

    await assertFails(
        getDoc(doc(db, "users/user-a/prayerCheckIns/checkin-1"))
    );
});

test("pengguna tanpa autentikasi tidak dapat menulis check-in dan streak", async () => {
    const db = testEnv.unauthenticatedContext().firestore();

    await assertFails(
        setDoc(doc(db, "users/user-a/prayerCheckIns/unauth-checkin"), {
            prayerType: "ASHAR",
            prayerDate: "2026-12-26"
        })
    );

    await assertFails(
        setDoc(doc(db, "users/user-a/streak/unauth-streak"), {
            dailyOrangeStreak: 100,
            onTimeBlueStreak: 100
        })
    );
});

// ==========================================
// AKSES CIRCLE
// ==========================================

test("anggota aktif dapat membaca progres anggota Circle", async () => {
    const db = testEnv.authenticatedContext("user-a").firestore();

    await assertSucceeds(
        getDoc(doc(db, "circles/circle-1/progress/user-b"))
    );
});

test("anggota aktif dapat membaca progres sendiri di Circle", async () => {
    const db = testEnv.authenticatedContext("user-b").firestore();

    await assertSucceeds(
        getDoc(doc(db, "circles/circle-1/progress/user-b"))
    );
});

test("nonanggota tidak dapat membaca progres Circle", async () => {
    const db = testEnv.authenticatedContext("user-d").firestore();

    await assertFails(
        getDoc(doc(db, "circles/circle-1/progress/user-a"))
    );
});

test("anggota tidak aktif tidak dapat membaca progres Circle", async () => {
    const db = testEnv.authenticatedContext("user-c").firestore();

    await assertFails(
        getDoc(doc(db, "circles/circle-1/progress/user-a"))
    );
});

test("anggota yang diblokir tidak dapat membaca Circle, anggota, atau progres", async () => {
    const db = testEnv.authenticatedContext("user-blocked").firestore();

    await assertFails(getDoc(doc(db, "circles/circle-1")));
    await assertFails(getDoc(doc(db, "circles/circle-1/members/user-a")));
    await assertFails(getDoc(doc(db, "circles/circle-1/progress/user-a")));
});

test("nonmember cannot read Circle metadata, membership, or progress", async () => {
    const db = testEnv.authenticatedContext("user-d").firestore();

    await assertFails(getDoc(doc(db, "circles/circle-1")));
    await assertFails(getDoc(doc(db, "circles/circle-1/members/user-a")));
    await assertFails(getDoc(doc(db, "circles/circle-1/progress/user-a")));
});

test("logout tidak dapat membaca Circle atau progres anggota", async () => {
    const db = testEnv.unauthenticatedContext().firestore();

    await assertFails(getDoc(doc(db, "circles/circle-1")));
    await assertFails(getDoc(doc(db, "circles/circle-1/members/user-a")));
    await assertFails(getDoc(doc(db, "circles/circle-1/progress/user-a")));
});

test("Circle readers are denied legacy documents containing sensitive fields", async () => {
    await testEnv.withSecurityRulesDisabled(async (context) => {
        const db = context.firestore();
        await setDoc(doc(db, "circles/circle-1"), {
            name: "Circle Pengujian",
            ownerUid: "user-a",
            latitude: -6.2,
            longitude: 106.8
        });
        await setDoc(doc(db, "circles/circle-1/members/user-b"), {
            uid: "user-b",
            role: "member",
            status: "active",
            email: "private@example.com",
            latitude: -6.2,
            longitude: 106.8,
            isUdzurActive: true
        });
        await setDoc(doc(db, "circles/circle-1/progress/user-b"), {
            dailyOrangeStreak: 8,
            onTimeBlueStreak: 4,
            hasPrayedCurrentTime: false,
            updatedAt: 1766600000000,
            latitude: -6.2,
            longitude: 106.8,
            isUdzurActive: true
        });
    });

    const reader = testEnv.authenticatedContext("user-a").firestore();
    await assertFails(getDoc(doc(reader, "circles/circle-1")));
    await assertFails(getDoc(doc(reader, "circles/circle-1/members/user-b")));
    await assertFails(getDoc(doc(reader, "circles/circle-1/progress/user-b")));
});

test("anggota tidak dapat mengubah progres anggota lain", async () => {
    const db = testEnv.authenticatedContext("user-a").firestore();

    await assertFails(
        updateDoc(doc(db, "circles/circle-1/progress/user-b"), {
            dailyOrangeStreak: 999
        })
    );
});

test("pengguna tidak dapat membuat keanggotaan sendiri", async () => {
    const db = testEnv.authenticatedContext("user-d").firestore();

    await assertFails(
        setDoc(doc(db, "circles/circle-1/members/user-d"), {
            uid: "user-d",
            role: "owner",
            status: "active"
        })
    );
});

// ==========================================
// KEPEMILIKAN CIRCLE
// ==========================================

test("pemilik tidak dapat memindahkan ownerUid secara langsung", async () => {
    const db = testEnv.authenticatedContext("user-a").firestore();

    await assertFails(
        updateDoc(doc(db, "circles/circle-1"), {
            ownerUid: "user-b"
        })
    );
});

test("pengguna tidak dapat membuat Circle atas nama orang lain", async () => {
    const db = testEnv.authenticatedContext("user-a").firestore();

    await assertFails(
        setDoc(doc(db, "circles/circle-2"), {
            name: "Circle Palsu",
            ownerUid: "user-b"
        })
    );
});

// ==========================================
// PRIVASI PROGRES CIRCLE
// ==========================================

test("anggota tidak dapat menulis progres atas nama anggota lain", async () => {
    const db = testEnv.authenticatedContext("user-a").firestore();

    await assertFails(
        updateDoc(doc(db, "circles/circle-1/progress/user-b"), {
            dailyOrangeStreak: 999
        })
    );
});

test("progres Circle tidak boleh menyimpan status Udzur", async () => {
    const db = testEnv.authenticatedContext("user-a").firestore();

    await assertFails(
        updateDoc(doc(db, "circles/circle-1/progress/user-a"), {
            isUdzurActive: true
        })
    );
});

test("progres Circle tidak boleh menyimpan status Safar", async () => {
    const db = testEnv.authenticatedContext("user-a").firestore();

    await assertFails(
        updateDoc(doc(db, "circles/circle-1/progress/user-a"), {
            isSafarActive: true
        })
    );
});

test("progres Circle tidak boleh menyimpan koordinat GPS", async () => {
    const db = testEnv.authenticatedContext("user-a").firestore();

    await assertFails(
        updateDoc(doc(db, "circles/circle-1/progress/user-a"), {
            latitude: -6.9147,
            longitude: 107.6098
        })
    );
});
