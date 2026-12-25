package com.nexsys.marketplace.architecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Regla de pureza del dominio (WF-01): sin Spring MVC, sin Jackson, sin estereotipos de Spring.
 * Las anotaciones JPA (@Entity, @Column, @Version, @ManyToOne) si estan permitidas en el agregado:
 * es la decision vigente y es lo que usa el codigo existente.
 */
@AnalyzeClasses(packages = "com.nexsys.marketplace", importOptions = ImportOption.DoNotIncludeTests.class)
public class DomainPurityTest {

    public static final ArchRule DOMINIO_SIN_SPRING_WEB_JACKSON_NI_ESTEREOTIPOS = noClasses()
            .that().resideInAPackage("..domain..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "org.springframework.web..",
                    "org.springframework.http..",
                    "org.springframework.stereotype..",
                    "org.springframework.transaction..",
                    "org.springframework.context..",
                    "com.fasterxml.jackson..")
            .because("el dominio se prueba con JUnit puro y no depende del transporte ni del mapeo JSON");

    @ArchTest
    static final ArchRule dominio_sin_spring_web_jackson_ni_estereotipos = DOMINIO_SIN_SPRING_WEB_JACKSON_NI_ESTEREOTIPOS;
}
