package com.campusoverflow.qa.application.command;

import com.campusoverflow.identity.api.IdentityApi;
import com.campusoverflow.qa.api.event.CommentPostedEvent;
import com.campusoverflow.qa.domain.Answer;
import com.campusoverflow.qa.domain.AnswerRepository;
import com.campusoverflow.qa.domain.Comment;
import com.campusoverflow.qa.domain.CommentRepository;
import com.campusoverflow.qa.domain.Question;
import com.campusoverflow.qa.domain.QuestionRepository;
import com.campusoverflow.qa.domain.TargetType;
import com.campusoverflow.shared.domain.NotFoundException;
import com.campusoverflow.shared.event.EventIds;
import com.campusoverflow.shared.event.IntegrationEventPublisher;
import com.campusoverflow.shared.security.Actor;
import java.time.Clock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 用例：评论与二级回复。评论中的 @昵称 由 Discovery 解析并发送提醒。 */
@Service
public class CommentService {

    private final CommentRepository comments;
    private final QuestionRepository questions;
    private final AnswerRepository answers;
    private final IdentityApi identity;
    private final IntegrationEventPublisher events;
    private final Clock clock;

    public CommentService(CommentRepository comments, QuestionRepository questions, AnswerRepository answers,
                          IdentityApi identity, IntegrationEventPublisher events, Clock clock) {
        this.comments = comments;
        this.questions = questions;
        this.answers = answers;
        this.identity = identity;
        this.events = events;
        this.clock = clock;
    }

    /**
     * 发表评论或二级回复。业务校验（正文 2–600 字、只能回复顶层评论、父子须挂同一对象）全在领域层，
     * 这里只解析问题 id（评论总是挂在问题下，即使目标是一条回答）并发出站事件。
     *
     * <p><b>父评论已删除时同样返回 404 {@code QA-1018}</b>，与 {@link #delete} 的
     * {@code filter(c -> !c.deleted())} 对称。否则父评论被软删后仍能发出二级回复，
     * 而读模型 {@code JdbcQaReadModel.findComments} 的 {@code deleted_at IS NULL} 会把父评论
     * 过滤掉，这条回复就变成没有父节点的孤儿——页面是平铺渲染的，会显示成一条无主的顶层评论。
     * 「页面加载后、提交前父评论被别人删掉」是真实可达的竞态，不是纯理论问题。
     */
    @Transactional
    public long post(Actor actor, PostCommentCommand cmd) {
        long questionId = resolveQuestionId(cmd);

        Comment parent = cmd.parentId() == null ? null
                : comments.findById(cmd.parentId())
                        .filter(c -> !c.deleted())
                        .orElseThrow(() -> new NotFoundException("QA-1018", "父评论不存在：" + cmd.parentId()));

        Comment comment = Comment.post(cmd.targetType(), cmd.targetId(), questionId, actor.userId(), parent,
                cmd.body(), clock.instant());
        Comment saved = comments.save(comment);

        events.publish(new CommentPostedEvent(EventIds.next(), clock.instant(), saved.id(), questionId,
                actor.userId(), cmd.body()));

        return saved.id();
    }

    /**
     * 软删除评论。权限是「评论作者本人，或该问题所属课程的教师/助教」。
     *
     * <p><b>重复删除返回 404 {@code QA-4003}</b>：靠下面这个 {@code filter(c -> !c.deleted())}
     * 把已删除的评论当成不存在，领域层的 {@code softDelete} 里不再写一遍幂等分支。
     * 依据是 {@code QA-4003} 的定义字面就包含「已删除」。
     *
     * <p><b>级联删二级回复</b>：{@code Comment.post} 限制了「只能回复顶层评论」，评论最多两层，
     * 所以父评论被删时它的直接回复一并软删，成本只有一次 {@code findByParentId}。
     * 父评论没了、回复还留着会成为孤儿数据。级联时对回复用 {@code actorManagesCourse = true}——
     * 操作人已经通过了父评论的权限校验，不该因为回复是别人写的就删不掉。
     */
    @Transactional
    public void delete(Actor actor, long commentId) {
        Comment comment = comments.findById(commentId)
                .filter(c -> !c.deleted())
                .orElseThrow(() -> new NotFoundException("QA-4003", "评论不存在或已删除：" + commentId));

        boolean canManage = identity.canManageCourse(actor.userId(), courseIdOf(comment));
        comment.softDelete(actor, canManage, clock.instant());
        comments.save(comment);

        for (Comment reply : comments.findByParentId(commentId)) {
            if (!reply.deleted()) {
                reply.softDelete(actor, true, clock.instant());
                comments.save(reply);
            }
        }
    }

    /**
     * 评论只记 {@code questionId}，课程要从问题取。
     *
     * <p>返回 {@code Long} 而不是 {@code long}：{@code Question.courseId()} 可以为 null
     * （不挂在课程下的问题），{@code IdentityApi.canManageCourse} 的第二个参数也是 {@code Long}，
     * 直接透传即可，不用自己判空。
     */
    private Long courseIdOf(Comment comment) {
        return questions.findById(comment.questionId()).map(Question::courseId).orElse(null);
    }

    private long resolveQuestionId(PostCommentCommand cmd) {
        if (cmd.targetType() == TargetType.QUESTION) {
            Question question = questions.findById(cmd.targetId())
                    .orElseThrow(() -> new NotFoundException("QA-4001", "问题不存在：" + cmd.targetId()));
            return question.id();
        }
        Answer answer = answers.findById(cmd.targetId())
                .orElseThrow(() -> new NotFoundException("QA-4002", "回答不存在：" + cmd.targetId()));
        return answer.questionId();
    }
}
