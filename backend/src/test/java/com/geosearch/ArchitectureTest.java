package com.geosearch;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields;
import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS;
import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_USE_JAVA_UTIL_LOGGING;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.RestController;

/** Keeps the features and their layers apart: package by feature, and in each feature controller, service and model. */
@AnalyzeClasses(packages = "com.geosearch", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchRule featuresHaveNoCycles = slices().matching("com.geosearch.(*)..").should().beFreeOfCycles();

    @ArchTest
    static final ArchRule commonKnowsNoFeature = noClasses().that().resideInAPackage("com.geosearch.common..")
            .should().dependOnClassesThat().resideInAnyPackage("com.geosearch.dataset..", "com.geosearch.search..",
                    "com.geosearch.vietmap..", "com.geosearch.geography..", "com.geosearch.place..");

    @ArchTest
    static final ArchRule onlyTheFrameworkUsesControllers = noClasses().that()
            .resideOutsideOfPackage("..controller..")
            .should().dependOnClassesThat().resideInAPackage("..controller..");

    @ArchTest
    static final ArchRule modelsKnowNoLayerAboveThem = noClasses().that().resideInAPackage("..model..")
            .should().dependOnClassesThat()
            .resideInAnyPackage("..controller..", "..service..", "..dto..", "..engine..", "..client..");

    @ArchTest
    static final ArchRule dtosAreOnlyData = noClasses().that().resideInAPackage("..dto..")
            .should().dependOnClassesThat()
            .resideInAnyPackage("..controller..", "..service..", "..engine..", "..client..");

    @ArchTest
    static final ArchRule servicesKnowNothingOfTheWeb = noClasses().that().resideInAPackage("..service..")
            .should().dependOnClassesThat().resideInAnyPackage("jakarta.servlet..", "org.springframework.web..");

    @ArchTest
    static final ArchRule restControllersLiveInControllerPackages = classes().that()
            .areAnnotatedWith(RestController.class)
            .should().resideInAPackage("..controller..")
            .andShould().haveSimpleNameEndingWith("Controller");

    @ArchTest
    static final ArchRule dependenciesComeThroughConstructors = noFields().should().beAnnotatedWith(Autowired.class);

    @ArchTest
    static final ArchRule logsGoThroughSlf4j = NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS;

    @ArchTest
    static final ArchRule noJavaUtilLogging = NO_CLASSES_SHOULD_USE_JAVA_UTIL_LOGGING;
}
