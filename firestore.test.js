const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_user_001";
const BOB_UID = "bob_user_002";
const OWNER_UID = "owner_nexora_001";
const OWNER_EMAIL = "mrmwankenja@gmail.com";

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

test("Unauthenticated users are denied across all collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("credit_packages").get());
  await assertFails(unauthDb.collection("ai_models").get());
  await assertFails(unauthDb.collection("platform_config").doc("settings").get());
  await assertFails(unauthDb.collection("system_logs").get());
});

test("User registration: valid self-create succeeds; role escalation or extra credits fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();

  const ts = pastDate();
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      email: "alice@example.com",
      displayName: "Alice",
      role: "user",
      creditsBalance: 25,
      totalGenerations: 0,
      preferredLanguage: "en",
      darkTheme: true,
      accountStatus: "active",
      subscriptionTier: "free",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Reject self-assigned owner role or inflated credits
  const bobDb = testEnv.authenticatedContext(BOB_UID, {
    email: "bob@example.com",
    email_verified: true,
  }).firestore();

  await assertFails(
    bobDb.collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      email: "bob@example.com",
      displayName: "Bob",
      role: "owner",
      creditsBalance: 25,
      totalGenerations: 0,
      preferredLanguage: "en",
      darkTheme: true,
      accountStatus: "active",
      subscriptionTier: "free",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertFails(
    bobDb.collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      email: "bob@example.com",
      displayName: "Bob",
      role: "user",
      creditsBalance: 9999,
      totalGenerations: 0,
      preferredLanguage: "en",
      darkTheme: true,
      accountStatus: "active",
      subscriptionTier: "free",
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("Email spoofing with unverified admin email is rejected", async () => {
  const spoofDb = testEnv.authenticatedContext("spoof_uid", {
    email: OWNER_EMAIL,
    email_verified: false,
  }).firestore();

  await assertFails(
    spoofDb.collection("platform_config").doc("settings").set({
      publicRegistration: true,
      workerBaseUrl: "https://gpu.nexora.example",
      storageMode: "local_worker",
      imageCostCredits: 2,
      video5sCostCredits: 10,
      video15sCostCredits: 25,
      video60sCostCredits: 80,
      audioCostCredits: 2,
      upscaleCostCredits: 5,
      tzsPerCredit: 250,
      livePaymentsActive: false,
      updatedAt: pastDate(),
    })
  );
});

test("Verified owner can configure platform, packages, models, and list users", async () => {
  const ownerDb = testEnv.authenticatedContext(OWNER_UID, {
    email: OWNER_EMAIL,
    email_verified: true,
  }).firestore();

  const ts = pastDate();
  await assertSucceeds(
    ownerDb.collection("platform_config").doc("settings").set({
      publicRegistration: true,
      workerBaseUrl: "https://gpu.nexora.example",
      storageMode: "local_worker",
      imageCostCredits: 2,
      video5sCostCredits: 10,
      video15sCostCredits: 25,
      video60sCostCredits: 80,
      audioCostCredits: 2,
      upscaleCostCredits: 5,
      tzsPerCredit: 250,
      livePaymentsActive: false,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    ownerDb.collection("credit_packages").doc("starter_tzs").set({
      title: "Starter Studio",
      credits: 40,
      priceTzs: 10000,
      badge: "Popular",
      active: true,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    ownerDb.collection("ai_models").doc("wan_2_2").set({
      modelKey: "wan-2.2",
      displayName: "Wan 2.2 Cinematic",
      category: "video",
      licenseName: "Apache-2.0",
      minVramGb: 16,
      supportsQuantization: true,
      creditMultiplier: 1.5,
      enabled: true,
      runtimeHost: "self_hosted_gpu_worker",
      notes: "High fidelity video generation",
      updatedAt: ts,
    })
  );

  await assertSucceeds(ownerDb.collection("users").get());
});

test("User isolation, credit debit, verified failure refund, and pending TZS purchase", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, {
    email: "bob@example.com",
    email_verified: true,
  }).firestore();

  const ts = pastDate(10000);
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      email: "alice@example.com",
      displayName: "Alice",
      role: "user",
      creditsBalance: 25,
      totalGenerations: 0,
      preferredLanguage: "sw",
      darkTheme: true,
      accountStatus: "active",
      subscriptionTier: "free",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Cross-user read/list denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").get());

  // User cannot self-mint credits directly
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      creditsBalance: 500,
      updatedAt: pastDate(1000),
    })
  );

  // Valid credit debit + generation creation
  const genId = "gen_001";
  const batch1 = aliceDb.batch();
  batch1.update(aliceDb.collection("users").doc(ALICE_UID), {
    creditsBalance: 15,
    totalGenerations: 1,
    updatedAt: pastDate(4000),
  });
  batch1.set(
    aliceDb.collection("users").doc(ALICE_UID).collection("generations").doc(genId),
    {
      userId: ALICE_UID,
      mediaType: "video",
      mode: "text_to_video",
      modelId: "wan-2.2",
      engineBackend: "self_hosted_gpu_worker",
      prompt: "Serengeti sunset drone sweep",
      negativePrompt: "blurry",
      aspectRatio: "16:9",
      resolution: "720p",
      nativeResolution: true,
      durationSeconds: 5,
      cameraMovement: "Aerial Pan",
      audioLanguage: "sw",
      status: "processing",
      progressPercent: 10,
      creditsCharged: 10,
      refunded: false,
      createdAt: pastDate(4000),
      updatedAt: pastDate(4000),
    }
  );
  batch1.set(
    aliceDb.collection("users").doc(ALICE_UID).collection("transactions").doc("tx_debit_1"),
    {
      userId: ALICE_UID,
      txType: "DEBIT",
      creditsDelta: -10,
      amountTzs: 0,
      paymentMethod: "NONE",
      status: "completed",
      note: "Video generation wan-2.2 (5s)",
      createdAt: pastDate(4000),
    }
  );
  await assertSucceeds(batch1.commit());

  // Verified atomic failure refund succeeds
  const batchRefund = aliceDb.batch();
  batchRefund.update(
    aliceDb.collection("users").doc(ALICE_UID).collection("generations").doc(genId),
    {
      status: "failed",
      refunded: true,
      errorMessage: "GPU worker offline",
      updatedAt: pastDate(1000),
    }
  );
  batchRefund.update(aliceDb.collection("users").doc(ALICE_UID), {
    creditsBalance: 25,
    lastRefundedGenerationId: genId,
    updatedAt: pastDate(1000),
  });
  batchRefund.set(
    aliceDb.collection("users").doc(ALICE_UID).collection("transactions").doc("tx_refund_1"),
    {
      userId: ALICE_UID,
      txType: "REFUND",
      creditsDelta: 10,
      amountTzs: 0,
      paymentMethod: "NONE",
      status: "completed",
      note: "Automatic refund for failed generation",
      createdAt: pastDate(1000),
    }
  );
  await assertSucceeds(batchRefund.commit());

  // Cannot self-approve a mobile money purchase as completed
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("transactions").doc("tx_fake_buy").set({
      userId: ALICE_UID,
      txType: "PURCHASE",
      creditsDelta: 100,
      amountTzs: 25000,
      paymentMethod: "MPESA",
      paymentReference: "MPESA123",
      phoneNumber: "+255700000000",
      status: "completed",
      note: "Self approved fake purchase",
      createdAt: pastDate(500),
    })
  );

  // Pending verification purchase succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("transactions").doc("tx_buy_pending").set({
      userId: ALICE_UID,
      txType: "PURCHASE",
      creditsDelta: 40,
      amountTzs: 10000,
      paymentMethod: "MPESA",
      paymentReference: "MPESA_REF_8821",
      phoneNumber: "+255754000000",
      status: "pending_verification",
      note: "Starter Studio package request",
      createdAt: pastDate(500),
    })
  );
});
