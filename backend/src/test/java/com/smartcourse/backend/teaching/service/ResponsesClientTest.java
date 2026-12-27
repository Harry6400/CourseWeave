package com.smartcourse.backend.teaching.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.common.BusinessException;
import java.net.http.HttpClient;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ResponsesClientTest {
    @Test void acceptsOnlyCompleteAssistantContent() throws Exception {
        var json = new ObjectMapper();
        var root = json.readTree("""
            {"status":"completed","output":[{"type":"reasoning"},{"type":"message","role":"assistant",
            "content":[{"type":"output_text","text":"ok"}]}]}""");
        assertThat(ResponsesClient.parse(root)).isEqualTo("ok");
        for (String raw : new String[]{"{}", "{\"status\":\"incomplete\"}",
                "{\"status\":\"completed\",\"output\":[{\"type\":\"message\",\"role\":\"assistant\",\"content\":[{\"type\":\"refusal\"}]}]}"}) {
            assertThatThrownBy(() -> ResponsesClient.parse(json.readTree(raw))).isInstanceOf(BusinessException.class);
        }
        assertThat(ResponsesClient.payload("gpt-6-luna","JSON", "示例",false))
                .containsEntry("store", false).containsKey("text").doesNotContainKey("temperature");
        assertThat(ResponsesClient.payload("gpt-6-luna","普通文本","示例",false)).doesNotContainKey("text");
    }

    @Test void graphOnlyAsksForOneConsistentHierarchyEvenAfterPromptChanges() throws Exception {
        var json = new ObjectMapper();
        var payload = json.valueToTree(ResponsesClient.payload("gpt-6-luna","知识图谱 JSON","课件",true));
        var format = payload.at("/text/format");
        assertThat(format.at("/strict").asBoolean()).isTrue();
        var node = format.at("/schema/properties/nodes/items");
        assertThat(node.at("/required").toString()).contains("parentCode","sourceIndex","quote").doesNotContain("level");
        assertThat(node.at("/additionalProperties").asBoolean(true)).isFalse();
        assertThat(format.toString()).contains("PREREQUISITE").doesNotContain("CONTAINS");
        assertThat(ResponsesClient.diagnostic(("{\"error\":{\"code\":\"invalid\",\"param\":\"sk-abc\","
                + "\"message\":\"课程正文\"}}").getBytes())).contains("invalid").doesNotContain("sk-","正文");
    }

    @Test void requireExplicitDestinationAndEnforceCallLimitEvenOnFailure() throws Exception {
        var client = mock(HttpClient.class);
        var responses = new ResponsesClient();
        String url = "https://api.openai.com/v1";
        assertThatThrownBy(() -> responses.complete(client, "unused", url+".invalid", "gpt-6-luna","test","test",false,1))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> responses.complete(client, "unused", url, "other","test","test",false,1))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(client);
        doThrow(new java.io.IOException()).when(client).send(any(), any());
        assertThatThrownBy(() -> responses.complete(client, "unused", url, "gpt-6-luna","test","test",false,1))
                .isInstanceOf(java.io.IOException.class);
        assertThatThrownBy(() -> responses.complete(client, "unused", url, "gpt-6-luna","test","test",false,1))
                .hasMessageContaining("用完");
        verify(client, times(1)).send(any(),any());
    }
}
