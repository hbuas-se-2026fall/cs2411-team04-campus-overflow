package com.campusoverflow.discovery.interfaces;

import com.campusoverflow.discovery.application.NotificationService;
import com.campusoverflow.shared.security.Actor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 未读数实时推送（SSE）。替代前端每 30 秒轮询 {@code /unread-count}。
 *
 * <p><b>卡面三个坑的处理：</b>
 *
 * <p><b>坑 1 — CSRF。</b>{@code SecurityConfig} 的 CSRF 保护只作用于非安全方法（Spring Security
 * 的默认 {@code CsrfFilter} 对 GET/HEAD/TRACE/OPTIONS 直接放行），SSE 走 GET，因此不会被 CSRF 拦。
 * 但要注意另一个方向：本端点<b>没有</b>被加进 {@code permitAll} 列表，所以它仍然受
 * {@code anyRequest().authenticated()} 保护——未登录访问会得到 401，而不是一个空的推送流。
 * 这一点必须保持，否则任何人都能订阅别人的通知。
 *
 * <p><b>坑 2 — {@code EventSource} 不能带自定义头。</b>浏览器原生 {@code EventSource} 无法设置
 * {@code X-XSRF-TOKEN}。本项目的会话凭证是 HttpOnly 的 {@code SESSION} Cookie，同源请求由浏览器
 * 自动携带，所以原生 {@code EventSource} 可以直接用，不需要退回 {@code fetch} + {@code ReadableStream}。
 * 反过来，如果将来把会话改成 {@code Authorization: Bearer} 头，这条路就走不通了——那时必须换
 * {@code fetch} 流式读取。前端注释里记了这条前提。
 *
 * <p><b>坑 3 — 连接生命周期。</b>清理逻辑集中在 {@link SseNotificationPusher}，四条路径
 * （完成/超时/错误/写失败）都收敛到同一个幂等移除方法。本类只负责建连与推基线。
 */
@Tag(name = "通知 Notification")
@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationSseController {

    private static final Logger log = LoggerFactory.getLogger(NotificationSseController.class);

    private final SseNotificationPusher pusher;
    private final NotificationService notifications;

    public NotificationSseController(SseNotificationPusher pusher, NotificationService notifications) {
        this.pusher = pusher;
        this.notifications = notifications;
    }

    /**
     * 建立推送连接。
     *
     * <p><b>为什么建连时先推一次绝对未读数：</b>{@link SseNotificationPusher} 只推增量（+1），
     * 若页面在「已产生 3 条未读」之后才打开，光靠增量前端会从 0 开始加，显示的数就少了 3。
     * 建连时推一条 {@code baseline} 把起点摆正，之后叠加增量即可。这也顺带解决了断线重连——
     * 重连后同样会收到新的基线，累计误差被重置，不会越漂越远。
     *
     * <p><b>基线可能与增量乱序：</b>注册连接与推送基线之间有一个极小窗口，若此刻正好有通知落库，
     * 增量会先于基线到达。前端为此保留了一个「待结算增量」缓冲：基线到达前收到的增量先累加，
     * 基线到达时用 {@code 基线 + 缓冲} 一次性定值，避免「后到的基线把先到的增量覆盖掉」。
     * 后端因此不需要为顺序做加锁，多标签页并发也不会互相覆盖。
     *
     * <p>基线推送失败不影响建连：拿不到基线时前端会退化成「从 0 开始 + 增量」，红点可能偏小，
     * 但点进通知页会拿到准确数据。为此单独 try/catch，不让一次读库失败把连接掐掉。
     */
    @Operation(summary = "未读数实时推送（SSE）")
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@Parameter(hidden = true) Actor actor) {
        SseEmitter emitter = pusher.register(actor.userId());
        try {
            long unread = notifications.unreadCount(actor);
            emitter.send(SseEmitter.event().name("baseline").data(new UnreadBaseline(unread)));
        } catch (IOException | IllegalStateException e) {
            // 客户端在建连瞬间就断开，属于正常竞态，交给 onError/onCompletion 清理即可
            log.debug("SSE 基线推送失败 userId={} 原因={}", actor.userId(), e.getMessage());
        } catch (RuntimeException e) {
            // 读库失败：连接保留，前端退化为「0 + 增量」
            log.warn("SSE 基线查询失败 userId={}，连接保留", actor.userId(), e);
        }
        return emitter;
    }

    /** 建连基线：当前未读总数。字段名 {@code count} 与 {@code /unread-count} 接口保持一致。 */
    public record UnreadBaseline(long count) {
    }
}
