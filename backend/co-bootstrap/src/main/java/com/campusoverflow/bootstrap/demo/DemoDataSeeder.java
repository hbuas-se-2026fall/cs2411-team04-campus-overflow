package com.campusoverflow.bootstrap.demo;

import com.campusoverflow.identity.api.IdentityApi;
import com.campusoverflow.identity.application.AdminUserService;
import com.campusoverflow.identity.application.CourseService;
import com.campusoverflow.identity.application.CreateCourseCommand;
import com.campusoverflow.identity.application.CreateStaffCommand;
import com.campusoverflow.identity.application.RegisterUserCommand;
import com.campusoverflow.identity.application.UserRegistrationService;
import com.campusoverflow.identity.domain.CourseRole;
import com.campusoverflow.qa.application.command.AnswerCommandService;
import com.campusoverflow.qa.application.command.CommentService;
import com.campusoverflow.qa.application.command.PostCommentCommand;
import com.campusoverflow.qa.application.command.PostQuestionCommand;
import com.campusoverflow.qa.application.command.QuestionCommandService;
import com.campusoverflow.qa.application.command.VoteService;
import com.campusoverflow.qa.domain.TargetType;
import com.campusoverflow.reputation.application.BountyService;
import com.campusoverflow.shared.security.Actor;
import com.campusoverflow.shared.security.Role;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * 演示数据（仅 demo profile 生效）：两门课、6 个账号、20 个问题，覆盖提问→回答→投票→认证→采纳→评论→悬赏全链路。
 * 课堂演示与验收时可直接登录查看效果；所有账号密码均为 {@value #PASSWORD}。
 */
@Component
@Profile("demo")
public class DemoDataSeeder implements ApplicationRunner {

    public static final String PASSWORD = "Campus2026";
    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    private final IdentityApi identity;
    private final UserRegistrationService registration;
    private final AdminUserService admins;
    private final CourseService courses;
    private final QuestionCommandService questions;
    private final AnswerCommandService answers;
    private final VoteService votes;
    private final CommentService comments;
    private final BountyService bounties;

    public DemoDataSeeder(IdentityApi identity, UserRegistrationService registration, AdminUserService admins,
                          CourseService courses, QuestionCommandService questions, AnswerCommandService answers,
                          VoteService votes, CommentService comments, BountyService bounties) {
        this.identity = identity;
        this.registration = registration;
        this.admins = admins;
        this.courses = courses;
        this.questions = questions;
        this.answers = answers;
        this.votes = votes;
        this.comments = comments;
        this.bounties = bounties;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (identity.findByDisplayName("系统管理员").isPresent()) {
            log.info("演示数据已存在，跳过初始化");
            return;
        }
        Actor system = new Actor(0L, "system", Role.ADMIN); // 引导用虚拟主体，仅用于创建第一个管理员

        long adminId = admins.createStaff(system, new CreateStaffCommand("admin01", "系统管理员",
                "admin@campus.edu.cn", PASSWORD, Role.ADMIN, "信息中心"));
        Actor admin = new Actor(adminId, "系统管理员", Role.ADMIN);

        long teacherId = admins.createStaff(admin, new CreateStaffCommand("T2001", "王老师", "wang@campus.edu.cn",
                PASSWORD, Role.TEACHER, "计算机工程学院"));
        long taId = admins.createStaff(admin, new CreateStaffCommand("TA3001", "李助教", "li@campus.edu.cn",
                PASSWORD, Role.TA, "计算机工程学院"));
        Actor teacher = new Actor(teacherId, "王老师", Role.TEACHER);
        Actor ta = new Actor(taId, "李助教", Role.TA);

        long mingId = registration.register(new RegisterUserCommand("2023001", "小明", "ming@campus.edu.cn",
                PASSWORD, "计算机工程学院", "计科2301"));
        long hongId = registration.register(new RegisterUserCommand("2023002", "小红", "hong@campus.edu.cn",
                PASSWORD, "计算机工程学院", "计科2301"));
        long gangId = registration.register(new RegisterUserCommand("2023003", "小刚", "gang@campus.edu.cn",
                PASSWORD, "计算机工程学院", "计科2302"));
        Actor ming = new Actor(mingId, "小明", Role.STUDENT);
        Actor hong = new Actor(hongId, "小红", Role.STUDENT);
        Actor gang = new Actor(gangId, "小刚", Role.STUDENT);
        List.of(mingId, hongId, gangId).forEach(id -> admins.verify(admin, id));

        long courseId = courses.create(teacher, new CreateCourseCommand("CS2001", "数据结构", "2026-秋"));
        courses.join(ta, courseId);
        courses.assignRole(teacher, courseId, taId, CourseRole.TA);
        List.of(ming, hong, gang).forEach(s -> courses.join(s, courseId));
        long course2 = courses.create(teacher, new CreateCourseCommand("CS2002", "操作系统", "2026-秋"));
        List.of(ming, gang).forEach(s -> courses.join(s, course2));

        long q1 = questions.post(ming, new PostQuestionCommand(courseId, "红黑树插入新节点后为什么必须旋转？",
                """
                课上讲到红黑树插入后要做变色和旋转，我理解变色是为了维持“红节点不能相邻”，
                但是为什么某些情况下仅靠变色不够、一定要旋转？有没有一个直观的解释方式？

                ```java
                void insertFixup(Node z) { /* ... */ }
                ```
                """, List.of("数据结构", "红黑树")));

        long a1 = answers.submit(hong, q1, """
                关键在于**黑高**这个不变量：变色只能在局部交换红黑属性，不能改变某条路径上的黑节点个数分布；
                当“父节点与叔节点”颜色不同（叔节点为黑）时，单纯变色会破坏黑高平衡，只能通过旋转把子树结构改成
                可以合法变色的形态。可以这样记：**叔红变色、叔黑旋转**。
                """);
        answers.submit(teacher, q1, """
                补充一个动手的办法：用 5、3、7、1、2 这个序列手工插入一遍，
                在每一步画出树并标注黑高，你会看到第 5 个元素插入时不旋转必然出现两个相邻红节点。
                """);

        votes.cast(gang, TargetType.ANSWER, a1, 1);
        votes.cast(ming, TargetType.ANSWER, a1, 1);
        votes.cast(gang, TargetType.QUESTION, q1, 1);
        answers.endorse(teacher, a1);
        answers.accept(ming, q1, a1);
        comments.post(gang, new PostCommentCommand(TargetType.ANSWER, a1, null, "@小红 “叔红变色、叔黑旋转”这个口诀太好记了，谢谢！"));

        long q2 = questions.post(gang, new PostQuestionCommand(courseId,
                "Spring Boot 中 @Transactional 为什么在同类方法调用时会失效？",
                """
                我在 Service 里写了 `public void a() { b(); }`，其中 `b()` 上标了 `@Transactional`，
                但是抛异常后数据并没有回滚。换成从另一个 Bean 调用 `b()` 就正常了，这是为什么？
                """, List.of("java", "spring-boot", "事务")));
        bounties.open(teacher, q2, 50, 7);

        long q3 = questions.post(hong, new PostQuestionCommand(courseId, "MySQL 的 ngram 全文索引是如何支持中文检索的？",
                """
                默认的全文索引按空格分词，对中文几乎无效。课程项目里用到了 `WITH PARSER ngram`，
                想知道它的分词粒度 `ngram_token_size` 如何影响检索效果和索引体积？
                """, List.of("mysql", "全文检索")));

        long a2 = answers.submit(ming, q2, """
                `a()` 里调用 `b()` 是同一个对象内部的方法调用，不经过 Spring 的代理对象，所以
                `@Transactional` 不会生效。可以把 `b()` 放到另一个 Bean，或者注入自身的代理后再调用。
                """);
        answers.submit(ming, q3, """
                `ngram_token_size` 决定切分出的连续字符长度，值越大索引越大但短语召回通常更稳；
                中文检索还可以配合 `BOOLEAN MODE` 控制关键词组合。
                """);

        long q4 = questions.post(ming, new PostQuestionCommand(courseId, "Java HashMap 扩容时为什么会出现链表转红黑树？",
                """
                HashMap 的桶里元素变多后查询会变慢。为什么是在链表长度达到 8、容量达到 64 之后转红黑树？
                如果只扩容而不转树，查询复杂度会怎么变化？
                """, List.of("java", "数据结构", "性能")));
        long a4 = answers.submit(gang, q4, """
                链表在桶内冲突严重时查找会退化成 O(n)。长度达到 8 时转红黑树，把最坏查找降到 O(log n)；
                容量不足 64 时优先扩容，避免过早树化带来的空间开销。
                """);

        long q5 = questions.post(gang, new PostQuestionCommand(courseId, "线程池的核心参数和拒绝策略应该怎么选？",
                """
                实际项目里线程池参数拍脑袋设置很容易出问题。核心线程数、最大线程数、队列和拒绝策略之间
                应该按什么顺序考虑？CPU 密集和 IO 密集场景有什么不同？
                """, List.of("java", "并发", "线程池")));
        long a5 = answers.submit(ming, q5, """
                先判断任务类型：CPU 密集通常核心数附近，IO 密集可适当放大；队列会改变实际并发行为。
                拒绝策略要结合业务：能否丢弃、能否降级、是否需要调用方自己执行。
                """);

        long q6 = questions.post(ming, new PostQuestionCommand(courseId, "Spring Bean 的生命周期有哪些关键扩展点？",
                """
                想系统理解 Spring Bean 从实例化到销毁的过程。BeanPostProcessor、InitializingBean、
                @PostConstruct 和 DisposableBean 分别发生在哪个阶段？
                """, List.of("java", "spring-boot", "bean")));
        answers.submit(gang, q6, """
                大致是实例化、属性填充、BeanPostProcessor 前置处理、初始化（@PostConstruct / InitializingBean）、
                后置处理，最后在容器关闭时执行销毁回调。
                """);

        long q7 = questions.post(gang, new PostQuestionCommand(courseId, "JVM 垃圾回收器 G1 和 ZGC 的区别是什么？",
                """
                面试和项目选型都会被问到 G1 与 ZGC。它们分别适合多大的堆、关注什么指标？
                G1 的区域化回收和 ZGC 的并发标记/移动有什么取舍？
                """, List.of("java", "jvm", "垃圾回收")));
        answers.submit(ming, q7, """
                G1 把堆分成大小固定的 Region，按回收价值优先收集，停顿更可控；ZGC 更追求极低停顿，
                适合大堆和对延迟敏感的场景，但也会消耗更多 CPU/内存资源。
                """);

        long q8 = questions.post(ming, new PostQuestionCommand(courseId, "MySQL 联合索引的最左前缀原则怎么理解？",
                """
                建了 `(a, b, c)` 的联合索引，为什么 `WHERE b = ?` 用不上，而 `WHERE a = ? ORDER BY b` 可以？
                范围查询出现在中间列时又会怎样？
                """, List.of("mysql", "数据库", "索引")));
        answers.submit(teacher, q8, """
                联合索引按 a、b、c 的顺序组织，必须从最左列开始连续匹配才能用索引定位；
                范围查询会让其后的列无法继续用于索引排序，需要结合执行计划确认。
                """);

        long q9 = questions.post(gang, new PostQuestionCommand(courseId, "Redis 缓存穿透、击穿、雪崩分别怎么处理？",
                """
                三个概念经常混在一起。缓存穿透、缓存击穿和缓存雪崩分别对应什么场景？
                布隆过滤器、互斥锁、逻辑过期和随机 TTL 各自应该用在哪里？
                """, List.of("redis", "缓存", "数据库")));
        answers.submit(ming, q9, """
                穿透是查不存在的数据，可用空值缓存或布隆过滤器；击穿是热点 key 过期，可用互斥锁或逻辑过期；
                雪崩是大量 key 同时失效，用随机 TTL、限流、熔断和预热分散压力。
                """);

        long q10 = questions.post(ming, new PostQuestionCommand(courseId, "Git rebase 和 merge 应该怎么选择？",
                """
                团队协作时有人说不要用 rebase，有人说必须用 rebase 保持线性历史。
                公共分支、个人分支和已推送的提交分别应该怎么处理？
                """, List.of("git", "协作")));
        answers.submit(gang, q10, """
                公共分支用 merge 保留真实历史，个人未共享的提交可以 rebase 整理；
                已经推送并被别人使用的分支不要重写历史，避免队友后续合并冲突。
                """);

        long q11 = questions.post(gang, new PostQuestionCommand(courseId, "REST API 如何设计幂等的写操作？",
                """
                用户重复点击或网络重试时，创建订单/发布问题这类写操作可能被提交多次。
                幂等键、唯一约束和状态机分别应该放在哪一层？
                """, List.of("rest", "spring-boot", "接口")));
        answers.submit(ming, q11, """
                请求带幂等键，服务端用唯一约束或幂等表记录处理结果；重复请求返回同一结果，
                而不是再次写数据。状态机可以兜住不合法的重复状态迁移。
                """);

        long q12 = questions.post(ming, new PostQuestionCommand(courseId, "JUnit 5 参数化测试怎么组织边界用例？",
                """
                想给一个校验方法写参数化测试，覆盖空值、上下界和超过上限的输入。
                @ParameterizedTest、@ValueSource 和 @CsvSource 怎么组合更清晰？
                """, List.of("java", "测试", "junit")));
        answers.submit(gang, q12, """
                把输入和预期结果做成参数表，用 @ParameterizedTest 配合 @CsvSource 或 @MethodSource；
                边界值单独列出，测试名里写清楚场景，失败时更容易定位。
                """);

        long q13 = questions.post(gang, new PostQuestionCommand(courseId, "React useEffect 的依赖数组为什么容易写错？",
                """
                组件里用了 useEffect 请求数据，依赖数组漏写变量会拿到旧值，写多了又会反复执行。
                依赖数组和闭包、useCallback/useMemo 之间是什么关系？
                """, List.of("react", "前端", "hooks")));
        answers.submit(teacher, q13, """
                依赖数组决定 effect 何时重新执行，漏依赖会读到旧闭包；对象/函数每次渲染都新建也会触发重复执行，
                必要时用 useCallback 或 useMemo 稳定引用，同时不要用空数组掩盖真实依赖。
                """);

        long q14 = questions.post(ming, new PostQuestionCommand(courseId, "CSS 中 Grid 和 Flexbox 各自适合什么布局？",
                """
                页面既有顶部导航、三栏内容，也有卡片内部的图标和文字对齐。
                哪些场景用 Flexbox，哪些场景用 Grid？混用时如何避免布局失控？
                """, List.of("css", "前端", "布局")));
        answers.submit(ta, q14, """
                Flexbox 更适合一维排列与对齐，Grid 更适合二维行列和固定区域布局；
                卡片内部常用 Flex，页面骨架用 Grid，先定主容器再处理局部对齐。
                """);

        long q15 = questions.post(gang, new PostQuestionCommand(course2, "操作系统的进程调度算法有哪些取舍？",
                """
                先来先服务、时间片轮转、优先级调度分别会带来什么问题？
                交互式系统和批处理系统在调度目标上有什么不同？
                """, List.of("操作系统", "调度")));
        answers.submit(ming, q15, """
                先来先服务简单但平均等待可能很长；时间片轮转让交互响应更公平；优先级调度要防止低优先级饥饿。
                交互系统更关注响应时间，批处理更关注吞吐。
                """);

        long q16 = questions.post(ming, new PostQuestionCommand(course2, "虚拟内存的页面置换算法分别有什么优缺点？",
                """
                OPT、FIFO、LRU 和时钟算法是常见页面置换策略。
                哪些算法理论上最优但不可实现？FIFO 为什么可能出现 Belady 异常？
                """, List.of("操作系统", "内存", "虚拟内存")));
        answers.submit(gang, q16, """
                OPT 需要预知未来所以不可实现，LRU 利用局部性但实现开销高；FIFO 简单但可能产生 Belady 异常；
                时钟算法用访问位近似 LRU，兼顾实现成本。
                """);

        long q17 = questions.post(gang, new PostQuestionCommand(course2, "死锁产生的四个必要条件是什么？",
                """
                课程里讲死锁要同时满足四个必要条件。分别是哪四个？
                实际系统可以通过破坏哪一个条件来预防死锁？
                """, List.of("操作系统", "并发", "死锁")));
        answers.submit(teacher, q17, """
                互斥、占有并等待、非抢占和循环等待。破坏任意一个条件都可以预防死锁：
                比如一次性申请全部资源破坏占有并等待，或给资源编号破坏循环等待。
                """);

        long q18 = questions.post(ming, new PostQuestionCommand(course2, "TCP 三次握手和四次挥手为什么不能省略？",
                """
                TCP 建立连接为什么需要三次握手而不是两次？关闭连接时为什么需要四次挥手？
                哪些步骤可以合并，哪些不能？
                """, List.of("网络", "tcp", "协议")));
        answers.submit(ming, q18, """
                三次握手确认双方收发能力并同步初始序列号，避免旧连接请求造成错误连接；
                四次挥手是因为 TCP 全双工，两个方向需要分别确认关闭，被动方还有数据要发时可以延后发送 FIN。
                """);

        long q19 = questions.post(gang, new PostQuestionCommand(course2, "HTTP 缓存的强缓存和协商缓存怎么配合？",
                """
                静态资源如何尽量命中浏览器缓存，更新后又能及时失效？
                Cache-Control、ETag 和 Last-Modified 分别负责哪一段？
                """, List.of("网络", "http", "缓存")));
        answers.submit(gang, q19, """
                强缓存命中时不发请求，由 Cache-Control/Expires 控制；过期后带 ETag 或 If-Modified-Since
                发起协商缓存，服务端返回 304 表示可以继续复用，更新资源时换版本或哈希文件名。
                """);

        long q20 = questions.post(ming, new PostQuestionCommand(course2, "Docker 容器隔离依赖哪些 Linux 内核机制？",
                """
                容器和虚拟机都提供隔离，但实现边界不同。
                namespace、cgroups 和联合文件系统分别解决哪类隔离问题？容器共享内核意味着什么？
                """, List.of("docker", "linux", "容器")));
        answers.submit(ta, q20, """
                namespace 隔离进程/网络/挂载等视图，cgroups 限制 CPU/内存等资源，联合文件系统提供分层镜像；
                容器共享宿主机内核，因此隔离边界比虚拟机弱，需要配合权限和 seccomp 等措施。
                """);

        // 4 个问题有已采纳答案（q1 基线 + q2/q4/q5）；q2/q4 的悬赏结算为 AWARDED，
        // q9/q16 保留 OPEN，确保“仅看悬赏”有 2 条可演示结果。
        // 新问题不新增小红（2023002）的被投票 / 被采纳记录。
        bounties.open(teacher, q4, 30, 7);
        bounties.open(teacher, q9, 30, 7);
        bounties.open(teacher, q16, 30, 7);
        answers.accept(gang, q2, a2);
        answers.accept(ming, q4, a4);
        answers.accept(gang, q5, a5);

        comments.post(gang, new PostCommentCommand(TargetType.ANSWER, a4, null,
                "@小明 这个解释很清楚，尤其是树化和扩容的边界条件，谢谢！"));
        comments.post(ming, new PostCommentCommand(TargetType.ANSWER, a5, null,
                "@小刚 线程池参数这段我准备在演示时讲，谢谢！"));

        log.info("演示数据初始化完成：2 门课程、20 个问题、6 个账号；管理员 admin01 / 教师 T2001 / 助教 TA3001 / 学生 2023001-2023003，密码 {}", PASSWORD);
    }
}
