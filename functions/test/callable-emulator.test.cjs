// Integration tests for the real v2 callable handlers against the named Firestore Emulator DB.
// These invoke the exported onCall handler .run() directly: Auth/App Check gateway enforcement
// is intentionally outside this suite and must be verified separately before rollout.
process.env.GCLOUD_PROJECT ||= "demo-aistudio-guest-house";
process.env.FIRESTORE_EMULATOR_HOST ||= "127.0.0.1:8085";

const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const { getApp } = require("firebase-admin/app");
const { getFirestore } = require("firebase-admin/firestore");
const handlers = require("../lib/index.js");

const DATABASE_ID = "ai-studio-android-livingop-0ca53950-c968-4a57-80b8-5fc7d5ea5f00";
const db = getFirestore(getApp(), DATABASE_ID);
const uid = "stage3-owner-emulator";
const workspaceId = "stage3-workspace";
const roomId = "pulosari_101";

function invoke(handler, data, authUid = uid) {
  assert.equal(typeof handler.run, "function", "Firebase v2 callable .run() handler must be exported");
  return handler.run({
    data,
    auth: { uid: authUid, token: { sub: authUid, firebase: { sign_in_provider: "custom" } } },
    app: { appId: "stage3-emulator-app" },
    rawRequest: {}
  });
}
function roomSeed(rate = 1000, propertyId = "pulosari") {
  return {
    workspaceId, ownerUid: uid, memberUids: [uid], propertyId, roomNumber: "101",
    roomType: "Standard", nightlyOrMonthlyRate: rate, transitOrWeeklyRate: 100,
    status: "SIAP_HUNI", currentGuestName: ""
  };
}
function payload(key, extra = {}) {
  return {
    workspaceId, roomId, propertyId: "pulosari", txType: "CHECK_IN",
    packageType: "HARIAN", durationCount: 1, guestName: "Guest A", guestPhone: "081234567890",
    depositAmount: 0, discountAmount: 0, paymentMethod: "TUNAI",
    idempotencyKey: key, ...extra
  };
}
async function resetWorkspace(room = roomSeed()) {
  const ws = db.collection("workspaces").doc(workspaceId);
  await db.recursiveDelete(ws);
  await ws.set({ ownerUid: uid, memberUids: [uid], ownerPin: "1234" });
  await ws.collection("rooms").doc(roomId).set(room);
  return ws;
}
async function count(query) {
  const snap = await query.get();
  return snap.size;
}

test("named DB is reachable and concurrent check-in admits at most one writer", async () => {
  const ws = await resetWorkspace();
  const results = await Promise.allSettled([
    invoke(handlers.recordRoomTransaction, payload("concurrent-key-001", { guestName: "Guest A" })),
    invoke(handlers.recordRoomTransaction, payload("concurrent-key-002", { guestName: "Guest B" }))
  ]);
  assert.equal(results.filter(x => x.status === "fulfilled").length, 1, JSON.stringify(results));
  assert.equal(results.filter(x => x.status === "rejected").length, 1, JSON.stringify(results));
  assert.equal(await count(ws.collection("transactions").where("status", "==", "POSTED")), 1);
  const room = (await ws.collection("rooms").doc(roomId).get()).data();
  assert.ok(["Guest A", "Guest B"].includes(room.currentGuestName));
});

test("scheduled overlapping reservation blocks check-in; adjacent interval is not overlap", async (t) => {
  // Freeze Date for the entire handler invocation: the reservation boundary and the
  // handler's requestedEnd calculation must use the exact same instant.
  const now = 1_800_000_000_000;
  t.mock.timers.enable({ apis: ["Date"], now });
  try {
  const ws = await resetWorkspace();
  await ws.collection("reservations").doc("overlap").set({
    roomId, status: "TERJADWAL", checkInDateMillis: now - 60_000,
    checkOutDateMillis: now + 86_400_000
  });
  await assert.rejects(
    invoke(handlers.recordRoomTransaction, payload("overlap-key-001")),
    e => e.code === "already-exists"
  );
  assert.equal(await count(ws.collection("transactions")), 0);

  await ws.collection("reservations").doc("overlap").delete();
  await ws.collection("reservations").doc("adjacent").set({
    roomId, status: "TERJADWAL", checkInDateMillis: now + 86_400_000,
    checkOutDateMillis: now + 2 * 86_400_000
  });
  const result = await invoke(handlers.recordRoomTransaction, payload("adjacent-key-001"));
  assert.equal(result.status, "POSTED");
  } finally {
    t.mock.timers.reset();
  }
});

test("idempotent replay returns stored result; same key with changed payload is rejected", async () => {
  const ws = await resetWorkspace();
  const first = await invoke(handlers.recordRoomTransaction, payload("replay-key-001"));
  const replay = await invoke(handlers.recordRoomTransaction, payload("replay-key-001"));
  assert.deepEqual(replay, first);
  await assert.rejects(
    invoke(handlers.recordRoomTransaction, payload("replay-key-001", { guestName: "Different Guest" })),
    e => e.code === "already-exists"
  );
  assert.equal(await count(ws.collection("transactions")), 1);
  assert.equal(await count(ws.collection("audit_logs")), 1);
  assert.equal(await count(ws.collection("idempotency")), 1);
});

test("PIN lockout triggers on fifth failure and blocks subsequent attempts", async () => {
  const ws = await resetWorkspace();
  const args = { workspaceId, actorKey: "owner", pin: "9999" };
  for (let i = 0; i < 5; i++) {
    await assert.rejects(invoke(handlers.verifyPin, args), e => e.code === "permission-denied");
  }
  await assert.rejects(invoke(handlers.verifyPin, args), e => e.code === "resource-exhausted");
  const rate = (await ws.collection("pinRateLimits").doc(uid).get()).data();
  assert.ok(rate.lockUntilMillis > Date.now());
  assert.equal(await count(ws.collection("audit_logs").where("actionType", "==", "PIN_FAILED")), 5);
});

test("financial parity: discount, DP, deposit, PB1 and QRIS MDR use ties-to-even", async () => {
  const ws = await resetWorkspace(roomSeed(1000));
  await ws.collection("reservations").doc("dp-reservation").set({
    roomId, status: "TERJADWAL", downPaymentAmount: 200
  });
  const result = await invoke(handlers.recordRoomTransaction, payload("finance-key-001", {
    reservationId: "dp-reservation", discountAmount: 100, depositAmount: 50,
    paymentMethod: "QRIS"
  }));
  const tx = (await ws.collection("transactions").doc(result.transactionId).get()).data();
  // 1000 base - 100 discount - 200 DP = 700; PB1=70; totalPaid=700+50=750; MDR=5.
  assert.equal(tx.baseAmount, 1000);
  assert.equal(tx.discountAmount, 100);
  assert.equal(tx.pb1TaxAmount, 70);
  assert.equal(tx.depositAmount, 50);
  assert.equal(tx.totalPaid, 750);
  assert.equal(tx.qrisMdrAmount, 5);

  await resetWorkspace(roomSeed(105));
  const tie = await invoke(handlers.recordRoomTransaction, payload("finance-key-002", {
    depositAmount: 395, paymentMethod: "QRIS"
  }));
  const tieTx = (await db.collection("workspaces").doc(workspaceId)
    .collection("transactions").doc(tie.transactionId).get()).data();
  // PB1: 10.5 -> 10 (even); MDR: 3.5 -> 4 (even).
  assert.equal(tieTx.pb1TaxAmount, 10);
  assert.equal(tieTx.totalPaid, 500);
  assert.equal(tieTx.qrisMdrAmount, 4);

  await resetWorkspace(roomSeed(105, "ijen"));
  const ijen = await invoke(handlers.recordRoomTransaction, payload("finance-key-003", {
    propertyId: "ijen", depositAmount: 0, paymentMethod: "TUNAI"
  }));
  const ijenTx = (await db.collection("workspaces").doc(workspaceId)
    .collection("transactions").doc(ijen.transactionId).get()).data();
  assert.equal(ijenTx.pb1TaxAmount, 0);
  assert.equal(ijenTx.qrisMdrAmount, 0);
});


test("HTTPS Callable rejects requests without Firebase Auth", async () => {
  const url = "http://127.0.0.1:5001/demo-aistudio-guest-house/asia-southeast1/recordRoomTransaction";
  const response = await fetch(url, {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ data: payload("http-no-auth-001") })
  });
  const body = await response.json();
  assert.equal(response.status, 401, JSON.stringify(body));
  assert.equal(body.error?.status, "UNAUTHENTICATED", JSON.stringify(body));
});

test("Callable endpoints retain App Check enforcement in deployed endpoint configuration", () => {
  // The Functions Emulator does not provide a trustworthy production App Check
  // attestation boundary. Assert the deployed v2 endpoint metadata instead;
  // this is deliberately not represented as an emulator transport verification.
  const source = fs.readFileSync(path.join(__dirname, "../src/index.ts"), "utf8");
  const enforced = source.match(/onCall\\(\\{\\s*region:\\s*REGION,\\s*enforceAppCheck:\\s*true\\s*\\}/g) ?? [];
  assert.equal(enforced.length, 3,
    "verifyPin, voidTransaction and recordRoomTransaction must all set enforceAppCheck=true");
});
