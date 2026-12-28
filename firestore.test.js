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

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validLeadPayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 5000);
  return {
    userId: uid,
    osmKey: "node_123456",
    businessName: "Corner Bakery",
    category: "Cafes & Bakeries",
    city: "Austin, TX",
    address: "100 Main St",
    phone: "+15125550199",
    openingHours: "Mo-Fr 07:00-17:00",
    latitude: 30.2672,
    longitude: -97.7431,
    status: "NEW",
    outreachMessage: "Hi Corner Bakery team, I noticed you do not have a website listed.",
    websiteGenerated: false,
    websiteNotes: "",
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

test("Unauthenticated user cannot read, list, create, update, or delete leads", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ref = unauthDb.collection("users").doc(ALICE_UID).collection("leads").doc("node_123456");
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("leads").get());
  await assertFails(ref.get());
  await assertFails(ref.set(validLeadPayload(ALICE_UID)));
  await assertFails(ref.delete());
});

test("Owner can list empty subcollection, create, read, partially update, and delete lead", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const col = aliceDb.collection("users").doc(ALICE_UID).collection("leads");
  const ref = col.doc("node_123456");

  // Empty list query matches repository observeLeads()
  await assertSucceeds(col.get());

  // Create without @DocumentId `id` field
  await assertSucceeds(ref.set(validLeadPayload(ALICE_UID)));

  // Read own lead and list collection
  await assertSucceeds(ref.get());
  await assertSucceeds(col.get());

  // Partial update preserves userId, osmKey, createdAt
  await assertSucceeds(
    ref.update({
      status: "CONTACTED",
      outreachMessage: "Updated WhatsApp pitch",
      websiteGenerated: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Delete own lead
  await assertSucceeds(ref.delete());
});

test("Cross-user access is completely blocked", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx
      .firestore()
      .collection("users")
      .doc(BOB_UID)
      .collection("leads")
      .doc("node_999")
      .set(validLeadPayload(BOB_UID, { osmKey: "node_999" }));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobLead = aliceDb.collection("users").doc(BOB_UID).collection("leads").doc("node_999");

  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("leads").get());
  await assertFails(bobLead.get());
  await assertFails(bobLead.set(validLeadPayload(BOB_UID, { osmKey: "node_999" })));
  await assertFails(bobLead.update({ status: "WON", updatedAt: new Date(Date.now() - 1000) }));
  await assertFails(bobLead.delete());
});

test("Shadow fields, @DocumentId id key, invalid status, future timestamp, and immutable mutations are rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const col = aliceDb.collection("users").doc(ALICE_UID).collection("leads");

  // Reject ghost field
  await assertFails(col.doc("node_ghost").set(validLeadPayload(ALICE_UID, { osmKey: "node_ghost", isAdmin: true })));

  // Reject @DocumentId `id` field
  await assertFails(col.doc("node_id").set(validLeadPayload(ALICE_UID, { osmKey: "node_id", id: "node_id" })));

  // Reject invalid status enum
  await assertFails(col.doc("node_bad_status").set(validLeadPayload(ALICE_UID, { osmKey: "node_bad_status", status: "HACKED" })));

  // Reject future timestamp
  await assertFails(col.doc("node_future").set(validLeadPayload(ALICE_UID, { osmKey: "node_future", createdAt: new Date(Date.now() + 60000) })));

  // Reject oversized businessName
  await assertFails(col.doc("node_big").set(validLeadPayload(ALICE_UID, { osmKey: "node_big", businessName: "A".repeat(161) })));

  // Reject poisoned document ID
  await assertFails(col.doc("bad id with spaces").set(validLeadPayload(ALICE_UID)));

  // Reject immutable field edits
  const validRef = col.doc("node_123456");
  await assertSucceeds(validRef.set(validLeadPayload(ALICE_UID)));
  await assertFails(validRef.update({ osmKey: "node_changed", updatedAt: new Date(Date.now() - 1000) }));
  await assertFails(validRef.update({ userId: BOB_UID, updatedAt: new Date(Date.now() - 1000) }));
  await assertFails(validRef.update({ createdAt: new Date(Date.now() - 1000), updatedAt: new Date(Date.now() - 1000) }));
});

test("Global default-deny blocks arbitrary collections", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("leads").get());
  await assertFails(aliceDb.collection("admins").doc(ALICE_UID).set({ role: "admin" }));
});
