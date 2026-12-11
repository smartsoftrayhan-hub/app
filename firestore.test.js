const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_shop_123";
const BOB_UID = "bob_shop_456";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validInvoicePayload(uid, overrides = {}) {
  const past = new Date(Date.now() - 2000);
  return {
    userId: uid,
    invoiceNumber: "INV-20261211-001",
    customerName: "Rahim Traders",
    customerPhone: "01711000000",
    items: [
      {
        productName: "Cotton T-Shirt",
        quantity: 2,
        unitPrice: 450,
        lineTotal: 900,
      },
    ],
    subtotal: 900,
    costingCharge: 50,
    totalAmount: 950,
    advanceAmount: 500,
    dueAmount: 450,
    changeAmount: 0,
    paymentStatus: "PARTIAL",
    notes: "Deliver before 6 PM",
    printedCount: 0,
    createdAt: past,
    updatedAt: past,
    ...overrides,
  };
}

function validShopSettingsPayload(uid, overrides = {}) {
  const past = new Date(Date.now() - 2000);
  return {
    userId: uid,
    shopName: "Bismillah Store",
    shopPhone: "01700000000",
    shopAddress: "Dhaka, Bangladesh",
    receiptFooter: "Thank you! Come again.",
    defaultPrinterName: "BM58E",
    defaultPrinterAddress: "00:11:22:33:44:55",
    createdAt: past,
    updatedAt: past,
    ...overrides,
  };
}

function validProductPayload(uid, overrides = {}) {
  const past = new Date(Date.now() - 2000);
  return {
    userId: uid,
    name: "Premium Rice 5kg",
    unitPrice: 380,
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

test("Unauthenticated user cannot read or write invoices, settings, or products", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/invoices`).get());
  await assertFails(
    unauthDb.collection(`users/${ALICE_UID}/invoices`).doc("inv_1").set(validInvoicePayload(ALICE_UID))
  );
  await assertFails(
    unauthDb.collection(`users/${ALICE_UID}/shop_settings`).doc("default").set(validShopSettingsPayload(ALICE_UID))
  );
  await assertFails(
    unauthDb.collection(`users/${ALICE_UID}/products`).doc("prod_1").set(validProductPayload(ALICE_UID))
  );
});

test("Authenticated owner can create, list, update print count, and edit invoice", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const invRef = aliceDb.collection(`users/${ALICE_UID}/invoices`).doc("inv_1");

  await assertSucceeds(invRef.set(validInvoicePayload(ALICE_UID)));
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/invoices`).get());

  // Increment print count partial update
  await assertSucceeds(
    invRef.update({
      printedCount: 1,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Full invoice payment update
  await assertSucceeds(
    invRef.update({
      advanceAmount: 950,
      dueAmount: 0,
      changeAmount: 0,
      paymentStatus: "PAID",
      updatedAt: new Date(Date.now() - 300),
    })
  );

  // Reject immutable invoiceNumber or createdAt mutation
  await assertFails(
    invRef.update({
      invoiceNumber: "INV-TAMPERED",
      updatedAt: new Date(Date.now() - 100),
    })
  );
  await assertFails(
    invRef.update({
      createdAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );
});

test("Rejects @DocumentId id injection, future timestamp, ghost fields, and invalid paymentStatus", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();

  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/invoices`).doc("inv_bad_id").set(
      validInvoicePayload(ALICE_UID, { id: "inv_bad_id" })
    )
  );

  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/invoices`).doc("inv_future").set(
      validInvoicePayload(ALICE_UID, { createdAt: new Date(Date.now() + 60000) })
    )
  );

  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/invoices`).doc("inv_ghost").set(
      validInvoicePayload(ALICE_UID, { isAdmin: true })
    )
  );

  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/invoices`).doc("inv_status").set(
      validInvoicePayload(ALICE_UID, { paymentStatus: "paid" })
    )
  );
});

test("Cross-user isolation blocks Bob from reading or modifying Alice data", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection(`users/${ALICE_UID}/invoices`).doc("inv_alice").set(validInvoicePayload(ALICE_UID));
    await db.collection(`users/${ALICE_UID}/shop_settings`).doc("default").set(validShopSettingsPayload(ALICE_UID));
    await db.collection(`users/${ALICE_UID}/products`).doc("prod_alice").set(validProductPayload(ALICE_UID));
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection(`users/${ALICE_UID}/invoices`).get());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/invoices`).doc("inv_alice").get());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/invoices`).doc("inv_alice").delete());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/shop_settings`).doc("default").get());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/products`).doc("prod_alice").get());
});

test("Authenticated owner can create and update shop_settings and products", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const settingsRef = aliceDb.collection(`users/${ALICE_UID}/shop_settings`).doc("default");
  const prodRef = aliceDb.collection(`users/${ALICE_UID}/products`).doc("prod_1");

  await assertSucceeds(settingsRef.set(validShopSettingsPayload(ALICE_UID)));
  await assertSucceeds(
    settingsRef.update({
      shopName: "Bismillah Super Shop",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertSucceeds(prodRef.set(validProductPayload(ALICE_UID)));
  await assertSucceeds(
    prodRef.update({
      unitPrice: 410,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(prodRef.delete());
});
