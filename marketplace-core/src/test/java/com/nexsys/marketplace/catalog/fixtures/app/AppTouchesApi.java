package com.nexsys.marketplace.catalog.fixtures.app;

import com.nexsys.marketplace.tenancy.api.TenantController;

/** FIXTURE DE PRUEBA NEGATIVA: una supuesta clase app que toca api (aunque sea el api de otro contexto). */
public class AppTouchesApi {

    public Class<?> controlador() {
        return TenantController.class;
    }
}
