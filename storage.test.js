const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");
const { ref, uploadBytes, getBytes, deleteObject } = require("firebase/storage");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const UPLOADER_UID = "ktp_uploader_uid";
const OTHER_UID = "other_user_uid";
const WORKSPACE_ID = "ws_storage_test";
const VALID_PATH = `ktp_photos/${UPLOADER_UID}/${WORKSPACE_ID}/pulosari/ktp_001.jpg`;

const [emulatorHost, emulatorPortStr] = (
  process.env.FIREBASE_STORAGE_EMULATOR_HOST || "127.0.0.1:9199"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./storage.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    storage: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearStorage();
  }
});

function jpegBytes(size = 1024) {
  return new Uint8Array(size).fill(0x2a);
}

test("uploader can upload and read their own KTP object", async () => {
  const storage = testEnv.authenticatedContext(UPLOADER_UID).storage();
  const objectRef = ref(storage, VALID_PATH);

  await assertSucceeds(
    uploadBytes(objectRef, jpegBytes(), { contentType: "image/jpeg" })
  );
  await assertSucceeds(getBytes(objectRef));
});

test("another authenticated user cannot read or overwrite uploader KTP", async () => {
  const ownerStorage = testEnv.authenticatedContext(UPLOADER_UID).storage();
  const otherStorage = testEnv.authenticatedContext(OTHER_UID).storage();
  const ownerRef = ref(ownerStorage, VALID_PATH);
  const otherRef = ref(otherStorage, VALID_PATH);

  await assertSucceeds(
    uploadBytes(ownerRef, jpegBytes(), { contentType: "image/jpeg" })
  );
  await assertFails(getBytes(otherRef));
  await assertFails(
    uploadBytes(otherRef, jpegBytes(), { contentType: "image/jpeg" })
  );
});

test("unauthenticated reads and writes are denied", async () => {
  const storage = testEnv.unauthenticatedContext().storage();
  const objectRef = ref(storage, VALID_PATH);

  await assertFails(getBytes(objectRef));
  await assertFails(
    uploadBytes(objectRef, jpegBytes(), { contentType: "image/jpeg" })
  );
});

test("oversized and non-JPEG uploads are denied", async () => {
  const storage = testEnv.authenticatedContext(UPLOADER_UID).storage();

  await assertFails(
    uploadBytes(
      ref(storage, VALID_PATH),
      jpegBytes(148 * 1024 + 1),
      { contentType: "image/jpeg" }
    )
  );
  await assertFails(
    uploadBytes(
      ref(storage, `ktp_photos/${UPLOADER_UID}/${WORKSPACE_ID}/pulosari/not_jpeg.jpg`),
      jpegBytes(),
      { contentType: "text/plain" }
    )
  );
});

test("client-side deletion and non-KTP paths are denied", async () => {
  const storage = testEnv.authenticatedContext(UPLOADER_UID).storage();
  const objectRef = ref(storage, VALID_PATH);
  await assertSucceeds(
    uploadBytes(objectRef, jpegBytes(), { contentType: "image/jpeg" })
  );

  await assertFails(deleteObject(objectRef));
  await assertFails(
    uploadBytes(
      ref(storage, `public/${UPLOADER_UID}/unexpected.jpg`),
      jpegBytes(),
      { contentType: "image/jpeg" }
    )
  );
});
