import { isProblemError } from "@/lib/problem";
import { serverApiFetch } from "@/lib/api/server";
import type { MeResponse } from "@/lib/api/types";

/** Identidad efectiva de la sesion (GET /api/v1/me, WF-12): roles y permisos resueltos en la base. */
export type Me = MeResponse;

export async function getMe(): Promise<Me> {
  return serverApiFetch<Me>("/me");
}

/** `null` si no hay sesion valida (401); cualquier otro problema se propaga como ProblemError. */
export async function getMeOrNull(): Promise<Me | null> {
  try {
    return await getMe();
  } catch (error) {
    if (isProblemError(error) && error.status === 401) {
      return null;
    }
    throw error;
  }
}
