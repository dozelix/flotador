const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user: cannot read, list, or write user profiles or readings", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("readings").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      tankName: "Estanque Principal",
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Authenticated owner: valid create, profile update, tank status sync, and idempotent readings succeed", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      tankName: "Estanque Principal",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Alice M.",
      tankName: "Tinaco Norte",
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  for (const level of ["LLENO", "MEDIO", "SECO", "FALLA", "OK"]) {
    await assertSucceeds(
      aliceDb.collection("users").doc(ALICE_UID).update({
        lastLevel: level,
        lastReadingAt: new Date(Date.now() - 1500),
        updatedAt: new Date(Date.now() - 1500),
      })
    );
  }

  // Mirror Room -> Firestore deduplicated reading create
  const dedupKey = "rd_1700000000000_14";
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("readings").doc(dedupKey).set({
      userId: ALICE_UID,
      dedupKey,
      nivel: "MEDIO",
      arriba: false,
      abajo: true,
      bufferedFromFlash: true,
      recordedAtMillis: 1700000000000,
      syncedAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("readings").get()
  );

  // Idempotent retry updating only syncedAt succeeds; mutating nivel fails
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("readings").doc(dedupKey).set({
      userId: ALICE_UID,
      dedupKey,
      nivel: "MEDIO",
      arriba: false,
      abajo: true,
      bufferedFromFlash: true,
      recordedAtMillis: 1700000000000,
      syncedAt: new Date(Date.now() - 500),
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("readings").doc(dedupKey).set({
      userId: ALICE_UID,
      dedupKey,
      nivel: "SECO",
      arriba: false,
      abajo: false,
      bufferedFromFlash: false,
      recordedAtMillis: 1700000000000,
      syncedAt: new Date(Date.now() - 400),
    })
  );
});

test("Authenticated user: rejects cross-user access and list queries", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context.firestore().collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      displayName: "Bob",
      tankName: "Estanque Bob",
      createdAt: new Date(Date.now() - 10000),
      updatedAt: new Date(Date.now() - 10000),
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").doc(BOB_UID).get());
  await assertFails(aliceDb.collection("users").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("readings").get());
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).update({
      tankName: "Hijacked",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(aliceDb.collection("users").doc(BOB_UID).delete());
});

test("Security invariants: rejects invalid enum, ghost fields, immutable edits, and future timestamps", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      tankName: "Estanque Principal",
      isAdmin: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: BOB_UID,
      displayName: "Alice",
      tankName: "Estanque Principal",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      tankName: "Estanque Principal",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      lastLevel: "DESCONOCIDO",
      lastReadingAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject mismatched dedupKey vs docId
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("readings").doc("rd_12345").set({
      userId: ALICE_UID,
      dedupKey: "rd_other",
      nivel: "OK",
      bufferedFromFlash: false,
      recordedAtMillis: 1700000000000,
      syncedAt: new Date(Date.now() - 1000),
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Alice 2",
      tankName: "Estanque",
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      lastLevel: "OK",
      lastReadingAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});
