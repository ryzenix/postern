package io.github.ryzenix.postern.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

class AuditArchitectureTest {

    private static final JavaClasses CLASSES = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("io.github.ryzenix.postern");

    @Test
    void onlyTheAuditServiceTouchesTheAuditRepository() {
        noClasses()
                .that()
                .resideOutsideOfPackages("..audit.service..", "..audit.domain..")
                .should()
                .dependOnClassesThat()
                .haveSimpleName("AuditRepository")
                .because("AuditService is the only writer of the audit log")
                .check(CLASSES);
    }
}