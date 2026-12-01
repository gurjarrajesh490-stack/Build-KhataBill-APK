const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_transport_01";
const BOB_UID = "bob_other_02";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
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

function nowPast(offsetMs = 2000) {
  return new Date(Date.now() - offsetMs);
}

test("Unauthenticated users are blocked from all KhataBill collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("invoices").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("inventory").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("parties").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("stock_movements").get());
});

test("BusinessProfile: owner create, partial update, cross-user denial, and shadow field rejection", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = nowPast(10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      companyName: "SHREE BALAJI TRANSPORT COMPANY",
      address: "Near The Raghuvanshi School, Amai Road, Saimala-Amai, Kotputli",
      city: "Kotputli",
      state: "Rajasthan",
      email: "surendragurjar040@gmail.com",
      gstin: "08CEIPG4831F1ZM",
      mobile: "9772123800",
      bankName: "ICICI BANK, KOTPUTLI",
      accountNo: "065205500614",
      ifscCode: "ICIC0000652",
      panNo: "CEIPG4831F",
      declaration: "We declare that this invoice shows the actual price of the goods described and that all particulars are true and correct.",
      signatoryName: "Authorised Signatory",
      invoicePrefix: "",
      nextInvoiceNumber: 1535,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Partial invoice counter increment succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      nextInvoiceNumber: 1536,
      updatedAt: nowPast(1000),
    })
  );

  // Reject ghost field injection
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: nowPast(1000),
    })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: nowPast(500),
      updatedAt: nowPast(500),
    })
  );

  // Cross-user PII read/write denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      companyName: "Hijacked",
      updatedAt: nowPast(1000),
    })
  );
});

test("InventoryItem: owner CRUD, stock update, future timestamp & cross-user denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = nowPast(10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("inventory").doc("item_grit_20mm").set({
      userId: ALICE_UID,
      name: "20mm Grit",
      hsnSac: "251710",
      unit: "TON",
      currentStock: 120.5,
      minStockAlert: 25.0,
      saleRate: 730.0,
      purchaseRate: 620.0,
      gstRate: 5.0,
      category: "Aggregates",
      description: "Crushed stone aggregate",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Stock update action succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("inventory").doc("item_grit_20mm").update({
      currentStock: 76.505,
      updatedAt: nowPast(1000),
    })
  );

  // Owner list query succeeds
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("inventory").get());

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("inventory").doc("item_future").set({
      userId: ALICE_UID,
      name: "Future Item",
      unit: "TON",
      currentStock: 10,
      saleRate: 500,
      gstRate: 5,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Reject @DocumentId 'id' inside body
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("inventory").doc("item_bad_id").set({
      id: "item_bad_id",
      userId: ALICE_UID,
      name: "Bad ID Item",
      unit: "TON",
      currentStock: 10,
      saleRate: 500,
      gstRate: 5,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Cross-user list/read denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("inventory").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("inventory").doc("item_grit_20mm").get());
});

test("Invoice: full GST Tax Invoice create, payment status update, list, and delete", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = nowPast(10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("invoices").doc("inv_1534").set({
      userId: ALICE_UID,
      invoiceNumber: "1534",
      invoiceDate: "01/10/2026",
      billType: "SALE",
      paymentStatus: "UNPAID",
      paymentMode: "Credit",
      source: "MANUAL",
      ewayBillNumber: "",
      deliveryNote: "",
      vehicleNumber: "RJ32GD0192",
      buyerName: "Rajeev Prakash Singh",
      buyerAddress: "00, HISAMPUR, LINE BAZAR JAUNPUR",
      buyerCityPin: "JAUNPUR, UTTAR PRADESH - 222002",
      buyerGstin: "09CKOPS7953J1Z3",
      buyerState: "UTTAR PRADESH",
      buyerMobile: "9198326800",
      consigneeName: "Technocraft Ventures Limited, Kotputli",
      consigneeAddress: "Kotputli",
      consigneeState: "Rajasthan",
      buyerOrderNo: "",
      buyerOrderDate: "",
      dispatchDocNo: "",
      deliveryNoteDate: "",
      dispatchedThrough: "",
      destination: "",
      termsOfDelivery: "",
      taxType: "IGST",
      items: [
        {
          inventoryItemId: "item_grit_20mm",
          description: "20mm Grit",
          hsnSac: "251710",
          quantity: 43.995,
          rate: 730.0,
          unit: "TON",
          gstRate: 5.0,
          taxableAmount: 32116.35,
          taxAmount: 1605.82,
          lineTotal: 33722.17,
        },
      ],
      totalQty: 43.995,
      taxableValue: 32116.35,
      igstAmount: 1605.82,
      cgstAmount: 0.0,
      sgstAmount: 0.0,
      totalTax: 1605.82,
      roundOff: -0.17,
      grandTotal: 33722.0,
      amountInWords: "Indian Rupees Thirty Three Thousand Seven Hundred Twenty Two Only",
      stockUpdated: true,
      notes: "",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Payment status update action succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("invoices").doc("inv_1534").update({
      paymentStatus: "PAID",
      paymentMode: "NEFT",
      updatedAt: nowPast(1000),
    })
  );

  // Owner list succeeds
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("invoices").get());

  // Invalid billType rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("invoices").doc("inv_1534").update({
      billType: "INVALID_TYPE",
      updatedAt: nowPast(500),
    })
  );

  // Cross-user read/delete rejected
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("invoices").doc("inv_1534").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("invoices").doc("inv_1534").delete());

  // Owner delete succeeds
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("invoices").doc("inv_1534").delete());
});

test("Party and StockMovement: owner create/list succeed; stock movements are immutable; cross-user blocked", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = nowPast(10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("parties").doc("party_1").set({
      userId: ALICE_UID,
      name: "Rajeev Prakash Singh",
      partyType: "BUYER",
      address: "00, HISAMPUR, LINE BAZAR JAUNPUR",
      cityPin: "JAUNPUR, UTTAR PRADESH - 222002",
      state: "Uttar Pradesh",
      gstin: "09CKOPS7953J1Z3",
      mobile: "9198326800",
      consigneeName: "Technocraft Ventures Limited, Kotputli",
      consigneeAddress: "Kotputli",
      consigneeState: "Rajasthan",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("stock_movements").doc("mov_1").set({
      userId: ALICE_UID,
      itemId: "item_grit_20mm",
      itemName: "20mm Grit",
      hsnSac: "251710",
      unit: "TON",
      movementType: "SALE_OUT",
      quantityDelta: -43.995,
      balanceAfter: 76.505,
      referenceInvoiceId: "inv_1534",
      referenceInvoiceNo: "1534",
      partyName: "Rajeev Prakash Singh",
      note: "Auto-deducted for Sale Invoice #1534",
      createdAt: created,
    })
  );

  // Stock movement update must fail (immutable audit log)
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("stock_movements").doc("mov_1").update({
      quantityDelta: 0,
    })
  );

  // Owner list succeeds
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("parties").get());
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("stock_movements").get());

  // Cross-user blocked
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("parties").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("stock_movements").get());
});
