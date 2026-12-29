package com.smartcourse.backend.service;

import com.smartcourse.backend.common.BusinessException;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class TeachingAiSessionTest {
    private final SessionTokens sessions=new SessionTokens();
    private final ClassAccess access=mock(ClassAccess.class);
    private void use(String token){
        var auth=UsernamePasswordAuthenticationToken.authenticated(41001L,null,List.of());
        auth.setDetails(sessions.aiSession(token));
        SecurityContextHolder.getContext().setAuthentication(auth);
    }
    @AfterEach void clear(){SecurityContextHolder.clearContext();}

    @Test void ambientProviderAndSchoolKeyDoNotEnableInference(){
        use(sessions.issue(41001L));
        var settings=new PortableAi(access,Map.of("WENSHU_SCHOOL_DIFY_KEY","disabled-by-default"));
        var gateway=mock(DifyGatewayService.class);
        var direct=mock(DirectModelClient.class);
        var env=new MockEnvironment().withProperty("ai.provider","GEMINI").withProperty("ai.gemini.api-key","unused");
        var router=new AiRouter(env,access,gateway,direct);
        ReflectionTestUtils.setField(router,"portable",settings);
        for(var scene:AiScene.values()){
            assertThat(router.configured(scene)).isFalse();
            assertThatThrownBy(()->router.generate(scene,"prompt","input")).isInstanceOf(BusinessException.class);
        }
        assertThatThrownBy(()->settings.connect(Map.of("mode","personal","key","unused-value"))).isInstanceOf(BusinessException.class);
        assertThatThrownBy(()->settings.connect(Map.of("mode","school"))).isInstanceOf(BusinessException.class);
        verifyNoInteractions(gateway,direct);
    }

    @Test void loginTicketsNeverSharePersonalKeysAndCourseCannotRedirectPersonalKeys(){
        String one=sessions.issue(41001L),two=sessions.issue(41001L);
        var settings=new PortableAi(access,Map.of("WENSHU_OPENAI_API_KEY","course-test",
            "WENSHU_DIFY_URL","https://example.invalid/v1"));
        use(one);
        sessions.aiSession(one).choice=new PortableAi.Choice("personal","test-secret");
        assertThat(settings.route().toString()).doesNotContain("test-secret");
        use(two);
        assertThat(settings.route().key()).isEqualTo("course-test");
        assertThat(settings.route().url()).isEqualTo(LunaClient.API);
        settings.disconnect();
        assertThat(settings.route()).isNull();
        use(one);
        assertThat(settings.route().key()).isEqualTo("test-secret");
        sessions.revoke(one);
        assertThat(sessions.aiSession(one)).isNull();
    }

    @Test void rejectPlainHttpBeforeSendingKey(){
        use(sessions.issue(41001L));
        var settings=new PortableAi(access,Map.of("WENSHU_DIFY_URL","http://example.invalid/v1","WENSHU_SCHOOL_DIFY_KEY","do-not-send"));
        assertThatThrownBy(()->settings.connect(Map.of("mode","school","confirm","true")))
            .isInstanceOf(BusinessException.class).hasMessageContaining("服务地址");
        assertThat(settings.route()).isNull();
    }
}
