import { createHash } from "node:crypto";
import { readFile } from "node:fs/promises";
import { applicationDefault, initializeApp } from "firebase-admin/app";
import { getAuth } from "firebase-admin/auth";
import { FieldValue, getFirestore } from "firebase-admin/firestore";
import { validateManifestShape, type Manifest, type ManifestMember } from "./manifest-validator.js";

const DATABASE_ID = "ai-studio-android-livingop-0ca53950-c968-4a57-80b8-5fc7d5ea5f00";
const MAX_BATCH_OPERATIONS = 400;
type ValidatedMember = ManifestMember & { alreadyPresent: boolean };

function arg(name: string): string | undefined {
  const index = process.argv.indexOf(name);
  return index >= 0 ? process.argv[index + 1] : undefined;
}
function hasFlag(name: string): boolean {
  return process.argv.includes(name);
}
function fail(message: string): never {
  throw new Error(message);
}
function auditId(uid: string): string {
  return "backfill_member_" + createHash("sha256").update(uid).digest("hex").slice(0, 32);
}

async function main() {
  const manifestPath = arg("--manifest") ?? "scripts/members-mapping.json";
  const apply = hasFlag("--apply");
  const raw = await readFile(manifestPath, "utf8");
  const manifest: Manifest = validateManifestShape(JSON.parse(raw));
  if (!process.env.GOOGLE_APPLICATION_CREDENTIALS) {
    fail("GOOGLE_APPLICATION_CREDENTIALS wajib menunjuk service-account khusus migrasi.");
  }

  const app = initializeApp({
    credential: applicationDefault(),
    projectId: manifest.projectId
  }, "members-backfill");
  const db = getFirestore(app, DATABASE_ID);
  const wsRef = db.collection("workspaces").doc(manifest.workspaceId);
  const wsSnap = await wsRef.get();
  if (!wsSnap.exists) fail("Workspace tidak ditemukan di named database.");
  const workspace = wsSnap.data()!;
  if (workspace.ownerUid !== manifest.owner.uid) {
    fail("ownerUid workspace tidak sama dengan owner.uid manifest.");
  }
  const ownerUser = await getAuth(app).getUser(manifest.owner.uid);
  if (ownerUser.disabled) fail("Firebase Auth Owner sedang disabled.");
  if (typeof workspace.ownerEmail === "string" && ownerUser.email &&
      workspace.ownerEmail.toLowerCase() !== ownerUser.email.toLowerCase()) {
    fail("Email Firebase Auth Owner tidak cocok dengan workspace.ownerEmail.");
  }
  const workspaceMemberUids = Array.isArray(workspace.memberUids) ? workspace.memberUids : [];
  const validated: ValidatedMember[] = [];
  const mismatches: string[] = [];

  for (const member of manifest.members) {
    let authUser;
    try {
      authUser = await getAuth(app).getUser(member.uid);
    } catch {
      mismatches.push(member.uid + ": UID tidak ditemukan di Firebase Authentication.");
      continue;
    }
    if (authUser.disabled || (authUser.email ?? "").toLowerCase() !== member.expectedEmail.toLowerCase()) {
      mismatches.push(member.uid + ": akun Auth disabled atau expectedEmail tidak cocok.");
      continue;
    }
    if (!workspaceMemberUids.includes(member.uid)) {
      mismatches.push(member.uid + ": UID tidak tercantum di workspace.memberUids (invite/join belum terverifikasi).");
      continue;
    }
    const staffRef = wsRef.collection("staff").doc(member.staffId);
    const [staffSnap, existingMemberSnap] = await Promise.all([
      staffRef.get(),
      wsRef.collection("members").doc(member.uid).get()
    ]);
    if (!staffSnap.exists) {
      mismatches.push(member.uid + ": staff/" + member.staffId + " tidak ditemukan.");
      continue;
    }
    const staff = staffSnap.data()!;
    if (staff.ownerUid !== manifest.owner.uid) {
      mismatches.push(member.uid + ": ownerUid staff tidak cocok.");
      continue;
    }
    if (staff.workspaceId !== manifest.workspaceId) {
      mismatches.push(member.uid + ": workspaceId staff tidak cocok.");
      continue;
    }
    if (staff.assignedPropertyId !== member.assignedPropertyId) {
      mismatches.push(member.uid + ": assignedPropertyId manifest berbeda dari staff doc.");
      continue;
    }
    if (staff.active !== true) {
      mismatches.push(member.uid + ": staff doc tidak aktif.");
      continue;
    }
    const existing = existingMemberSnap.data();
    const alreadyPresent = !!existingMemberSnap.exists;
    if (alreadyPresent && (
      existing?.uid !== member.uid ||
      existing?.staffId !== member.staffId ||
      existing?.assignedPropertyId !== member.assignedPropertyId ||
      existing?.role !== member.role ||
      existing?.active !== true
    )) {
      mismatches.push(member.uid + ": members/" + member.uid + " sudah ada tetapi mapping berbeda; tidak akan ditimpa.");
      continue;
    }
    validated.push({ ...member, alreadyPresent });
  }

  const toCreate = validated.filter(member => !member.alreadyPresent);
  const report = {
    mode: apply ? "APPLY_REQUESTED" : "DRY_RUN",
    projectId: manifest.projectId,
    databaseId: DATABASE_ID,
    workspaceId: manifest.workspaceId,
    ownerUidVerified: true,
    manifestMembers: manifest.members.length,
    validatedMappings: validated.length,
    existingExactMappings: validated.length - toCreate.length,
    documentsToCreate: toCreate.length,
    mismatches,
    writesPlanned: toCreate.length * 2,
    maxBatchOperations: MAX_BATCH_OPERATIONS,
    status: mismatches.length === 0 ? "VALIDATION_PASSED" : "BLOCKED"
  };
  console.log(JSON.stringify(report, null, 2));

  if (mismatches.length) fail("Manifest validation gagal; tidak ada write yang dilakukan.");
  if (!apply) {
    console.log("Dry-run selesai. Firestore tidak diubah. Tambahkan --apply hanya setelah manifest direview.");
    return;
  }
  if (toCreate.length === 0) {
    console.log("Semua mapping sudah identik; tidak ada write yang diperlukan.");
    return;
  }

  for (let offset = 0; offset < toCreate.length; offset += Math.floor(MAX_BATCH_OPERATIONS / 2)) {
    const chunk = toCreate.slice(offset, offset + Math.floor(MAX_BATCH_OPERATIONS / 2));
    if (chunk.length * 2 > MAX_BATCH_OPERATIONS) fail("Internal error: batch exceeds Firestore operation limit.");
    await db.runTransaction(async tx => {
      const ownerSnap = await tx.get(wsRef);
      if (!ownerSnap.exists || ownerSnap.data()?.ownerUid !== manifest.owner.uid) {
        fail("Workspace owner berubah saat apply; chunk dibatalkan.");
      }
      const snapshots = await Promise.all(chunk.flatMap(member => [
        tx.get(wsRef.collection("staff").doc(member.staffId)),
        tx.get(wsRef.collection("members").doc(member.uid))
      ]));
      for (let index = 0; index < chunk.length; index++) {
        const member = chunk[index];
        const staffSnap = snapshots[index * 2];
        const memberSnap = snapshots[index * 2 + 1];
        const staff = staffSnap.data();
        if (!staffSnap.exists || memberSnap.exists ||
            staff?.ownerUid !== manifest.owner.uid ||
            staff?.workspaceId !== manifest.workspaceId ||
            staff?.assignedPropertyId !== member.assignedPropertyId ||
            staff?.active !== true) {
          fail("Mapping berubah atau members/" + member.uid + " muncul saat apply; chunk dibatalkan.");
        }
      }
      for (const member of chunk) {
        const memberRef = wsRef.collection("members").doc(member.uid);
        const logRef = wsRef.collection("audit_logs").doc(auditId(member.uid));
        tx.set(memberRef, {
          uid: member.uid, role: member.role, assignedPropertyId: member.assignedPropertyId,
          staffId: member.staffId, active: true, workspaceId: manifest.workspaceId,
          provisionedByUid: manifest.owner.uid, mappingSource: "manually-reviewed-manifest",
          updatedAt: FieldValue.serverTimestamp()
        }, { merge: true });
        tx.set(logRef, {
          workspaceId: manifest.workspaceId, ownerUid: manifest.owner.uid,
          memberUids: workspaceMemberUids, createdByUid: manifest.owner.uid,
          actorUid: manifest.owner.uid, actorRole: "OWNER", actionType: "MEMBERSHIP_BACKFILL",
          targetRef: "members/" + member.uid, propertyId: member.assignedPropertyId,
          summary: "Backfill membership mapping from manually reviewed manifest.",
          details: { uid: member.uid, staffId: member.staffId, assignedPropertyId: member.assignedPropertyId,
            role: member.role, source: "manually-reviewed-manifest" },
          offlineQueued: false, clientTimestampMillis: Date.now(),
          createdAt: FieldValue.serverTimestamp()
        }, { merge: true });
      }
    });
    console.log("Committed chunk " + (Math.floor(offset / (MAX_BATCH_OPERATIONS / 2)) + 1) +
      " (" + chunk.length + " members, " + (chunk.length * 2) + " writes).");
  }
  console.log("Apply selesai. Verifikasi ulang dokumen members dan audit_logs sebelum cutover.");
}

main().catch(error => {
  console.error("MEMBERS BACKFILL FAILED:", error instanceof Error ? error.message : error);
  process.exitCode = 1;
});
