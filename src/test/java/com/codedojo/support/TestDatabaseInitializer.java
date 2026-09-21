package com.codedojo.support;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.test.context.support.TestPropertySourceUtils;
import org.testcontainers.containers.MySQLContainer;

/**
 * 集成测试的数据库来源：默认起一个真实 MySQL 容器，让 {@code ./mvnw verify} 不再依赖
 * 开发机上有没有 MySQL、也不依赖那个库里恰好有什么数据。
 *
 * <p>为什么用 {@code spring.factories} 注册而不是在每个测试类上加注解：11 个
 * {@code @SpringBootTest} 各自加注解的话，任何人新写一个测试忘记加就会静默连回本机库——
 * 那正是改造前的问题。注册成全局初始化器后，「测试不连本机 MySQL」是结构性保证。
 *
 * <p><b>显式配置优先</b>：只要设置了 {@code CODEDOJO_TEST_DB_*} 或 {@code CODEDOJO_DB_*} 中
 * 任意一个环境变量，就完全跳过容器，交给配置文件/环境变量决定数据源。这样 CI 里挂一个
 * MySQL service、或本机想手动指定一个库时，都不会被容器悄悄顶掉。开发机没有容器运行时
 * 时，{@code CODEDOJO_DB_NAME=codedojo_test ./mvnw test} 就是走这条分支跑起来的。
 *
 * <p>容器只在第一次需要数据库时启动，整个 JVM 内复用；表结构由 Flyway 拥有
 * （{@code db/migration/V1__baseline.sql}——本项目只有这一个迁移文件，见该文件头注释），
 * 不再靠每次启动重跑脚本。
 */
public class TestDatabaseInitializer implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    private static final Logger log = LoggerFactory.getLogger(TestDatabaseInitializer.class);

    private static final String DB_NAME = "codedojo";
    private static final String DB_USER = "codedojo";
    private static final String DB_PASSWORD = "codedojo";

    /**
     * 与本机开发库（MySQL 8.4）保持同一大版本：MySQL 8.4 去掉了若干旧语法，
     * 用 8.0 镜像测出来的绿不能代表 8.4 上也是绿的。
     */
    private static final String IMAGE = "mysql:8.4";

    private static MySQLContainer<?> container;

    @Override
    public void initialize(ConfigurableApplicationContext applicationContext) {
        String overrideUrl = env("CODEDOJO_TEST_DB_URL");
        if (overrideUrl != null) {
            TestPropertySourceUtils.addInlinedPropertiesToEnvironment(applicationContext.getEnvironment(),
                    "spring.datasource.url=" + overrideUrl,
                    "spring.datasource.username=" + orDefault(env("CODEDOJO_TEST_DB_USERNAME"), "root"),
                    "spring.datasource.password=" + orDefault(env("CODEDOJO_TEST_DB_PASSWORD"), ""));
            log.info("集成测试使用 CODEDOJO_TEST_DB_URL 指定的数据库：{}", overrideUrl);
            return;
        }
        if (databaseConfiguredByProfileEnv()) {
            log.info("检测到 CODEDOJO_DB_* 配置，跳过 Testcontainers，沿用配置文件里的数据源");
            return;
        }
        String[] datasource = containerDatasource();
        TestPropertySourceUtils.addInlinedPropertiesToEnvironment(applicationContext.getEnvironment(),
                "spring.datasource.url=" + datasource[0],
                "spring.datasource.username=" + datasource[1],
                "spring.datasource.password=" + datasource[2]);
        log.info("集成测试使用 Testcontainers MySQL：{}", datasource[0]);
    }

    /**
     * 只要设置了 {@code CODEDOJO_DB_*} 就让配置文件说了算——这样 CI 里挂一个 MySQL service、
     * 或本机想手动指定一个库时，都不会被容器悄悄顶掉。
     */
    private static boolean databaseConfiguredByProfileEnv() {
        String[] keys = {
                "CODEDOJO_DB_HOST", "CODEDOJO_DB_PORT", "CODEDOJO_DB_NAME",
                "CODEDOJO_DB_USERNAME", "CODEDOJO_DB_PASSWORD",
        };
        for (String key : keys) {
            if (env(key) != null) {
                log.info("环境变量 {} 已设置，测试数据库交给它决定", key);
                return true;
            }
        }
        return false;
    }

    private static String env(String name) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? null : value;
    }

    private static String orDefault(String value, String fallback) {
        return value == null ? fallback : value;
    }

    private static synchronized String[] containerDatasource() {
        if (container == null) {
            MySQLContainer<?> started = new MySQLContainer<>(IMAGE)
                    .withDatabaseName(DB_NAME)
                    .withUsername(DB_USER)
                    .withPassword(DB_PASSWORD)
                    .withUrlParam("useSSL", "false")
                    .withUrlParam("allowPublicKeyRetrieval", "true")
                    .withUrlParam("serverTimezone", "Asia/Shanghai")
                    .withUrlParam("characterEncoding", "utf8");
            started.start();
            container = started;
            Runtime.getRuntime().addShutdownHook(new Thread(started::stop, "testcontainers-mysql-stop"));
        }
        return new String[]{container.getJdbcUrl(), container.getUsername(), container.getPassword()};
    }
}
