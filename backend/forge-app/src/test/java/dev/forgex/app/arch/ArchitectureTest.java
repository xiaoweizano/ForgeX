package dev.forgex.app.arch;

import static com.tngtech.archunit.library.Architectures.layeredArchitecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/** Enforces the dependency direction defined in CLAUDE.md and docs/ARCHITECTURE.md. */
@AnalyzeClasses(packages = "dev.forgex", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchRule core_and_common_are_framework_free =
            com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses()
                    .that()
                    .resideInAnyPackage("dev.forgex.common..", "dev.forgex.core..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage("org.springframework..", "jakarta.servlet..", "jakarta.persistence..");

    @ArchTest
    static final ArchRule dependency_direction_is_inward = layeredArchitecture()
            .consideringAllDependencies()
            .layer("Common")
            .definedBy("dev.forgex.common..")
            .layer("Core")
            .definedBy("dev.forgex.core..")
            .layer("Adapters")
            .definedBy("dev.forgex.repository..", "dev.forgex.storage..")
            .layer("Api")
            .definedBy("dev.forgex.api..")
            .layer("App")
            .definedBy("dev.forgex.app..")
            .whereLayer("App")
            .mayNotBeAccessedByAnyLayer()
            .whereLayer("Api")
            .mayOnlyBeAccessedByLayers("App")
            .whereLayer("Adapters")
            .mayOnlyBeAccessedByLayers("App")
            .whereLayer("Core")
            .mayOnlyBeAccessedByLayers("Adapters", "Api", "App")
            .whereLayer("Common")
            .mayOnlyBeAccessedByLayers("Core", "Adapters", "Api", "App");

    @ArchTest
    static final ArchRule module_slices_are_acyclic =
            com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices()
                    .matching("dev.forgex.(*)..")
                    .should()
                    .beFreeOfCycles();
}
