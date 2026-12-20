package io.github.ryzenix.postern.architecture;

import org.springframework.web.bind.annotation.RestController;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import com.tngtech.archunit.library.GeneralCodingRules;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

@AnalyzeClasses(
        packages = "io.github.ryzenix.postern",
        importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    private static final String BASE = "io.github.ryzenix.postern";

    // The evaluation engine stays plain Java: no Spring, no JPA.
    // (allowEmptyShould: the package does not exist yet; it arrives in milestone M1.)
    @ArchTest
    static final ArchRule evaluationIsFrameworkFree =
            noClasses().that().resideInAPackage(BASE + ".evaluation..")
                    .should().dependOnClassesThat().resideInAnyPackage(
                            "org.springframework..", "jakarta.persistence..", "org.hibernate..")
                    .allowEmptyShould(true);

    // Domain code may use JPA annotations but must know nothing about HTTP.
    @ArchTest
    static final ArchRule domainKnowsNothingAboutWeb =
            noClasses().that().resideInAPackage("..domain..")
                    .should().dependOnClassesThat().resideInAnyPackage(
                            "org.springframework.web..", "org.springframework.http..", "jakarta.servlet..")
                    .allowEmptyShould(true);

    // Controllers talk to services, never straight to the data layer.
    @ArchTest
    static final ArchRule apiDoesNotTouchInfrastructure =
            noClasses().that().resideInAPackage("..api..")
                    .should().dependOnClassesThat().resideInAPackage("..infrastructure..")
                    .allowEmptyShould(true);

    // Feature packages must not depend on each other in circles.
    @ArchTest
    static final ArchRule noCyclesBetweenFeatures =
            slices().matching(BASE + ".(*)..").should().beFreeOfCycles();

    // REST controllers live in a web or api package.
    @ArchTest
    static final ArchRule controllersLiveInWebOrApi =
            classes().that().areAnnotatedWith(RestController.class)
                    .should().resideInAnyPackage("..web..", "..api..");

    // Team habits.
    @ArchTest
    static final ArchRule noFieldInjection = GeneralCodingRules.NO_CLASSES_SHOULD_USE_FIELD_INJECTION;

    @ArchTest
    static final ArchRule noJavaUtilLogging = GeneralCodingRules.NO_CLASSES_SHOULD_USE_JAVA_UTIL_LOGGING;

    @ArchTest
    static final ArchRule noStandardStreams = GeneralCodingRules.NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS;
}