package com.nexsys.marketplace.identity.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RoleAndPermissionTest {

    private static final UUID TENANT = UUID.fromString("11111111-1111-1111-1111-111111111111");

    @Test
    void el_codigo_de_rol_se_normaliza_a_mayusculas_y_se_valida() {
        Role role = Role.create(UUID.randomUUID(), TENANT, " sales ", null, null, null);
        assertThat(role.getCode()).isEqualTo("SALES");
        assertThat(role.getName()).isEqualTo("SALES");

        assertThat(Role.normalizeCode("platform_admin")).isEqualTo("PLATFORM_ADMIN");
        assertThatThrownBy(() -> Role.normalizeCode("1ADMIN")).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> Role.normalizeCode("con espacio")).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> Role.normalizeCode("A")).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> Role.normalizeCode(null))
                .isInstanceOf(DomainException.class)
                .extracting(ex -> ((DomainException) ex).errorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED);
    }

    @Test
    void el_permiso_tiene_forma_recurso_accion() {
        Permission permission = Permission.create(UUID.randomUUID(), TENANT, "Quote:Create");
        assertThat(permission.getCode()).isEqualTo("quote:create");
        assertThat(permission.getResource()).isEqualTo("quote");
        assertThat(permission.getAction()).isEqualTo("create");

        assertThatThrownBy(() -> Permission.normalizeCode("quote")).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> Permission.normalizeCode("quote:create:extra")).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> Permission.normalizeCode("Quote Create")).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> Permission.normalizeCode(":create")).isInstanceOf(DomainException.class);
    }
}
