package com.codedojo.architecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

@AnalyzeClasses(packages = "com.codedojo", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchRule dto_packages_use_request_or_vo_suffix =
            classes().that().resideInAPackage("..model.dto..")
                    .should().haveNameMatching(".*(Request|VO)$");

    @ArchTest
    static final ArchRule api_does_not_access_persistence =
            noClasses().that().resideInAPackage("..api..")
                    .should().dependOnClassesThat().resideInAPackage("..persistence..");

    @ArchTest
    static final ArchRule models_do_not_depend_on_application_or_api =
            noClasses().that().resideInAPackage("..model..")
                    .should().dependOnClassesThat().resideInAnyPackage("..application..", "..api..");

    @ArchTest
    static final ArchRule judge_core_does_not_depend_on_business_features =
            noClasses().that().resideInAPackage("com.codedojo.judge..")
                    .should().dependOnClassesThat().resideInAnyPackage(
                            "com.codedojo.question.browse..",
                            "com.codedojo.question.draft..",
                            "com.codedojo.question.judgecase.application..",
                            "com.codedojo.question.progress..",
                            "com.codedojo.question.submission..",
                            "com.codedojo.question.persistence..",
                            "com.codedojo.auth..",
                            "com.codedojo.security..");

    @ArchTest
    static final ArchRule question_support_stays_a_lower_level_package =
            noClasses().that().resideInAPackage("com.codedojo.question.support..")
                    .should().dependOnClassesThat().resideInAnyPackage(
                            "com.codedojo.question.browse..",
                            "com.codedojo.question.draft..",
                            "com.codedojo.question.judgecase.application..",
                            "com.codedojo.question.progress..",
                            "com.codedojo.question.submission..");

    @ArchTest
    static final ArchRule judgecase_does_not_depend_on_sibling_features =
            noClasses().that().resideInAPackage("com.codedojo.question.judgecase..")
                    .should().dependOnClassesThat().resideInAnyPackage(
                            "com.codedojo.question.browse..",
                            "com.codedojo.question.draft..",
                            "com.codedojo.question.progress..",
                            "com.codedojo.question.submission..");
}
