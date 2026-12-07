package com.codedojo.architecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

@AnalyzeClasses(packages = "com.codedojo", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchRule dto_packages_use_request_or_vo_suffix =
            classes().that().resideInAPackage("..model.dto..")
                    .should().haveNameMatching(".*(Request|VO)$");

    @ArchTest
    static final ArchRule api_does_not_access_mappers =
            noClasses().that().resideInAPackage("..api..")
                    .should().dependOnClassesThat().resideInAPackage("..mapper..");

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
                            "com.codedojo.question.mapper..",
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

    /** 特性切片之间不许成环：新增跨特性依赖时只允许沿现有 DAG 方向加边。 */
    @ArchTest
    static final ArchRule question_feature_slices_are_free_of_cycles =
            slices().matching("com.codedojo.question.(*)..").should().beFreeOfCycles();

    /**
     * common 是最底层公共件（Result/BizException/ErrorCode/PageResult/异常处理），
     * 一旦反向依赖业务包，所有调用方都会被拖进它的依赖里。
     */
    @ArchTest
    static final ArchRule common_stands_above_all_business_packages =
            noClasses().that().resideInAPackage("com.codedojo.common..")
                    .should().dependOnClassesThat().resideInAnyPackage(
                            "com.codedojo.auth..",
                            "com.codedojo.config..",
                            "com.codedojo.judge..",
                            "com.codedojo.question..",
                            "com.codedojo.security..");

    /** security 是共享安全原语，被所有特性依赖；它自己只允许依赖 common。 */
    @ArchTest
    static final ArchRule security_stays_below_features =
            noClasses().that().resideInAPackage("com.codedojo.security..")
                    .should().dependOnClassesThat().resideInAnyPackage(
                            "com.codedojo.auth..",
                            "com.codedojo.config..",
                            "com.codedojo.judge..",
                            "com.codedojo.question..");

    /**
     * config 是装配层，对业务代码只允许引用 question.support 的常量
     * （CacheConfig/LocalCacheConfig 读 QuestionCacheNames），不允许摸特性内部与 mapper。
     */
    @ArchTest
    static final ArchRule config_may_only_touch_question_support =
            noClasses().that().resideInAPackage("com.codedojo.config..")
                    .should().dependOnClassesThat().resideInAnyPackage(
                            "com.codedojo.question.browse..",
                            "com.codedojo.question.daily..",
                            "com.codedojo.question.draft..",
                            "com.codedojo.question.judgecase..",
                            "com.codedojo.question.mapper..",
                            "com.codedojo.question.model..",
                            "com.codedojo.question.progress..",
                            "com.codedojo.question.solution..",
                            "com.codedojo.question.submission..");
}
