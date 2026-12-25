package com.nexsys.marketplace.architecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * PKG-01 sobre el codigo real (WF-01): api -> app -> domain, infra -> domain; api no toca infra.
 * Solo se importan clases de produccion: las pruebas y sus fixtures quedan fuera.
 */
@AnalyzeClasses(packages = "com.nexsys.marketplace", importOptions = ImportOption.DoNotIncludeTests.class)
public class LayerArchitectureTest {

    public static final ArchRule API_NO_DEPENDE_DE_INFRA = noClasses()
            .that().resideInAPackage("..api..")
            .should().dependOnClassesThat().resideInAPackage("..infra..")
            .because("la capa api solo habla con application services; nunca con adaptadores de persistencia");

    public static final ArchRule DOMINIO_NO_DEPENDE_DE_OTRAS_CAPAS = noClasses()
            .that().resideInAPackage("..domain..")
            .should().dependOnClassesThat().resideInAnyPackage("..api..", "..app..", "..infra..")
            .because("el dominio es el centro: no conoce casos de uso, controladores ni adaptadores");

    public static final ArchRule APP_NO_DEPENDE_DE_API_NI_INFRA = noClasses()
            .that().resideInAPackage("..app..")
            .should().dependOnClassesThat().resideInAnyPackage("..api..", "..infra..")
            .because("la aplicacion usa los puertos del dominio; los adaptadores se inyectan por interfaz");

    public static final ArchRule INFRA_NO_DEPENDE_DE_API_NI_APP = noClasses()
            .that().resideInAPackage("..infra..")
            .should().dependOnClassesThat().resideInAnyPackage("..api..", "..app..")
            .because("los adaptadores implementan puertos del dominio y no conocen hacia arriba");

    @ArchTest
    static final ArchRule api_no_depende_de_infra = API_NO_DEPENDE_DE_INFRA;

    @ArchTest
    static final ArchRule dominio_no_depende_de_otras_capas = DOMINIO_NO_DEPENDE_DE_OTRAS_CAPAS;

    @ArchTest
    static final ArchRule app_no_depende_de_api_ni_infra = APP_NO_DEPENDE_DE_API_NI_INFRA;

    @ArchTest
    static final ArchRule infra_no_depende_de_api_ni_app = INFRA_NO_DEPENDE_DE_API_NI_APP;
}
