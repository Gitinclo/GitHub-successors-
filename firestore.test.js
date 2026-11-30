const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_kestrel_123";
const BOB_UID = "bob_kestrel_456";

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

function pastDate(offsetMs = 5000) {
  return new Date(Date.now() - offsetMs);
}

function repoPayload(uid) {
  const ts = pastDate(10000);
  return {
    userId: uid,
    fullName: "kestrel-dev/core-engine",
    description: "Next-gen Rust Git transport and CDC chunking daemon",
    defaultBranch: "main",
    language: "Rust",
    sourceType: "KESTREL_NATIVE",
    remoteUrl: "https://kestrel.dev/core-engine",
    starsCount: 42,
    symbolCount: 128,
    mcpEnabled: true,
    previewEnabled: true,
    vaultEnabled: true,
    createdAt: ts,
    updatedAt: ts,
  };
}

function diffPayload(uid) {
  const ts = pastDate(10000);
  return {
    userId: uid,
    repoId: "repo_1",
    stackId: "stack_auth_v2",
    parentDiffId: "diff_0",
    stackOrder: 1,
    title: "D101: Content-defined Rabin chunker",
    summary: "Implements rolling hash CDC chunk boundaries for binary blobs.",
    layerTag: "DATA_MODEL",
    branchName: "kestrel/cdc-chunker",
    status: "IN_REVIEW",
    rawPatch: "+fun chunkBytes(input: ByteArray): List<String> = emptyList()",
    additions: 48,
    deletions: 4,
    previewStatus: "LIVE",
    previewUrl: "https://preview-d101.kestrel.dev",
    previewBootMs: 132,
    createdAt: ts,
    updatedAt: ts,
  };
}

function assetPayload(uid) {
  const ts = pastDate(10000);
  return {
    userId: uid,
    repoId: "repo_1",
    fileName: "orbital_hull.obj",
    mimeType: "model/obj",
    assetKind: "MESH_3D",
    totalBytes: 245760,
    chunkCount: 16,
    uniqueChunkCount: 4,
    dedupSavedBytes: 184320,
    versionNumber: 2,
    rootSha256: "a1b2c3d4e5f60718293a4b5c6d7e8f90",
    chunkHashes: ["c0ffee1234", "deadbeef56"],
    locked: true,
    lockedByName: "Alice",
    createdAt: ts,
    updatedAt: ts,
  };
}

test("Unauthenticated user: denied across all Kestrel subcollections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/repositories`).get());
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/stackedDiffs`).get());
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/assetEntries`).get());
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/agentThreads`).get());
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/federatedRemotes`).get());
  await assertFails(
    unauthDb.doc(`users/${ALICE_UID}/repositories/repo_1`).set(repoPayload(ALICE_UID))
  );
});

test("Cross-user isolation: Bob cannot read or mutate Alice's workspace", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.doc(`users/${ALICE_UID}/repositories/repo_1`).set(repoPayload(ALICE_UID));
    await db.doc(`users/${ALICE_UID}/stackedDiffs/diff_1`).set(diffPayload(ALICE_UID));
    await db.doc(`users/${ALICE_UID}/assetEntries/asset_1`).set(assetPayload(ALICE_UID));
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection(`users/${ALICE_UID}/repositories`).get());
  await assertFails(bobDb.doc(`users/${ALICE_UID}/repositories/repo_1`).get());
  await assertFails(
    bobDb.doc(`users/${ALICE_UID}/stackedDiffs/diff_1`).update({
      status: "MERGED",
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(bobDb.doc(`users/${ALICE_UID}/assetEntries/asset_1`).delete());
});

test("Repositories: owner create, module toggle update, list, and shadow-field rejection", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ref = aliceDb.doc(`users/${ALICE_UID}/repositories/repo_1`);

  await assertSucceeds(ref.set(repoPayload(ALICE_UID)));
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/repositories`).get());

  // Valid progressive module toggle partial update
  await assertSucceeds(
    ref.update({
      mcpEnabled: true,
      previewEnabled: false,
      vaultEnabled: true,
      updatedAt: pastDate(1000),
    })
  );

  // Reject ghost/shadow field on create (including @DocumentId 'id')
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/repositories/repo_bad`).set({
      ...repoPayload(ALICE_UID),
      id: "repo_bad",
    })
  );

  // Reject tampered future timestamp
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/repositories/repo_future`).set({
      ...repoPayload(ALICE_UID),
      createdAt: new Date(Date.now() + 60000),
    })
  );

  // Reject immutable createdAt mutation on update
  await assertFails(
    ref.update({
      createdAt: pastDate(500),
      updatedAt: pastDate(500),
    })
  );
});

test("StackedDiffs: create, cascade rebase, bottom-up merge, and MERGED terminal lock", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ref = aliceDb.doc(`users/${ALICE_UID}/stackedDiffs/diff_1`);

  await assertSucceeds(ref.set(diffPayload(ALICE_UID)));
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/stackedDiffs`).get());

  // Action: Ephemeral preview & AI review update
  await assertSucceeds(
    ref.update({
      previewStatus: "LIVE",
      previewUrl: "https://preview-v2.kestrel.dev",
      previewBootMs: 118,
      aiReviewSummary: "AST verified: zero breaking symbol mutations.",
      updatedAt: pastDate(2000),
    })
  );

  // Action: Bottom-up merge transition
  await assertSucceeds(
    ref.update({
      parentDiffId: "",
      stackOrder: 0,
      status: "MERGED",
      updatedAt: pastDate(1000),
    })
  );

  // Terminal state lock: once MERGED, subsequent updates must fail
  await assertFails(
    ref.update({
      status: "DRAFT",
      updatedAt: pastDate(500),
    })
  );
});

test("AssetEntries, AgentThreads & FederatedRemotes: valid CRUD and bounds enforcement", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();

  // Asset create + lock toggle
  const assetRef = aliceDb.doc(`users/${ALICE_UID}/assetEntries/asset_1`);
  await assertSucceeds(assetRef.set(assetPayload(ALICE_UID)));
  await assertSucceeds(
    assetRef.update({
      locked: false,
      lockedByName: "",
      updatedAt: pastDate(1000),
    })
  );

  // AgentThread create + link diff
  const threadRef = aliceDb.doc(`users/${ALICE_UID}/agentThreads/thread_1`);
  await assertSucceeds(
    threadRef.set({
      userId: ALICE_UID,
      repoId: "repo_1",
      persona: "MCP_AGENT",
      prompt: "Audit the CDC chunker stack and find symbol callers",
      responseText: "Found 3 callers of chunkBytes via search_symbols.",
      mcpToolsUsed: ["search_symbols", "inspect_stack"],
      createdAt: pastDate(8000),
      updatedAt: pastDate(8000),
    })
  );
  await assertSucceeds(
    threadRef.update({
      linkedDiffId: "diff_1",
      updatedAt: pastDate(1000),
    })
  );

  // FederatedRemote create + status update
  const remoteRef = aliceDb.doc(`users/${ALICE_UID}/federatedRemotes/remote_1`);
  await assertSucceeds(
    remoteRef.set({
      userId: ALICE_UID,
      label: "GitHub Public API",
      instanceUrl: "https://api.github.com",
      protocol: "GITHUB_REST",
      status: "CONNECTED",
      latencyMs: 94,
      createdAt: pastDate(8000),
      updatedAt: pastDate(8000),
    })
  );
  await assertSucceeds(
    remoteRef.update({
      status: "CONNECTED",
      latencyMs: 82,
      updatedAt: pastDate(1000),
    })
  );

  // Invalid enum rejection
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/federatedRemotes/remote_bad`).set({
      userId: ALICE_UID,
      label: "Bad",
      instanceUrl: "https://bad.example",
      protocol: "UNKNOWN_PROTO",
      status: "CONNECTED",
      latencyMs: 10,
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    })
  );
});
