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

function validAnnotation(userId, overrides = {}) {
  const past = new Date(Date.now() - 5000);
  return {
    userId,
    sourceKey: "rahbar.ir:12345",
    sectionType: "BODY",
    kind: "HIGHLIGHT",
    colorKey: "YELLOW",
    startOffset: 10,
    endOffset: 42,
    selectedQuote: "متن برگزیده",
    prefixContext: "قبل ",
    suffixContext: " بعد",
    noteText: "یادداشت آزمایشی",
    tagsCsv: "مهم",
    pinned: false,
    deleted: false,
    clientUpdatedAtMs: Date.now() - 5000,
    createdAt: past,
    updatedAt: past,
    ...overrides,
  };
}

function validMessageState(userId, overrides = {}) {
  const past = new Date(Date.now() - 5000);
  return {
    userId,
    sourceKey: "rahbar.ir:12345",
    canonicalUrl: "https://rahbar.ir/speech?cid=12345",
    title: "پیام نمونه",
    dateFormatted: "۱۴۰۵/۰۹/۲۸",
    read: true,
    bookmarked: true,
    readingParagraphIndex: 2,
    readingCharOffset: 120,
    readingProgressFraction: 0.45,
    clientUpdatedAtMs: Date.now() - 5000,
    createdAt: past,
    updatedAt: past,
    ...overrides,
  };
}

function validMeta(userId, overrides = {}) {
  const past = new Date(Date.now() - 5000);
  return {
    userId,
    autoBackupEnabled: true,
    lastBackupAt: past,
    annotationsCount: 1,
    messageStatesCount: 1,
    createdAt: past,
    updatedAt: past,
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

test("Unauthenticated users cannot read or write any user backup docs", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("users").doc(ALICE_UID).get());
  await assertFails(db.collection("users").get());
  await assertFails(
    db.collection("users").doc(ALICE_UID).collection("annotations").get()
  );
  await assertFails(
    db
      .collection("users")
      .doc(ALICE_UID)
      .collection("annotations")
      .doc("ann-1")
      .set(validAnnotation(ALICE_UID))
  );
  await assertFails(
    db
      .collection("users")
      .doc(ALICE_UID)
      .collection("messageStates")
      .doc("state-1")
      .set(validMessageState(ALICE_UID))
  );
});

test("Owner can create, update, list, and delete their own annotations", async () => {
  const db = testEnv.authenticatedContext(ALICE_UID).firestore();
  const col = db.collection("users").doc(ALICE_UID).collection("annotations");
  const ann = validAnnotation(ALICE_UID);

  await assertSucceeds(col.doc("ann-uuid-1").set(ann));
  await assertSucceeds(col.get());

  // Partial update preserving createdAt, userId, sourceKey
  await assertSucceeds(
    col.doc("ann-uuid-1").update({
      noteText: "یادداشت ویرایش‌شده",
      colorKey: "MINT",
      pinned: true,
      clientUpdatedAtMs: Date.now() - 1000,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject annotation without optional noteText (null omitted)
  const withoutNote = validAnnotation(ALICE_UID);
  delete withoutNote.noteText;
  await assertSucceeds(col.doc("ann-uuid-2").set(withoutNote));

  // Reject immutable field mutation
  await assertFails(
    col.doc("ann-uuid-1").update({
      sourceKey: "rahbar.ir:99999",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    col.doc("ann-uuid-1").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject future timestamps and invalid extra keys
  await assertFails(
    col
      .doc("ann-uuid-future")
      .set(validAnnotation(ALICE_UID, { updatedAt: new Date(Date.now() + 60000) }))
  );
  await assertFails(
    col
      .doc("ann-uuid-extra")
      .set(validAnnotation(ALICE_UID, { id: "ann-uuid-extra" }))
  );
  await assertFails(
    col
      .doc("ann-uuid-bad-range")
      .set(validAnnotation(ALICE_UID, { startOffset: 50, endOffset: 10 }))
  );

  await assertSucceeds(col.doc("ann-uuid-2").delete());
});

test("Cross-user isolation: Alice cannot read, list, or write Bob's backups", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const adminDb = ctx.firestore();
    await adminDb.collection("users").doc(BOB_UID).set(validMeta(BOB_UID));
    await adminDb
      .collection("users")
      .doc(BOB_UID)
      .collection("annotations")
      .doc("bob-ann-1")
      .set(validAnnotation(BOB_UID));
    await adminDb
      .collection("users")
      .doc(BOB_UID)
      .collection("messageStates")
      .doc("bob-state-1")
      .set(validMessageState(BOB_UID));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").doc(BOB_UID).get());
  await assertFails(aliceDb.collection("users").get());
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("annotations").get()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("annotations")
      .doc("bob-ann-1")
      .get()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("annotations")
      .doc("bob-ann-1")
      .update({ pinned: true })
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("messageStates")
      .doc("bob-state-1")
      .get()
  );
});

test("Owner can manage messageStates and backup meta with bounds enforced", async () => {
  const db = testEnv.authenticatedContext(ALICE_UID).firestore();
  const userDoc = db.collection("users").doc(ALICE_UID);
  const statesCol = userDoc.collection("messageStates");

  await assertSucceeds(userDoc.set(validMeta(ALICE_UID)));
  await assertSucceeds(userDoc.get());
  await assertSucceeds(
    userDoc.update({
      autoBackupEnabled: false,
      lastBackupAt: new Date(Date.now() - 1000),
      annotationsCount: 2,
      messageStatesCount: 1,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(
    statesCol.doc("abcdef1234567890").set(validMessageState(ALICE_UID))
  );
  await assertSucceeds(statesCol.get());

  // Progress fraction > 1.0 rejected
  await assertFails(
    statesCol
      .doc("bad-progress")
      .set(validMessageState(ALICE_UID, { readingProgressFraction: 1.5 }))
  );
});
