package com.nexsys.marketplace.identity.app;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Asignacion de un rol a un usuario (WF-12). */
public record AssignRoleRequest(@NotBlank @Size(max = 64) String roleCode) {
}
