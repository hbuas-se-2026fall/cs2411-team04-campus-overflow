package com.campusoverflow.discovery.interfaces;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.campusoverflow.discovery.application.NotificationService;
import com.campusoverflow.shared.security.Actor;
import com.campusoverflow.shared.security.Role;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.MethodParameter;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * SSE 端点的 Web 层测试（评审 P3-1）。
 *
 * <p><b>为什么要单测这一层：</b>{@link SseNotificationPusher} 已有 18 条用例覆盖连接注册表，
 * 但「端点怎么用 pusher」是另一件事——建连时是否推基线、读库失败时是否保留连接、写失败时是否
 * 走统一清理，这三条都只在这个类里。评审指出的正是这处空白。
 *
 * <p><b>为什么用 {@code MockMvc} 的 standalone 模式而不是 {@code @SpringBootTest}：</b>
 * 这里要测的是「本类的方法体行为」，不是「安全配置是否放行」——后者属于 {@code SecurityConfig}
 * 的职责，已有独立用例。standalone 只注册一个 {@code RequestMappingHandlerMapping}，
 * 不起容器、不连库，跑一次几十毫秒。
 *
 * <p>异步请求用 {@code asyncStarted()} 断言：SSE 的返回类型是 {@code SseEmitter}，Spring MVC
 * 把它当作异步返回值，不调用 {@code asyncDispatch} 请求就不会真正结束。
 */
@ExtendWith(MockitoExtension.class)
class NotificationSseControllerTest {

    private static final Actor ACTOR = new Actor(7L, "张同学", Role.STUDENT);

    @Mock
    private NotificationService notifications;

    private SimpleMeterRegistry registry;
    private SseNotificationPusher pusher;
    private NotificationSseController controller;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        registry = new SimpleMeterRegistry();
        pusher = new SseNotificationPusher(registry);
        controller = new NotificationSseController(pusher, notifications);
        mvc = MockMvcBuilders
                .standaloneSetup(controller)
                .setCustomArgumentResolvers(new FixedActorResolver(ACTOR))
                .build();
    }

    @Test
    @DisplayName("建连：返回 200 且请求进入异步阶段，注册表里多一条连接")
    void streamRegistersConnection() throws Exception {
        when(notifications.unreadCount(ACTOR)).thenReturn(4L);

        mvc.perform(get("/api/v1/notifications/stream"))
                .andExpect(status().isOk())
                .andExpect(request().asyncStarted());

        assertThat(pusher.countFor(ACTOR.userId())).isEqualTo(1);
        assertThat(pusher.connectionCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("建连：推一条 baseline，成功计入 pushed 计数")
    void streamPushesBaseline() {
        when(notifications.unreadCount(ACTOR)).thenReturn(4L);

        SseEmitter emitter = controller.stream(ACTOR);

        assertThat(emitter).isNotNull();
        assertThat(registry.counter("co_notification_sse_pushed_total").count()).isEqualTo(1.0);
        assertThat(registry.counter("co_notification_sse_failed_total").count()).isZero();
    }

    @Test
    @DisplayName("建连：未读数为 0 时也推基线（前端需要知道「确实是 0」而非「还没收到」）")
    void streamPushesZeroBaseline() {
        when(notifications.unreadCount(ACTOR)).thenReturn(0L);

        controller.stream(ACTOR);

        assertThat(registry.counter("co_notification_sse_pushed_total").count()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("建连：读未读数失败时保留连接，不把建连一起搞崩")
    void streamKeepsConnectionWhenUnreadCountFails() {
        when(notifications.unreadCount(ACTOR)).thenThrow(new IllegalStateException("读库挂了"));

        assertThatCode(() -> controller.stream(ACTOR)).doesNotThrowAnyException();

        // 连接还在：前端退化成「0 + 增量」，红点可能偏小但不至于完全没有
        assertThat(pusher.countFor(ACTOR.userId())).isEqualTo(1);
        // 基线没推成功
        assertThat(registry.counter("co_notification_sse_pushed_total").count()).isZero();
    }

    @Test
    @DisplayName("基线写失败走 pusher.deliver 的统一清理，不留幽灵连接")
    void baselineFailureCleansUpThroughDeliver() {
        SseEmitter emitter = pusher.register(ACTOR.userId());
        // 模拟「客户端在建连瞬间就断开」：先结束 emitter，再推基线
        emitter.complete();

        boolean delivered = pusher.deliver(ACTOR.userId(), emitter,
                SseEmitter.event().name("baseline").data(new NotificationSseController.UnreadBaseline(4L)));

        assertThat(delivered).isFalse();
        assertThat(pusher.countFor(ACTOR.userId())).isZero();
        assertThat(pusher.connectionCount()).isZero();
        assertThat(registry.counter("co_notification_sse_failed_total").count()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("基线的 record 字段名是 count，与 /unread-count 接口保持一致")
    void baselinePayloadFieldName() {
        assertThat(new NotificationSseController.UnreadBaseline(9L).count()).isEqualTo(9L);
    }

    /** 把 Actor 固定成测试用户，替代真实的 {@code ActorArgumentResolver}。 */
    private record FixedActorResolver(Actor actor) implements HandlerMethodArgumentResolver {

        @Override
        public boolean supportsParameter(MethodParameter parameter) {
            return Actor.class.isAssignableFrom(parameter.getParameterType());
        }

        @Override
        public Object resolveArgument(MethodParameter parameter,
                                      ModelAndViewContainer mavContainer,
                                      NativeWebRequest webRequest,
                                      WebDataBinderFactory binderFactory) {
            return actor;
        }
    }
}
