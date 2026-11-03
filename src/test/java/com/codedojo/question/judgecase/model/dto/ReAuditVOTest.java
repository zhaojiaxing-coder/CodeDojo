package com.codedojo.question.judgecase.model.dto;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ReAuditVOTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void keepsTheExistingWireNameForTargetConvertStatus() throws Exception {
        ReAuditVO result = new ReAuditVO();
        result.setTargetConvertStatus("ok");

        JsonNode json = objectMapper.readTree(objectMapper.writeValueAsString(result));

        assertThat(json.path("projectedConvertStatus").asText()).isEqualTo("ok");
        assertThat(json.has("targetConvertStatus")).isFalse();
    }
}
