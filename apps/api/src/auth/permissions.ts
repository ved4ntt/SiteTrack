export const ROLES = ["owner", "admin", "manager", "supervisor", "accountant"] as const;
export type Role = (typeof ROLES)[number];

/** Higher rank can manage lower rank. Supervisor and accountant are peers. */
export const ROLE_RANK: Record<Role, number> = { owner: 50, admin: 40, manager: 30, supervisor: 20, accountant: 20 };

export const ALL_PERMISSIONS = [
  "org.read", "org.update",
  "members.read", "members.invite", "members.manage",
  "audit.read",
  "workers.read", "workers.write",
  "projects.read", "projects.write",
  "attendance.read", "attendance.mark", "attendance.approve",
  "tasks.read", "tasks.write", "tasks.approve",
  "location.view",
  "payroll.view", "payroll.prepare", "payroll.approve",
  "payments.view", "payments.prepare", "payments.release",
  "expenses.approve",
  "invoices.read", "invoices.write",
  "reports.view",
  "settings.manage",
] as const;
export type Permission = (typeof ALL_PERMISSIONS)[number];

const set = (...p: Permission[]): ReadonlySet<Permission> => new Set(p);

export const ROLE_PERMISSIONS: Record<Role, ReadonlySet<Permission>> = {
  owner: new Set(ALL_PERMISSIONS),
  admin: new Set(ALL_PERMISSIONS),
  manager: set(
    "org.read", "members.read", "workers.read", "workers.write", "projects.read", "projects.write",
    "attendance.read", "attendance.mark", "attendance.approve", "tasks.read", "tasks.write", "tasks.approve",
    "location.view", "payroll.view", "payments.view", "expenses.approve", "invoices.read", "reports.view",
  ),
  supervisor: set(
    "org.read", "workers.read", "projects.read", "attendance.read", "attendance.mark",
    "tasks.read", "tasks.write", "location.view",
  ),
  accountant: set(
    "org.read", "workers.read", "projects.read", "attendance.read", "payroll.view", "payroll.prepare",
    "payments.view", "payments.prepare", "expenses.approve", "invoices.read", "invoices.write", "reports.view",
  ),
};

export const can = (role: Role, permission: Permission): boolean => ROLE_PERMISSIONS[role].has(permission);

/** Who may invite whom: only owners and admins invite, and only into a lower role. Nobody invites an owner. */
export function canAssignRole(actor: Role, target: Role): boolean {
  if (target === "owner") return false;
  return ROLE_RANK[actor] > ROLE_RANK[target];
}

/** Who may change an existing member's role or status. Owners are never changed through the API. */
export function canManageMember(actor: Role, current: Role, next?: Role): boolean {
  if (current === "owner") return false;
  if (ROLE_RANK[actor] <= ROLE_RANK[current]) return false;
  if (next !== undefined && !canAssignRole(actor, next)) return false;
  return true;
}
