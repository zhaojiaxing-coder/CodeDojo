package com.codedojo.common;

import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/** BUG-007：未预期异常不得把内部细节（SQL、路径、地址）回传给客户端。 */
class GlobalExceptionHandlerTest {
    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void hidesInternalExceptionDetails() {
        ResponseEntity<Result<Void>> response = handler.handleOther(new IllegalStateException(
                "jdbc:mysql://root:pw@10.0.0.5:3306/codedojo Access denied for user 'root'@'10.0.0.5'"));

        assertThat(response.getStatusCode().value()).isEqualTo(500);
        Result<Void> body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.getCode()).isEqualTo(ErrorCode.SYSTEM_ERROR.code);
        assertThat(body.getMessage()).isNotBlank();
        assertThat(body.getMessage())
                .doesNotContain("jdbc")
                .doesNotContain("Access denied")
                .doesNotContain("10.0.0.5")
                .doesNotContain("3306");
    }

    @Test
    void hidesFilePaths() {
        Result<Void> body = handler.handleOther(
                new java.io.IOException("/Users/zhao/CodeDojo/src/main/java/Main.java (No such file)")).getBody();

        assertThat(body).isNotNull();
        assertThat(body.getMessage()).doesNotContain("/Users/zhao");
    }
}
