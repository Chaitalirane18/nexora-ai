package com.nexora.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexora.common.ApiException;
import com.nexora.common.TenantContext;
import com.nexora.document.RagService;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

class BusinessToolsTest {
    private final NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
    private final RagService rag = mock(RagService.class);
    private final BusinessTools tools = new BusinessTools(jdbc, rag);
    private final ObjectMapper json = new ObjectMapper();
    private final UUID org = UUID.randomUUID();

    private void as(String... permissions) {
        TenantContext.set(new TenantContext.Ctx(UUID.randomUUID(), org, "TEST", Set.of(permissions)));
    }

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    @Test
    void onlyPermittedToolsAreOfferedToTheModel() {
        as("INVENTORY_READ", "DOCUMENT_READ");
        assertThat(tools.available()).extracting(BusinessTools.Def::name).containsExactlyInAnyOrder("low_stock_products", "search_documents");
    }

    @Test
    void executionReChecksPermissionEvenIfTheModelNamesAHiddenTool() {
        as("INVENTORY_READ");
        assertThatThrownBy(() -> tools.execute("revenue_summary", json.createObjectNode())).isInstanceOf(ApiException.class).hasMessageContaining("does not allow");
        verifyNoInteractions(jdbc);
    }

    @Test
    void unknownToolsAreRejected() {
        as("REPORT_READ");
        assertThatThrownBy(() -> tools.execute("run_sql", json.createObjectNode())).isInstanceOf(ApiException.class);
        verifyNoInteractions(jdbc);
    }

    @Test
    @SuppressWarnings("unchecked")
    void organizationComesFromTheServerContextNotFromModelArguments() {
        as("REPORT_READ");
        when(jdbc.query(anyString(), any(MapSqlParameterSource.class), any(RowMapper.class))).thenReturn(List.of());
        tools.execute("revenue_summary", json.createObjectNode().put("org", UUID.randomUUID().toString()));
        ArgumentCaptor<MapSqlParameterSource> params = ArgumentCaptor.forClass(MapSqlParameterSource.class);
        verify(jdbc).query(anyString(), params.capture(), any(RowMapper.class));
        assertThat(params.getValue().getValue("org")).isEqualTo(org);
    }

    @Test
    void malformedDatesAreRejectedBeforeAnyQuery() {
        as("REPORT_READ");
        assertThatThrownBy(() -> tools.execute("revenue_summary", json.createObjectNode().put("from", "'; DROP TABLE users; --"))).isInstanceOf(ApiException.class);
        verifyNoInteractions(jdbc);
    }

    @Test
    void demoModeLabelsItsAnswers() {
        as();
        String answer = new MockAiProvider(tools, json).chat(List.of(new AiProvider.Turn(true, "What was our revenue this month?")), r -> { }, t -> { });
        assertThat(answer).startsWith(MockAiProvider.NOTICE).contains("does not allow");
    }
}
