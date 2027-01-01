export type ManifestMember = {
  uid: string; expectedEmail: string; staffId: string; assignedPropertyId: string;
  role: "STAFF" | "MANAGER"; active: true;
};
export type Manifest = {
  projectId: string; workspaceId: string; owner: { uid: string }; members: ManifestMember[];
};
const ALLOWED_PROPERTIES = new Set(["pulosari", "studio", "ijen"]);
const isRecord = (value: unknown): value is Record<string, unknown> =>
  !!value && typeof value === "object" && !Array.isArray(value);
const fail = (message: string): never => { throw new Error(message); };

export function validateManifestShape(value: unknown): Manifest {
  if (!isRecord(value)) fail("Manifest harus berupa object JSON.");
  const projectId = value.projectId;
  const workspaceId = value.workspaceId;
  let ownerUid: unknown;
  if (isRecord(value.owner)) ownerUid = value.owner.uid;
  else if (typeof value.expectedOwnerUid === "string") {
    console.warn("[DEPRECATED] expectedOwnerUid akan dihapus; gunakan owner.uid.");
    ownerUid = value.expectedOwnerUid;
  }
  const members = value.members;
  if (typeof projectId !== "string" || !projectId.trim()) fail("projectId wajib diisi.");
  if (typeof workspaceId !== "string" || !workspaceId.trim() || workspaceId.includes("/")) fail("workspaceId tidak valid.");
  if (typeof ownerUid !== "string" || !ownerUid.trim() || ownerUid.includes("/")) fail("owner.uid tidak valid.");
  if (!Array.isArray(members)) fail("members harus berupa array.");
  const seenUids = new Set<string>(), seenStaffIds = new Set<string>();
  for (const [index, raw] of members.entries()) {
    if (!isRecord(raw)) fail("members[" + index + "] harus berupa object.");
    const { uid, expectedEmail, staffId, assignedPropertyId, role, active } = raw;
    if (typeof uid !== "string" || !uid.trim() || uid.includes("/")) fail("members[" + index + "].uid tidak valid.");
    if (typeof expectedEmail !== "string" || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(expectedEmail)) fail("members[" + index + "].expectedEmail wajib berupa email valid untuk cross-check Firebase Auth.");
    if (typeof staffId !== "string" || !staffId.trim() || staffId.includes("/")) fail("members[" + index + "].staffId tidak valid.");
    if (typeof assignedPropertyId !== "string" || !ALLOWED_PROPERTIES.has(assignedPropertyId)) fail("members[" + index + "].assignedPropertyId tidak dikenal.");
    if (role !== "STAFF" && role !== "MANAGER") fail("members[" + index + "].role harus STAFF atau MANAGER.");
    if (active !== true) fail("members[" + index + "].active harus true; inactive member tidak boleh dibackfill.");
    if (uid === ownerUid) fail("UID Owner tidak boleh dimasukkan ke daftar staff members.");
    if (seenUids.has(uid)) fail("UID duplikat di manifest: " + uid);
    if (seenStaffIds.has(staffId)) fail("staffId duplikat di manifest: " + staffId);
    seenUids.add(uid); seenStaffIds.add(staffId);
  }
  return { projectId, workspaceId, owner: { uid: ownerUid as string }, members: members as ManifestMember[] };
}
