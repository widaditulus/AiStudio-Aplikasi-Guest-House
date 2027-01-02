import test from "node:test";
import assert from "node:assert/strict";
import { validateManifestShape } from "./manifest-validator.js";

const base = {
  projectId: "staging-project", workspaceId: "workspace-placeholder",
  owner: { uid: "owner-placeholder" },
  members: [{ uid: "staff-placeholder", expectedEmail: "staff@example.test",
    staffId: "staff-placeholder", assignedPropertyId: "pulosari", role: "STAFF", active: true }]
};
test("accepts owner.uid and valid-shaped member mapping", () =>
  assert.equal(validateManifestShape(base).owner.uid, "owner-placeholder"));
test("accepts deprecated expectedOwnerUid with warning", () => {
  const old = { ...base, owner: undefined, expectedOwnerUid: "owner-placeholder" };
  assert.equal(validateManifestShape(old).owner.uid, "owner-placeholder");
});
test("rejects malformed email whitespace", () => {
  const bad = structuredClone(base); bad.members[0].expectedEmail = "staff @example.test";
  assert.throws(() => validateManifestShape(bad), /expectedEmail/);
});
test("rejects inactive members and unknown properties", () => {
  const inactive = structuredClone(base); inactive.members[0].active = false;
  assert.throws(() => validateManifestShape(inactive), /active/);
  const unknown = structuredClone(base); unknown.members[0].assignedPropertyId = "unknown";
  assert.throws(() => validateManifestShape(unknown), /assignedPropertyId/);
});
test("rejects duplicate UID and staffId mappings", () => {
  const duplicate = structuredClone(base); duplicate.members.push({ ...duplicate.members[0], staffId: "another" });
  assert.throws(() => validateManifestShape(duplicate), /UID duplikat/);
});
test("rejects owner UID reused as staff UID", () => {
  const bad = structuredClone(base); bad.members[0].uid = "owner-placeholder";
  assert.throws(() => validateManifestShape(bad), /UID Owner/);
});
