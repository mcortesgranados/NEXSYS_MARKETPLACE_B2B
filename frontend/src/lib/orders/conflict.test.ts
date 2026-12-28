import { describe, expect, it } from "vitest";
import { isConflict, resolveConflict } from "@/lib/orders/conflict";

/** Decision del dialogo de conflicto (11 §5.4): se decide por status y code, no por el texto. */
describe("resolveConflict", () => {
  it("trata 409, 412 y 422 como conflictos y los 400/500 como no-conflicto", () => {
    expect(isConflict({ title: "t", status: 409, code: "QUOTE_EXPIRED" })).toBe(true);
    expect(isConflict({ title: "t", status: 412, code: "PRECONDITION_FAILED" })).toBe(true);
    expect(isConflict({ title: "t", status: 422, code: "IDEMPOTENCY_KEY_REUSED" })).toBe(true);
    expect(isConflict({ title: "t", status: 400, code: "VALIDATION_FAILED" })).toBe(false);
    expect(isConflict({ title: "t", status: 500, code: "INTERNAL_ERROR" })).toBe(false);
  });

  it("elige la accion siguiente por code", () => {
    expect(resolveConflict({ title: "t", status: 409, code: "ILLEGAL_STATE_TRANSITION" })).toBe("reload");
    expect(resolveConflict({ title: "t", status: 409, code: "QUOTE_EXPIRED" })).toBe("reload");
    expect(resolveConflict({ title: "t", status: 409, code: "QUOTE_NOT_ACCEPTED" })).toBe("reload");
    expect(resolveConflict({ title: "t", status: 409, code: "QUOTE_ALREADY_CONVERTED" })).toBe("reload");
    expect(resolveConflict({ title: "t", status: 412, code: "PRECONDITION_FAILED" })).toBe("reload");
    expect(resolveConflict({ title: "t", status: 409, code: "CONCURRENT_MODIFICATION" })).toBe("retry");
    expect(resolveConflict({ title: "t", status: 409, code: "IDEMPOTENCY_IN_PROGRESS" })).toBe("retry");
    expect(resolveConflict({ title: "t", status: 422, code: "IDEMPOTENCY_KEY_REUSED" })).toBe("retry-new-key");
    expect(resolveConflict({ title: "t", status: 400, code: "VALIDATION_FAILED" })).toBe("close");
    expect(resolveConflict({ title: "t", status: 422, code: "DESCONOCIDO" })).toBe("reload");
  });
});
