package com.nexsys.marketplace.architecture;

import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;

import java.util.Set;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;

/**
 * PKG-02 (WF-01): un contexto solo puede depender de otro a traves de su paquete {@code api}
 * (o de {@code shared}). Nunca de su {@code app}, {@code domain} o {@code infra}.
 */
@AnalyzeClasses(packages = "com.nexsys.marketplace", importOptions = ImportOption.DoNotIncludeTests.class)
public class ContextBoundaryTest {

    static final Set<String> CONTEXTS = Set.of(
            "tenancy", "identity", "network", "catalog", "pricing", "inventory", "sales",
            "ordering", "billing", "subscriptions", "logistics", "integration", "audit");

    private static final String ROOT = "com.nexsys.marketplace.";

    public static final ArchRule CONTEXTOS_SOLO_POR_API = classes()
            .that().resideInAPackage("com.nexsys.marketplace..")
            .should(new ArchCondition<>("depender de otro contexto solo por su paquete api") {
                @Override
                public void check(JavaClass origin, ConditionEvents events) {
                    String from = contextOf(origin.getPackageName());
                    if (from == null) {
                        return;
                    }
                    for (Dependency dependency : origin.getDirectDependenciesFromSelf()) {
                        JavaClass target = dependency.getTargetClass();
                        String to = contextOf(target.getPackageName());
                        if (to == null || to.equals(from)) {
                            continue;
                        }
                        String apiPackage = ROOT + to + ".api";
                        boolean viaApi = target.getPackageName().equals(apiPackage)
                                || target.getPackageName().startsWith(apiPackage + ".");
                        if (!viaApi) {
                            events.add(SimpleConditionEvent.violated(origin,
                                    origin.getName() + " depende de " + target.getName()
                                            + " (contexto " + to + " fuera de su api): " + dependency.getDescription()));
                        }
                    }
                }
            })
            .because("los contextos se integran por contratos publicos (api) o eventos, no por su interior");

    @ArchTest
    static final ArchRule contextos_solo_por_api = CONTEXTOS_SOLO_POR_API;

    /** Contexto de un paquete del marketplace; {@code null} para shared, la raiz o paquetes ajenos. */
    static String contextOf(String packageName) {
        if (!packageName.startsWith(ROOT)) {
            return null;
        }
        String rest = packageName.substring(ROOT.length());
        int dot = rest.indexOf('.');
        String candidate = dot >= 0 ? rest.substring(0, dot) : rest;
        return CONTEXTS.contains(candidate) ? candidate : null;
    }
}
