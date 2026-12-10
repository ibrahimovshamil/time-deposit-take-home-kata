package org.ikigaidigital.timedeposit.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

class HexagonalArchitectureTest {

    @Test
    void domainDependsOnNoFrameworkOrOuterLayer() {
        JavaClasses classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("org.ikigaidigital.timedeposit");

        noClasses().that().resideInAPackage("org.ikigaidigital.timedeposit.domain..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "org.springframework..",
                        "jakarta.persistence..",
                        "org.hibernate..",
                        "org.ikigaidigital.timedeposit.application..",
                        "org.ikigaidigital.timedeposit.adapter..",
                        "org.ikigaidigital.timedeposit.config..")
                .check(classes);
    }

    @Test
    void applicationDependsOnNoFrameworkOrAdapter() {
        JavaClasses classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("org.ikigaidigital.timedeposit");

        noClasses().that().resideInAPackage("org.ikigaidigital.timedeposit.application..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "org.springframework..",
                        "jakarta.persistence..",
                        "jakarta.transaction..",
                        "org.hibernate..",
                        "org.ikigaidigital.timedeposit.adapter..",
                        "org.ikigaidigital.timedeposit.config..",
                        "org.ikigaidigital")
                .check(classes);
    }

    @Test
    void adaptersDoNotDependOnEachOther() {
        JavaClasses classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("org.ikigaidigital.timedeposit");

        slices().matching("org.ikigaidigital.timedeposit.adapter.(*).(*)..")
                .should().notDependOnEachOther()
                .check(classes);
    }
}
