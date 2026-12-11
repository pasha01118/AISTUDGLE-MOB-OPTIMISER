const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_123";
const BOB_UID = "bob_uid_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validProfilePayload(uid, timestamp = new Date(Date.now() - 2000)) {
  return {
    userId: uid,
    displayName: "Alice Optimiser",
    darkThemeEnabled: true,
    highContrastEnabled: false,
    autoJunkCleanEnabled: true,
    smartPowerEnabled: true,
    sleepStartHour: 23,
    sleepStartMinute: 0,
    sleepEndHour: 7,
    sleepEndMinute: 0,
    createdAt: timestamp,
    updatedAt: timestamp,
  };
}

function validLogPayload(uid, timestamp = new Date(Date.now() - 2000)) {
  return {
    userId: uid,
    activityType: "JUNK_CLEAN",
    description: "Cleaned 420 MB of temporary cache files",
    deviceModel: "Pixel 9 Pro",
    recordedAtMs: Date.now() - 3000,
    createdAt: timestamp,
    updatedAt: timestamp,
  };
}

function validSnapshotPayload(uid, timestamp = new Date(Date.now() - 2000)) {
  return {
    userId: uid,
    note: "Weekly encrypted backup",
    recordsCount: 24,
    deviceModel: "Pixel 9 Pro",
    encryptedDigest: "sha256_abc123",
    createdAt: timestamp,
    updatedAt: timestamp,
  };
}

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

test("Unauthenticated users are denied across all collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set(validProfilePayload(ALICE_UID))
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("optimization_logs").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("optimization_logs")
      .doc("log_1")
      .set(validLogPayload(ALICE_UID))
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("cloud_snapshots").get()
  );
});

test("UserProfile: owner can create, read, and partially update; cross-user and invalid payloads fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);

  // Valid create
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(validProfilePayload(ALICE_UID, created))
  );

  // Owner read succeeds; listing /users is denied; Bob read/write denied
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());
  await assertFails(aliceDb.collection("users").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      displayName: "Hijacked",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Valid partial update preserving createdAt & userId
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      darkThemeEnabled: false,
      sleepStartHour: 22,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject immutable createdAt modification
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject shadow/ghost field injection
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject out-of-range sleep hour
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      sleepStartHour: 25,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("CloudOptimizationLog: Kotlin create, optional summaryNote, partial update, list query, and security bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const aliceLogs = aliceDb.collection("users").doc(ALICE_UID).collection("optimization_logs");

  // Empty subcollection list succeeds for owner (matches repository observeLogs)
  await assertSucceeds(aliceLogs.orderBy("createdAt", "desc").limit(50).get());

  // Valid create without optional summaryNote (matches .filterValues { it != null })
  await assertSucceeds(aliceLogs.doc("log_1").set(validLogPayload(ALICE_UID, created)));

  // Valid create with optional summaryNote
  await assertSucceeds(
    aliceLogs.doc("log_2").set({
      ...validLogPayload(ALICE_UID, created),
      activityType: "BATTERY_SAVER",
      summaryNote: "Triggered before overnight sleep window",
    })
  );

  // Valid partial update on description & summaryNote
  await assertSucceeds(
    aliceLogs.doc("log_1").update({
      description: "Cleaned 420 MB of cache and residual temp files",
      summaryNote: "Verified post-cleanup",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject redundant @DocumentId "id" field on create
  await assertFails(
    aliceLogs.doc("log_bad_id").set({
      id: "log_bad_id",
      ...validLogPayload(ALICE_UID, created),
    })
  );

  // Reject future timestamp (> request.time)
  await assertFails(
    aliceLogs.doc("log_future").set(validLogPayload(ALICE_UID, new Date(Date.now() + 60000)))
  );

  // Reject invalid activityType casing (must be UPPER_SNAKE_CASE)
  await assertFails(
    aliceLogs.doc("log_bad_type").set({
      ...validLogPayload(ALICE_UID, created),
      activityType: "junk clean!",
    })
  );

  // Reject oversized description (> 500 chars)
  await assertFails(
    aliceLogs.doc("log_oversized").set({
      ...validLogPayload(ALICE_UID, created),
      description: "x".repeat(501),
    })
  );

  // Reject cross-user list/read/write/delete by Bob
  const bobTargetingAlice = bobDb.collection("users").doc(ALICE_UID).collection("optimization_logs");
  await assertFails(bobTargetingAlice.get());
  await assertFails(bobTargetingAlice.doc("log_1").get());
  await assertFails(bobTargetingAlice.doc("log_1").delete());

  // Owner delete succeeds
  await assertSucceeds(aliceLogs.doc("log_1").delete());
});

test("CloudBackupSnapshot: owner create, list, partial update, delete; invalid & cross-user rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const aliceSnapshots = aliceDb.collection("users").doc(ALICE_UID).collection("cloud_snapshots");

  // Empty subcollection list succeeds
  await assertSucceeds(aliceSnapshots.orderBy("createdAt", "desc").limit(25).get());

  // Valid create
  await assertSucceeds(
    aliceSnapshots.doc("snap_1").set(validSnapshotPayload(ALICE_UID, created))
  );

  // Valid partial update of note
  await assertSucceeds(
    aliceSnapshots.doc("snap_1").update({
      note: "Updated weekly snapshot note",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject tampering with recordsCount on update (not in affectedKeys allowlist)
  await assertFails(
    aliceSnapshots.doc("snap_1").update({
      recordsCount: 999,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject cross-user read/write by Bob
  const bobTargetingAlice = bobDb.collection("users").doc(ALICE_UID).collection("cloud_snapshots");
  await assertFails(bobTargetingAlice.get());
  await assertFails(bobTargetingAlice.doc("snap_1").get());

  // Owner delete succeeds
  await assertSucceeds(aliceSnapshots.doc("snap_1").delete());
});

test("CloudAgentSkill & CloudAgentMemory: owner CRUD succeeds; cross-user and invalid enum/bounds rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);

  const aliceSkills = aliceDb.collection("users").doc(ALICE_UID).collection("agent_skills");
  const aliceMemories = aliceDb.collection("users").doc(ALICE_UID).collection("agent_memories");

  // Empty subcollection lists succeed
  await assertSucceeds(aliceSkills.orderBy("createdAt", "desc").limit(30).get());
  await assertSucceeds(aliceMemories.orderBy("createdAt", "desc").limit(50).get());

  // Valid skill create & partial update
  await assertSucceeds(
    aliceSkills.doc("skill_1").set({
      userId: ALICE_UID,
      name: "Thermal Throttling Guard",
      description: "Monitors battery heat spikes and triggers Eco profile",
      level: 3,
      status: "ENABLED",
      source: "Gemini",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    aliceSkills.doc("skill_1").update({
      level: 4,
      status: "TUNING",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject invalid skill status enum
  await assertFails(
    aliceSkills.doc("skill_bad").set({
      userId: ALICE_UID,
      name: "Bad Skill",
      description: "Invalid status value",
      level: 1,
      status: "INVALID_STATE",
      source: "Core",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Valid memory create & partial update
  await assertSucceeds(
    aliceMemories.doc("mem_1").set({
      userId: ALICE_UID,
      category: "OBSERVATION",
      content: "User prefers Battery Saver automatically below 25%",
      importance: 8,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    aliceMemories.doc("mem_1").update({
      importance: 9,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject out-of-range importance (> 10)
  await assertFails(
    aliceMemories.doc("mem_bad").set({
      userId: ALICE_UID,
      category: "SYSTEM_RULE",
      content: "Invalid importance",
      importance: 99,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Cross-user access denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("agent_skills").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("agent_memories").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("agent_memories").doc("mem_1").delete()
  );

  // Owner deletes succeed
  await assertSucceeds(aliceSkills.doc("skill_1").delete());
  await assertSucceeds(aliceMemories.doc("mem_1").delete());
});
