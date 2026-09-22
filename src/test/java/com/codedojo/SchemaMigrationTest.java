package com.codedojo;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 表结构由「版本化迁移」拥有，而不是每次启动重跑一遍脚本。
 *
 * <p>改造前：{@code spring.sql.init.mode=always} + {@code db/schema.sql}，里面用
 * information_schema 探测 + PREPARE/EXECUTE 做条件 DDL，还夹着全表回填
 * （{@code UPDATE submission SET verdict=NULL WHERE verdict IN ('queued','running')}）——
 * 等于每次启动都尝试把所有迁移再跑一遍，没有版本表、失败不回滚、且脚本已经不再是
 * 任何真实库的忠实描述（例如 heat_boost 是手工 ALTER 加的，脚本里没有对应迁移）。
 */
@SpringBootTest
class SchemaMigrationTest {

    @Autowired
    private DataSource dataSource;

    @Test
    @DisplayName("存在迁移版本表，且关键表都由迁移创建")
    void schemaIsOwnedByVersionedMigrations() throws Exception {
        try (Connection conn = dataSource.getConnection(); Statement statement = conn.createStatement()) {
            try (ResultSet resultSet = statement.executeQuery("SELECT COUNT(*) FROM flyway_schema_history")) {
                assertThat(resultSet.next()).isTrue();
                assertThat(resultSet.getInt(1)).as("迁移历史记录数").isGreaterThan(0);
            }
            for (String table : List.of("question", "judge_case", "reference_solution", "submission",
                    "submission_result", "question_status", "question_draft")) {
                try (ResultSet resultSet = statement.executeQuery("SELECT COUNT(*) FROM " + table)) {
                    assertThat(resultSet.next()).as("表 %s 应存在", table).isTrue();
                }
            }
        }
    }

    @Test
    @DisplayName("旧的 db/schema.sql 已下线：表结构只能有一个真相源")
    void legacySchemaScriptIsGone() {
        assertThat(new ClassPathResource("db/schema.sql").exists())
                .as("db/schema.sql 应与 spring.sql.init 一起下线，改由 db/migration 拥有")
                .isFalse();
        assertThat(new ClassPathResource("db/migration").exists())
                .as("迁移目录应存在")
                .isTrue();
    }
}
