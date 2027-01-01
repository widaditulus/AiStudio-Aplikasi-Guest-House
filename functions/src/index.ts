import { createHash, randomBytes, scryptSync, timingSafeEqual } from "node:crypto";
import { initializeApp } from "firebase-admin/app";
import { getFirestore, FieldValue, type DocumentReference } from "firebase-admin/firestore";
import { HttpsError, onCall } from "firebase-functions/v2/https";

const app = initializeApp();
const DATABASE_ID = "ai-studio-android-livingop-0ca53950-c968-4a57-80b8-5fc7d5ea5f00";
const db = getFirestore(app, DATABASE_ID);
const REGION = "asia-southeast1";
const PIN_WINDOW_MS = 15 * 60 * 1000;
const MAX_PIN_FAILURES = 5;

type Data = Record<string, unknown>;
const str = (v: unknown, name: string, max = 160): string => {
  if (typeof v !== "string" || !v.trim() || v.length > max) {
    throw new HttpsError("invalid-argument", `Field ${name} tidak valid.`);
  }
  return v.trim();
};
const int = (v: unknown, name: string, min = 0): number => {
  if (typeof v !== "number" || !Number.isSafeInteger(v) || v < min) {
    throw new HttpsError("invalid-argument", `Field ${name} tidak valid.`);
  }
  return v;
};
const payloadHash = (value: unknown) =>
  createHash("sha256").update(JSON.stringify(sortObject(value))).digest("hex");
function sortObject(value: unknown): unknown {
  if (Array.isArray(value)) return value.map(sortObject);
  if (value && typeof value === "object") {
    return Object.fromEntries(Object.entries(value as Data).sort(([a], [b]) => a.localeCompare(b))
      .map(([k, v]) => [k, sortObject(v)]));
  }
  return value;
}
function pinHash(pin: string, salt: Buffer): Buffer {
  return scryptSync(pin, salt, 64);
}
// Kotlin kotlin.math.round uses ties-to-even; keep PB1/MDR rounding semantics identical.
function roundToEven(value: number): number {
  const lower = Math.floor(value);
  const fraction = value - lower;
  const tolerance = Number.EPSILON * Math.max(1, Math.abs(value)) * 2;
  if (Math.abs(fraction - 0.5) <= tolerance) return lower % 2 === 0 ? lower : lower + 1;
  return Math.round(value);
}
function requireAuth(request: { auth?: { uid: string } | null }): string {
  if (!request.auth?.uid) throw new HttpsError("unauthenticated", "Login Google diperlukan.");
  return request.auth.uid;
}
function membershipData(data: Data | undefined, uid: string) {
  if (!data || data.active !== true || data.uid !== uid) {
    throw new HttpsError("permission-denied", "Keanggotaan workspace tidak valid atau nonaktif.");
  }
  const role = str(data.role, "member.role", 20).toUpperCase();
  const assignedPropertyId = typeof data.assignedPropertyId === "string" ? data.assignedPropertyId : null;
  if (!assignedPropertyId || !["pulosari", "studio", "ijen"].includes(assignedPropertyId)) {
    throw new HttpsError("permission-denied", "assignedPropertyId member belum valid.");
  }
  return { role, assignedPropertyId, staffId: typeof data.staffId === "string" ? data.staffId : null };
}
async function requireMember(workspaceId: string, uid: string, propertyId?: string) {
  const wsRef = db.collection("workspaces").doc(workspaceId);
  const [wsSnap, memberSnap] = await Promise.all([
    wsRef.get(), wsRef.collection("members").doc(uid).get()
  ]);
  if (!wsSnap.exists) throw new HttpsError("not-found", "Workspace tidak ditemukan.");
  const ws = wsSnap.data()!;
  if (ws.ownerUid === uid) return { wsRef, ws, role: "OWNER", assignedPropertyId: null as string | null, staffId: null as string | null };
  const member = membershipData(memberSnap.data(), uid);
  if (member.role !== "STAFF" && member.role !== "MANAGER") {
    throw new HttpsError("permission-denied", "Role tidak diizinkan.");
  }
  if (propertyId && member.assignedPropertyId !== propertyId) {
    throw new HttpsError("permission-denied", "Akses properti tidak diizinkan.");
  }
  return { wsRef, ws, ...member };
}
function auditRef(wsRef: DocumentReference, id: string) {
  return wsRef.collection("audit_logs").doc(id);
}
function makeAudit(workspaceId: string, workspace: Data, uid: string, role: string,
  action: string, target: string, details: Data) {
  return {
    workspaceId, ownerUid: workspace.ownerUid,
    memberUids: Array.isArray(workspace.memberUids) ? workspace.memberUids : [uid],
    createdByUid: uid, actorId: uid, actorUid: uid, actorName: uid, actorRole: role,
    propertyId: typeof details.propertyId === "string" ? details.propertyId : "all",
    actionType: action, targetRef: target, summary: action, details,
    offlineQueued: false, clientTimestampMillis: Date.now(),
    createdAt: FieldValue.serverTimestamp()
  };
}
function checkPin(pin: string, credential: Data): boolean {
  const salt = Buffer.from(str(credential.salt, "salt", 256), "base64");
  const expected = Buffer.from(str(credential.hash, "hash", 256), "base64");
  const actual = pinHash(pin, salt);
  return expected.length === actual.length && timingSafeEqual(expected, actual);
}
function credentialForLegacyPin(pin: string) {
  const salt = randomBytes(16);
  return { algorithm: "scrypt", salt: salt.toString("base64"),
    hash: pinHash(pin, salt).toString("base64"), migratedAt: FieldValue.serverTimestamp() };
}

/**
 * Data contract:
 * members/{uid}: { uid, role: "STAFF"|"MANAGER", assignedPropertyId, active }
 * pinCredentials/{actorKey}: { algorithm:"scrypt", salt, hash, failedCount, windowStartedAt, lockUntil, lockLevel }
 * Legacy plaintext is read only by Admin SDK for one-time migration on successful login.
 */
export const verifyPin = onCall({ region: REGION, enforceAppCheck: true }, async (request) => {
  const uid = requireAuth(request);
  const workspaceId = str(request.data.workspaceId, "workspaceId", 128);
  const pin = str(request.data.pin, "pin", 6);
  if (!/^\d{4,6}$/.test(pin)) throw new HttpsError("invalid-argument", "PIN harus 4–6 digit.");
  const actorKey = str(request.data.actorKey, "actorKey", 128);
  const { wsRef, ws, role, assignedPropertyId, staffId } = await requireMember(workspaceId, uid);
  if (role !== "OWNER" && actorKey !== uid) {
    throw new HttpsError("permission-denied", "actorKey harus sama dengan UID yang login.");
  }
  if (role === "OWNER" && actorKey !== "owner") {
    throw new HttpsError("permission-denied", "actorKey Owner tidak valid.");
  }
  const credentialRef = wsRef.collection("pinCredentials").doc(actorKey);
  const rateRef = wsRef.collection("pinRateLimits").doc(uid);
  const audit = auditRef(wsRef, `pin_${uid}_${Date.now()}_${randomBytes(4).toString("hex")}`);
  const result = await db.runTransaction(async (tx) => {
    const [credentialSnap, rateSnap] = await Promise.all([tx.get(credentialRef), tx.get(rateRef)]);
    const now = Date.now();
    const rate = rateSnap.data() ?? {};
    const lockUntil = typeof rate.lockUntilMillis === "number" ? rate.lockUntilMillis : 0;
    if (lockUntil > now) throw new HttpsError("resource-exhausted", "PIN terkunci sementara.");
    let valid = false;
    let legacyPin: string | undefined;
    const credential = credentialSnap.data();
    if (credential) {
      valid = checkPin(pin, credential);
    } else {
      legacyPin = role === "OWNER" ? String(ws.ownerPin ?? "") : "";
      if (role !== "OWNER") {
        const staffSnap = await tx.get(wsRef.collection("staff").doc(staffId ?? actorKey));
        legacyPin = String(staffSnap.data()?.pinCode ?? "");
      }
      valid = legacyPin.length > 0 && legacyPin === pin;
    }
    if (!valid) {
      const windowStart = typeof rate.windowStartedAtMillis === "number" ? rate.windowStartedAtMillis : 0;
      const failures = windowStart > now - PIN_WINDOW_MS ? Number(rate.failedCount ?? 0) + 1 : 1;
      const level = Number(rate.lockLevel ?? 0);
      const locked = failures >= MAX_PIN_FAILURES;
      const nextLevel = locked ? Math.min(level + 1, 6) : level;
      const duration = locked ? Math.min(PIN_WINDOW_MS * (2 ** level), 24 * 60 * 60 * 1000) : 0;
      tx.set(rateRef, {
        failedCount: locked ? 0 : failures,
        windowStartedAtMillis: locked ? now : (failures === 1 ? now : windowStart),
        lockLevel: nextLevel,
        lockUntilMillis: locked ? now + duration : 0,
        updatedAt: FieldValue.serverTimestamp()
      }, { merge: true });
      tx.set(audit, makeAudit(workspaceId, ws, uid, role, "PIN_FAILED", actorKey, { failures, locked, durationMs: duration }));
      return { valid: false };
    }
    if (!credential) {
      tx.set(credentialRef, {
        ...credentialForLegacyPin(pin), actorKey, migratedFromLegacy: true
      });
    }
    tx.set(rateRef, { failedCount: 0, windowStartedAtMillis: 0, lockUntilMillis: 0,
      lockLevel: 0, lastSuccessAt: FieldValue.serverTimestamp() }, { merge: true });
    tx.set(audit, makeAudit(workspaceId, ws, uid, role, "PIN_VERIFIED", actorKey, {}));
    return { valid: true };
  });
  if (!result.valid) throw new HttpsError("permission-denied", "PIN tidak cocok.");
  return { ok: true, role, assignedPropertyId };
});

export const voidTransaction = onCall({ region: REGION, enforceAppCheck: true }, async (request) => {
  const uid = requireAuth(request);
  const workspaceId = str(request.data.workspaceId, "workspaceId", 128);
  const transactionId = str(request.data.transactionId, "transactionId", 128);
  const reason = str(request.data.reason, "reason", 200);
  const idempotencyKey = str(request.data.idempotencyKey, "idempotencyKey", 128);
  const payload = { workspaceId, transactionId, reason };
  const hash = payloadHash(payload);
  const { wsRef, ws, role } = await requireMember(workspaceId, uid);
  if (role !== "OWNER") throw new HttpsError("permission-denied", "VOID hanya dapat dilakukan Owner.");
  const idemRef = wsRef.collection("idempotency").doc(idempotencyKey);
  const txRef = wsRef.collection("transactions").doc(transactionId);
  const reversalRef = wsRef.collection("reversals").doc(`void_${transactionId}`);
  const logRef = auditRef(wsRef, `void_${idempotencyKey}`);
  return db.runTransaction(async (tx) => {
    const [idemSnap, originalSnap] = await Promise.all([tx.get(idemRef), tx.get(txRef)]);
    if (idemSnap.exists) {
      if (idemSnap.data()?.payloadHash !== hash) throw new HttpsError("already-exists", "Idempotency key dipakai payload berbeda.");
      return idemSnap.data()?.result;
    }
    if (!originalSnap.exists) throw new HttpsError("not-found", "Transaksi tidak ditemukan.");
    const original = originalSnap.data()!;
    if (original.status === "VOIDED" || original.voided === true) {
      throw new HttpsError("failed-precondition", "Transaksi sudah VOID.");
    }
    const result = { transactionId, reversalId: reversalRef.id, status: "VOIDED" };
    tx.update(txRef, { status: "VOIDED", voided: true, voidReason: reason,
      voidedByUid: uid, updatedAt: FieldValue.serverTimestamp() });
    tx.create(reversalRef, {
      workspaceId, originalTransactionId: transactionId, receiptNumber: original.receiptNumber ?? "",
      propertyId: original.propertyId ?? "", roomId: original.roomId ?? "",
      amount: Number(original.totalPaid ?? 0), reason, createdByUid: uid,
      createdAt: FieldValue.serverTimestamp()
    });
    tx.create(logRef, makeAudit(workspaceId, ws, uid, role, "TRANSACTION_VOIDED", transactionId, { reason, reversalId: reversalRef.id, propertyId: original.propertyId }));
    tx.create(idemRef, { payloadHash: hash, result, operation: "voidTransaction",
      createdByUid: uid, createdAt: FieldValue.serverTimestamp() });
    return result;
  });
});

export const recordRoomTransaction = onCall({ region: REGION, enforceAppCheck: true }, async (request) => {
  const uid = requireAuth(request);
  const d = request.data as Data;
  const workspaceId = str(d.workspaceId, "workspaceId", 128);
  const roomId = str(d.roomId, "roomId", 128);
  const propertyId = str(d.propertyId, "propertyId", 32);
  const idempotencyKey = str(d.idempotencyKey, "idempotencyKey", 128);
  if (!/^[A-Za-z0-9_-]{8,128}$/.test(idempotencyKey)) {
    throw new HttpsError("invalid-argument", "idempotencyKey harus 8–128 karakter aman.");
  }
  const txType = str(d.txType, "txType", 32);
  const packageType = str(d.packageType, "packageType", 32);
  const guestName = str(d.guestName, "guestName", 100);
  const guestPhone = typeof d.guestPhone === "string" ? d.guestPhone.slice(0, 30) : "";
  const durationCount = int(d.durationCount, "durationCount", 1);
  const depositAmount = int(d.depositAmount, "depositAmount");
  const discountAmount = int(d.discountAmount, "discountAmount");
  const paymentMethod = str(d.paymentMethod, "paymentMethod", 20);
  const reservationId = typeof d.reservationId === "string" && d.reservationId ? d.reservationId : null;
  if (!["pulosari", "studio", "ijen"].includes(propertyId)) throw new HttpsError("invalid-argument", "Properti tidak dikenal.");
  const payload = { ...d, workspaceId, roomId, propertyId, idempotencyKey: undefined };
  const hash = payloadHash(payload);
  const { wsRef, ws, role, assignedPropertyId } = await requireMember(workspaceId, uid, propertyId);
  if (role !== "OWNER" && assignedPropertyId !== propertyId) throw new HttpsError("permission-denied", "Properti tidak sesuai penugasan.");
  const roomRef = wsRef.collection("rooms").doc(roomId);
  const reservationRef = reservationId ? wsRef.collection("reservations").doc(reservationId) : null;
  const idemRef = wsRef.collection("idempotency").doc(idempotencyKey);
  const txRef = wsRef.collection("transactions").doc(`tx_${idempotencyKey}`);
  const logRef = auditRef(wsRef, `record_${idempotencyKey}`);
  return db.runTransaction(async (tx) => {
    const [idemSnap, roomSnap, reservationSnap] = await Promise.all([
      tx.get(idemRef), tx.get(roomRef), reservationRef ? tx.get(reservationRef) : Promise.resolve(null)
    ]);
    if (idemSnap.exists) {
      if (idemSnap.data()?.payloadHash !== hash) throw new HttpsError("already-exists", "Idempotency key dipakai payload berbeda.");
      return idemSnap.data()?.result;
    }
    if (!roomSnap.exists) throw new HttpsError("not-found", "Kamar tidak ditemukan.");
    const room = roomSnap.data()!;
    if (room.propertyId !== propertyId) throw new HttpsError("permission-denied", "Properti kamar tidak cocok.");
    const status = String(room.status ?? "").toUpperCase();
    if (status === "UNKNOWN" || status === "MAINTENANCE") throw new HttpsError("failed-precondition", "Kamar UNKNOWN/MAINTENANCE tidak dapat check-in.");
    if (!["CHECK_IN", "KOS_PAYMENT", "EXTEND"].includes(txType)) throw new HttpsError("invalid-argument", "Jenis transaksi tidak didukung.");
    if (!["HARIAN", "TRANSIT_6H", "BULANAN", "MINGGUAN"].includes(packageType)) throw new HttpsError("invalid-argument", "Paket tidak dikenal.");
    const now = Date.now();
    let reservation: Data | null = reservationSnap?.exists ? reservationSnap.data()! : null;
    if (reservationRef && (!reservation || reservation.roomId !== roomId || reservation.status !== "TERJADWAL")) {
      throw new HttpsError("failed-precondition", "Reservasi tidak valid untuk check-in.");
    }
    const unitRate = ["HARIAN", "BULANAN"].includes(packageType)
      ? int(room.nightlyOrMonthlyRate, "nightlyOrMonthlyRate")
      : int(room.transitOrWeeklyRate, "transitOrWeeklyRate");
    const baseAmount = unitRate * durationCount;
    const safeDiscount = Math.min(discountAmount, baseAmount);
    const roomSubtotal = Math.max(baseAmount - safeDiscount, 0);
    const dpAlreadyPaid = (txType === "CHECK_IN" || txType === "KOS_PAYMENT") && reservation
      ? Math.min(int(reservation.downPaymentAmount ?? 0, "downPaymentAmount"), roomSubtotal) : 0;
    const payableRoomCharge = Math.max(roomSubtotal - dpAlreadyPaid, 0);
    const pb1Percent = propertyId === "ijen" ? 0 : 0.10;
    const pb1TaxAmount = pb1Percent > 0 ? roundToEven(payableRoomCharge * pb1Percent) : 0;
    const totalPaid = payableRoomCharge + depositAmount;
    const qrisMdrAmount = paymentMethod === "QRIS" ? roundToEven(totalPaid * 0.007) : 0;
    const durationMs = packageType === "HARIAN" ? durationCount * 86400000
      : packageType === "TRANSIT_6H" ? durationCount * 21600000
      : packageType === "BULANAN" ? durationCount * 2592000000 : durationCount * 604800000;
    const checkInMillis = txType === "EXTEND" && Number(room.checkInAtMillis ?? 0) > 0
      ? Number(room.checkInAtMillis) : now;
    const roomDepositAmount = txType === "EXTEND" && depositAmount === 0
      ? Number(room.depositAmount ?? 0) : depositAmount;
    const dueAtMillis = (txType === "EXTEND" && Number(room.dueAtMillis ?? 0) > now
      ? Number(room.dueAtMillis) : now) + durationMs;
    const newStatus = propertyId === "ijen" ? "LUNAS" : packageType === "TRANSIT_6H" ? "TERISI_TRANSIT" : "TERISI_HARIAN";
    const txData = {
      workspaceId, ownerUid: ws.ownerUid, memberUids: ws.memberUids ?? [uid],
      createdByUid: uid, propertyId, roomId, roomNumber: room.roomNumber ?? "",
      roomType: room.roomType ?? "", txType, packageType, guestName, guestPhone,
      depositAmount, baseAmount, discountAmount: safeDiscount,
      discountAuthorizedBy: typeof d.discountAuthorizedBy === "string" ? d.discountAuthorizedBy.slice(0, 80) : "", pb1TaxAmount,
      qrisMdrAmount, totalPaid, paymentMethod, staffId: uid, staffName: "",
      status: "POSTED", voided: false, checkInAtMillis: checkInMillis, dueAtMillis,
      clientCreatedAtMillis: now, createdAt: FieldValue.serverTimestamp(),
      updatedAt: FieldValue.serverTimestamp()
    };
    // Query all scheduled reservations for this room inside the transaction.
    const reservationsQuery = wsRef.collection("reservations")
      .where("roomId", "==", roomId).where("status", "==", "TERJADWAL");
    const reservations = await tx.get(reservationsQuery);
    const activeTransactions = await tx.get(wsRef.collection("transactions")
      .where("roomId", "==", roomId).where("status", "==", "POSTED"));
    if (txType !== "EXTEND" && (String(room.currentGuestName ?? "").trim() ||
        activeTransactions.docs.some((doc) => doc.data().voided !== true && doc.data().status !== "VOIDED"))) {
      throw new HttpsError("failed-precondition", "Kamar sedang ditempati.");
    }
    if (txType !== "EXTEND") {
      const requestedEnd = now + durationMs;
      for (const doc of reservations.docs) {
        if (reservationId && doc.id === reservationId) continue;
        const r = doc.data();
        if (now < Number(r.checkOutDateMillis ?? 0) && requestedEnd > Number(r.checkInDateMillis ?? 0)) {
          throw new HttpsError("already-exists", "Jadwal kamar bertabrakan dengan reservasi lain.");
        }
      }
    }
    const result = { transactionId: txRef.id, status: "POSTED", totalPaid, dueAtMillis };
    tx.create(txRef, txData);
    tx.update(roomRef, {
      status: newStatus, currentGuestName: guestName, currentGuestPhone: guestPhone,
      currentPackageType: packageType, checkInAtMillis: checkInMillis, dueAtMillis,
      depositAmount: roomDepositAmount, activeTransactionId: txRef.id, updatedAt: FieldValue.serverTimestamp()
    });
    if (reservationRef && reservation) tx.update(reservationRef, {
      status: "CHECKED_IN", checkInTransactionId: txRef.id, updatedAt: FieldValue.serverTimestamp()
    });
    tx.create(logRef, makeAudit(workspaceId, ws, uid, role, txType, roomId, { transactionId: txRef.id, totalPaid, propertyId }));
    tx.create(idemRef, { payloadHash: hash, result, operation: "recordRoomTransaction",
      createdByUid: uid, createdAt: FieldValue.serverTimestamp() });
    return result;
  });
});
