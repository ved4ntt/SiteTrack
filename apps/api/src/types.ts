import type { Role } from "./auth/permissions";

export interface AuthContext {
  userId: string;
  deviceId: string;
  displayName: string;
  language: "en" | "hi";
}

export interface OrgContext {
  orgId: string;
  orgName: string;
  membershipId: string;
  role: Role;
}

export type AppEnv = {
  Bindings: Env;
  Variables: { auth: AuthContext; org: OrgContext };
};
