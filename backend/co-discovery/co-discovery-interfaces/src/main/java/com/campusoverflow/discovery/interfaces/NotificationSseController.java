package com.campusoverflow.discovery.interfaces;

import com.campusoverflow.discovery.application.NotificationService;
import com.campusoverflow.shared.security.Actor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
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
 * <p><b>坑 3 — 连接生命周期。</b>清理逻辑集中在 {@link SseNotificationPusher}，五条路径
 * （完成/超时/错误/写失败/心跳探测失败）都收敛到同一个幂等移除方法。本类只负责建连与推基线。
 *
 * <p><b>已知限制（评审 P2-6）：</b>登出或管理员禁用账号时，<b>不会</b>主动关闭该用户已建立的
 * SSE 连接。{@code RedisSessionRevoker} 删的是 Redis 里的会话记录，已经挂在容器里的异步请求
 * 不受影响——其他标签页的红点会继续更新，直到客户端自己断开或 30 分钟超时。
 *
 * <p>不修的理由：① 红点推送的是「你有几条未读通知」，这些数据在账号被禁用前本就属于该用户，
 * 泄露面为零；② 真要做需要把 {@code SessionRevoker} 与 {@code SseNotificationPusher} 串起来，
 * 跨模块引入一个「会话失效」事件，而 {@code co-identity} 不应该依赖 {@code co-discovery}
 * （{@code ArchitectureTest} 的 FF 规则也不允许）。若将来要做，正确的位置是共享内核里发一个
 * {@code SessionRevokedEvent}，两个模块各自订阅——那是一次跨模块重构，不属于本卡范围。
 * ③ 心跳会持续探测，会话失效后 {@code /stream} 的下一次写若被容器拒绝，连接会被正常清理。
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
            // 必须走 pusher.deliver 而不是直接 emitter.send：
            // 写失败时的清理逻辑（摘连接 + completeWithError + 记 failed 计数）只有一处实现，
            // 直接 send 会让这条失败路径绕过它，留下一条计数对不上的幽灵连接。
            pusher.deliver(actor.userId(), emitter,
                    SseEmitter.event().name("baseline").data(new UnreadBaseline(unread)));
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
