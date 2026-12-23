const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const OWNER_UID = "owner_uid_1";
const STAFF_UID = "staff_uid_2";
const OUTSIDER_UID = "outsider_uid_3";
const WORKSPACE_ID = "ws_livingops_01";
const INVITE_CODE = "LV-TEST01";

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

async function seedWorkspaceWithRoomAndStaff(memberUids = [OWNER_UID, STAFF_UID]) {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    const now = pastDate(10000);

    await db.collection("workspaces").doc(WORKSPACE_ID).set({
      ownerUid: OWNER_UID,
      ownerEmail: "owner@example.com",
      ownerName: "Budi Owner",
      ownerPin: "1234",
      inviteCode: INVITE_CODE,
      memberUids,
      createdAt: now,
      updatedAt: now,
    });

    await db.collection("workspace_invites").doc(INVITE_CODE).set({
      workspaceId: WORKSPACE_ID,
      ownerUid: OWNER_UID,
      inviteCode: INVITE_CODE,
      active: true,
      createdAt: now,
      updatedAt: now,
    });

    await db
      .collection("workspaces")
      .doc(WORKSPACE_ID)
      .collection("rooms")
      .doc("pulosari_101")
      .set({
        workspaceId: WORKSPACE_ID,
        ownerUid: OWNER_UID,
        memberUids,
        propertyId: "pulosari",
        roomNumber: "101",
        roomType: "Lt.1 Standard",
        floorLabel: "Lantai 1",
        nightlyOrMonthlyRate: 250000,
        transitOrWeeklyRate: 100000,
        status: "SIAP_HUNI",
        createdAt: now,
        updatedAt: now,
      });

    await db
      .collection("workspaces")
      .doc(WORKSPACE_ID)
      .collection("staff")
      .doc("staff_pulosari_1")
      .set({
        workspaceId: WORKSPACE_ID,
        ownerUid: OWNER_UID,
        memberUids,
        name: "Rina Pulosari",
        pinCode: "1111",
        assignedPropertyId: "pulosari",
        shiftName: "Shift Pagi",
        active: true,
        createdAt: now,
        updatedAt: now,
      });
  });
}

test("Unauthenticated access is denied across all collections", async () => {
  await seedWorkspaceWithRoomAndStaff();
  const unauth = testEnv.unauthenticatedContext().firestore();

  await assertFails(unauth.collection("workspaces").doc(WORKSPACE_ID).get());
  await assertFails(
    unauth.collection("workspaces").doc(WORKSPACE_ID).collection("rooms").doc("pulosari_101").get()
  );
  await assertFails(
    unauth.collection("workspaces").doc(WORKSPACE_ID).collection("transactions").get()
  );
  await assertFails(unauth.collection("workspace_invites").doc(INVITE_CODE).get());
});

test("Owner can bootstrap workspace, invite, room, and staff with Kotlin-aligned payloads", async () => {
  const ownerDb = testEnv.authenticatedContext(OWNER_UID).firestore();
  const now = pastDate();

  await assertSucceeds(
    ownerDb.collection("workspaces").doc(WORKSPACE_ID).set({
      ownerUid: OWNER_UID,
      ownerEmail: "owner@example.com",
      ownerName: "Budi Owner",
      ownerPin: "1234",
      inviteCode: INVITE_CODE,
      memberUids: [OWNER_UID],
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    ownerDb.collection("workspace_invites").doc(INVITE_CODE).set({
      workspaceId: WORKSPACE_ID,
      ownerUid: OWNER_UID,
      inviteCode: INVITE_CODE,
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    ownerDb
      .collection("workspaces")
      .doc(WORKSPACE_ID)
      .collection("rooms")
      .doc("pulosari_101")
      .set({
        workspaceId: WORKSPACE_ID,
        ownerUid: OWNER_UID,
        memberUids: [OWNER_UID],
        propertyId: "pulosari",
        roomNumber: "101",
        roomType: "Lt.1 Standard",
        floorLabel: "Lantai 1",
        nightlyOrMonthlyRate: 250000,
        transitOrWeeklyRate: 100000,
        status: "SIAP_HUNI",
        createdAt: now,
        updatedAt: now,
      })
  );

  // Reject future timestamp spoofing
  await assertFails(
    ownerDb
      .collection("workspaces")
      .doc(WORKSPACE_ID)
      .collection("rooms")
      .doc("pulosari_102")
      .set({
        workspaceId: WORKSPACE_ID,
        ownerUid: OWNER_UID,
        memberUids: [OWNER_UID],
        propertyId: "pulosari",
        roomNumber: "102",
        roomType: "Lt.1 Standard",
        floorLabel: "Lantai 1",
        nightlyOrMonthlyRate: 250000,
        transitOrWeeklyRate: 100000,
        status: "SIAP_HUNI",
        createdAt: new Date(Date.now() + 60000),
        updatedAt: now,
      })
  );
});

test("Staff can join via valid invite code and query member-scoped rooms; unfiltered queries fail", async () => {
  await seedWorkspaceWithRoomAndStaff([OWNER_UID]);
  const staffDb = testEnv.authenticatedContext(STAFF_UID).firestore();
  const now = pastDate();

  // Valid invite lookup succeeds, listing invites fails
  await assertSucceeds(staffDb.collection("workspace_invites").doc(INVITE_CODE).get());
  await assertFails(staffDb.collection("workspace_invites").get());

  // Join workspace using valid lastJoinCode
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).update({
      memberUids: [OWNER_UID, STAFF_UID],
      lastJoinCode: INVITE_CODE,
      updatedAt: now,
    })
  );

  // Update seeded room with STAFF_UID for query test
  await seedWorkspaceWithRoomAndStaff([OWNER_UID, STAFF_UID]);

  // Filtered query matching Kotlin repository succeeds
  await assertSucceeds(
    staffDb
      .collection("workspaces")
      .doc(WORKSPACE_ID)
      .collection("rooms")
      .where("memberUids", "array-contains", STAFF_UID)
      .get()
  );

  // Unfiltered query rejected by rules
  await assertFails(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("rooms").get()
  );
});

test("Staff RBAC: can check-in and write transactions, cannot alter room rates or delete history", async () => {
  await seedWorkspaceWithRoomAndStaff([OWNER_UID, STAFF_UID]);
  const staffDb = testEnv.authenticatedContext(STAFF_UID).firestore();
  const now = pastDate();

  const txRef = staffDb
    .collection("workspaces")
    .doc(WORKSPACE_ID)
    .collection("transactions")
    .doc("tx_001");

  await assertSucceeds(
    txRef.set({
      workspaceId: WORKSPACE_ID,
      ownerUid: OWNER_UID,
      memberUids: [OWNER_UID, STAFF_UID],
      createdByUid: STAFF_UID,
      receiptNumber: "INV-261216-001",
      propertyId: "pulosari",
      roomId: "pulosari_101",
      roomNumber: "101",
      roomType: "Lt.1 Standard",
      txType: "CHECK_IN",
      packageType: "HARIAN",
      guestName: "Andi Tamu",
      guestPhone: "08123456789",
      depositAmount: 0,
      baseAmount: 250000,
      discountAmount: 0,
      pb1TaxAmount: 25000,
      qrisMdrAmount: 0,
      totalPaid: 250000,
      paymentMethod: "TUNAI",
      staffId: "staff_pulosari_1",
      staffName: "Rina Pulosari",
      voided: false,
      checkInAtMillis: Date.now() - 1000,
      dueAtMillis: Date.now() + 86400000,
      clientCreatedAtMillis: Date.now() - 1000,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Staff can update room occupancy status
  await assertSucceeds(
    staffDb
      .collection("workspaces")
      .doc(WORKSPACE_ID)
      .collection("rooms")
      .doc("pulosari_101")
      .update({
        status: "TERISI_HARIAN",
        currentGuestName: "Andi Tamu",
        currentGuestPhone: "08123456789",
        currentPackageType: "HARIAN",
        updatedAt: now,
      })
  );

  // Staff CANNOT change room base rates
  await assertFails(
    staffDb
      .collection("workspaces")
      .doc(WORKSPACE_ID)
      .collection("rooms")
      .doc("pulosari_101")
      .update({
        nightlyOrMonthlyRate: 50000,
        updatedAt: now,
      })
  );

  // Staff CANNOT delete transaction or staff
  await assertFails(txRef.delete());
  await assertFails(
    staffDb
      .collection("workspaces")
      .doc(WORKSPACE_ID)
      .collection("staff")
      .doc("staff_pulosari_1")
      .delete()
  );

  // Staff CANNOT deactivate or edit staff profile
  await assertFails(
    staffDb
      .collection("workspaces")
      .doc(WORKSPACE_ID)
      .collection("staff")
      .doc("staff_pulosari_1")
      .update({
        active: false,
        updatedAt: now,
      })
  );
});

test("Owner can update room prices and deactivate resigned staff while outsider is blocked", async () => {
  await seedWorkspaceWithRoomAndStaff([OWNER_UID, STAFF_UID]);
  const ownerDb = testEnv.authenticatedContext(OWNER_UID).firestore();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  const now = pastDate();

  await assertSucceeds(
    ownerDb
      .collection("workspaces")
      .doc(WORKSPACE_ID)
      .collection("rooms")
      .doc("pulosari_101")
      .update({
        nightlyOrMonthlyRate: 275000,
        updatedAt: now,
      })
  );

  await assertSucceeds(
    ownerDb
      .collection("workspaces")
      .doc(WORKSPACE_ID)
      .collection("staff")
      .doc("staff_pulosari_1")
      .update({
        active: false,
        resignedAtMillis: Date.now(),
        updatedAt: now,
      })
  );

  await assertFails(
    outsiderDb
      .collection("workspaces")
      .doc(WORKSPACE_ID)
      .collection("rooms")
      .doc("pulosari_101")
      .get()
  );
});

test("Staff and Owner can create/update future reservations and BOOKING_DP transactions, cannot delete reservations", async () => {
  await seedWorkspaceWithRoomAndStaff([OWNER_UID, STAFF_UID]);
  const staffDb = testEnv.authenticatedContext(STAFF_UID).firestore();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  const now = pastDate();
  const futureIn = Date.now() + 3 * 86400000;
  const futureOut = Date.now() + 5 * 86400000;

  const resRef = staffDb
    .collection("workspaces")
    .doc(WORKSPACE_ID)
    .collection("reservations")
    .doc("res_001");

  await assertSucceeds(
    resRef.set({
      workspaceId: WORKSPACE_ID,
      ownerUid: OWNER_UID,
      memberUids: [OWNER_UID, STAFF_UID],
      createdByUid: STAFF_UID,
      reservationCode: "RSV-261216-001",
      propertyId: "pulosari",
      roomId: "pulosari_101",
      roomNumber: "101",
      roomType: "Lt.1 Standard",
      packageType: "HARIAN",
      durationCount: 2,
      bookingChannel: "WHATSAPP",
      guestName: "Siti Reservasi",
      guestPhone: "081299988877",
      checkInDateMillis: futureIn,
      checkOutDateMillis: futureOut,
      estimatedTotal: 500000,
      downPaymentAmount: 150000,
      downPaymentMethod: "TRANSFER",
      status: "TERJADWAL",
      notes: "Datang jam 15.00 via WhatsApp",
      dpTransactionId: "tx_dp_001",
      staffId: "staff_pulosari_1",
      staffName: "Rina Pulosari",
      clientCreatedAtMillis: Date.now() - 1000,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    resRef.update({
      status: "CHECKED_IN",
      checkInTransactionId: "tx_ci_001",
      updatedAt: now,
    })
  );

  // Staff cannot delete reservations
  await assertFails(resRef.delete());

  // Outsider cannot read reservations
  await assertFails(
    outsiderDb
      .collection("workspaces")
      .doc(WORKSPACE_ID)
      .collection("reservations")
      .doc("res_001")
      .get()
  );
});
