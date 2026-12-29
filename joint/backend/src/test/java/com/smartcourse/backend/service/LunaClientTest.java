package com.smartcourse.backend.service;

import com.smartcourse.backend.common.BusinessException;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class LunaClientTest {
    @Test void onlyRequestedModelAndStructuredInputWithoutStorageOrRetries() throws Exception {
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        var calls=new AtomicInteger();
        var body=new AtomicReference<String>();
        server.createContext("/v1/models/gpt-6-luna",x->{
            var data="{\"id\":\"gpt-6-luna\"}".getBytes(StandardCharsets.UTF_8);
            x.sendResponseHeaders(200,data.length);
            try(var out=x.getResponseBody()){out.write(data);}
        });
        server.createContext("/v1/responses",x->{
            body.set(new String(x.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));
            var data="""
                {"status":"completed","model":"gpt-6-luna","usage":{"input_tokens":123,"output_tokens":4,"total_tokens":127},
                 "output":[{"type":"reasoning"},{"type":"message","content":[{"type":"output_text","text":"{}"}]}]}
                """.getBytes(StandardCharsets.UTF_8);
            x.sendResponseHeaders(calls.incrementAndGet()==1?200:429,data.length);
            try(var out=x.getResponseBody()){out.write(data);}
        });
        server.start();
        try{
            String base="http://127.0.0.1:"+server.getAddress().getPort()+"/v1";
            LunaClient.check(base,"test-only");
            assertThat(calls.get()).isEqualTo(0);
            var result=LunaClient.generate(base,"test-only",AiScene.PAPER,"system","questions",5,3072);
            var sent=AiOutput.object(body.get());
            assertThat(sent.path("model").asText()).isEqualTo("gpt-6-luna");
            assertThat(sent.path("input").asText()).contains("JSON","questions");
            assertThat(sent.path("store").asBoolean(true)).isFalse();
            assertThat(sent.at("/text/format/type").asText()).isEqualTo("json_object");
            assertThat(result.text()).isEqualTo("{}");
            assertThat(result.usage().total()).isEqualTo(127);
            assertThatThrownBy(()->LunaClient.generate(base,"test-only",AiScene.CHAT,"system","chat",5,1200))
                .isInstanceOf(BusinessException.class);
            assertThat(calls.get()).isEqualTo(2);
            assertThat(AiOutput.object(body.get()).has("text")).isFalse();
        }finally{server.stop(0);}
    }
}
