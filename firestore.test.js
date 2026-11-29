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

function validTranscriptionPayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    title: "Neon Riff in Drop D",
    sourceLabel: "Built-in Drop D Stem",
    tuningId: "drop_d",
    tuningName: "Drop D (D A D G B E)",
    tuningMidi: [38, 45, 50, 55, 59, 64],
    tuningConfidence: 0.94,
    centsOffset: -2.5,
    bpm: 118,
    durationSeconds: 8.4,
    noteCount: 16,
    sensitivity: 0.5,
    guitarCountDetected: 2,
    guitarDetectionSummary: "2 Guitars Detected (82%)",
    modelEngine: "Spotify Basic Pitch (nmp.tflite) + Spectral HPS + Viterbi",
    asciiTab: "e|---|\nB|---|\nG|---|\nD|-0-|\nA|-0-|\nD|-0-|",
    eventsCompact: ["0|450|0|0|38|105|0", "500|450|1|0|45|98|0"],
    leadEventsCompact: ["500|450|1|0|45|98|0"],
    rhythmEventsCompact: ["0|450|0|0|38|105|0"],
    starred: false,
    createdAt: now,
    updatedAt: now,
    ...overrides,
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

test("Unauthenticated user cannot read or write transcriptions", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("transcriptions").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("transcriptions")
      .doc("tab_1")
      .set(validTranscriptionPayload(ALICE_UID))
  );
});

test("Authenticated owner: valid create, list, partial updates, and delete succeed", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ref = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("transcriptions")
    .doc("tab_1");

  await assertSucceeds(ref.set(validTranscriptionPayload(ALICE_UID)));

  // Mirror Kotlin observeTranscriptions list query
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("transcriptions").get()
  );

  // Action 1: Toggle starred
  await assertSucceeds(
    ref.update({
      starred: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Action 2: Rename title
  await assertSucceeds(
    ref.update({
      title: "Drop D Riff v2",
      updatedAt: new Date(Date.now() - 800),
    })
  );

  // Action 3: Re-tune & re-finger
  await assertSucceeds(
    ref.update({
      tuningId: "standard",
      tuningName: "Standard (E A D G B E)",
      tuningMidi: [40, 45, 50, 55, 59, 64],
      bpm: 120,
      noteCount: 2,
      asciiTab: "e|---|\nB|---|\nG|---|\nD|---|\nA|-0-|\nE|-0-|",
      eventsCompact: ["0|450|0|0|40|105|0"],
      leadEventsCompact: [],
      rhythmEventsCompact: ["0|450|0|0|40|105|0"],
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertSucceeds(ref.delete());
});

test("Security bounds: reject @DocumentId field, ghost fields, future timestamps, and invalid values", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const col = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("transcriptions");

  // Reject 'id' field in write payload
  await assertFails(
    col.doc("tab_bad_id").set(validTranscriptionPayload(ALICE_UID, { id: "tab_bad_id" }))
  );

  // Reject ghost field
  await assertFails(
    col.doc("tab_ghost").set(validTranscriptionPayload(ALICE_UID, { isAdmin: true }))
  );

  // Reject future createdAt
  await assertFails(
    col
      .doc("tab_future")
      .set(validTranscriptionPayload(ALICE_UID, { createdAt: new Date(Date.now() + 60000) }))
  );

  // Reject cross-user spoofed userId inside owner's path
  await assertFails(
    col.doc("tab_spoof").set(validTranscriptionPayload(BOB_UID))
  );

  // Create valid doc then test immutable createdAt update rejection
  await assertSucceeds(col.doc("tab_imm").set(validTranscriptionPayload(ALICE_UID)));
  await assertFails(
    col.doc("tab_imm").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Cross-user isolation: Alice cannot read, list, update, or delete Bob's transcriptions", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx
      .firestore()
      .collection("users")
      .doc(BOB_UID)
      .collection("transcriptions")
      .doc("bob_tab")
      .set(validTranscriptionPayload(BOB_UID));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobCol = aliceDb
    .collection("users")
    .doc(BOB_UID)
    .collection("transcriptions");

  await assertFails(bobCol.get());
  await assertFails(bobCol.doc("bob_tab").get());
  await assertFails(
    bobCol.doc("bob_tab").update({
      title: "Hijacked",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(bobCol.doc("bob_tab").delete());
});
