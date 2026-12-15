package com.campusoverflow.qa.infrastructure.query;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;

/**
 * 读模型的 SQL 契约测试（T5-07 / PB-15）。
 *
 * <p><b>为什么断言 SQL 文本而不是查数据：</b>{@code co-qa-infrastructure} 没有测试库（全仓无 H2、
 * 无 Testcontainers 的 test 依赖），起一个真库只为了验一条 {@code WHERE} 的成本远超收益。
 * 而「删掉的评论还能被查出来」这个 bug 的根因<b>只可能</b>是 SQL 少了 {@code deleted_at IS NULL}
 * ——业务代码不参与这条查询。所以把 SQL 钉住，就钉住了这个回归点。
 *
 * <p>同时断言：过滤条件挂在 {@code question_id} 之后，且没有误把 {@code qa_question} 的
 * {@code deleted_at} 条件抄过来（两张表都有这个列名，抄错不报错但语义完全不同）。
 */
class JdbcQaReadModelTest {

    private NamedParameterJdbcTemplate jdbc;
    private JdbcQaReadModel readModel;

    @BeforeEach
    void setUp() {
        jdbc = mock(NamedParameterJdbcTemplate.class);
        readModel = new JdbcQaReadModel(jdbc);
    }

    @SuppressWarnings("unchecked")
    private String captureFindCommentsSql(long questionId) {
        when(jdbc.query(anyString(), any(SqlParameterSource.class), any(RowMapper.class)))
                .thenReturn(List.of());

        readModel.findComments(questionId);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).query(sql.capture(), any(SqlParameterSource.class), any(RowMapper.class));
        return sql.getValue();
    }

    @Test
    @DisplayName("查评论的 SQL 必须过滤 deleted_at IS NULL，否则删掉的评论还会显示")
    void findCommentsFiltersSoftDeleted() {
        String sql = captureFindCommentsSql(10L);

        assertThat(sql).contains("deleted_at IS NULL");
        assertThat(sql).contains("FROM qa_comment");
        assertThat(sql).contains("question_id = :qid");
    }

    @Test
    @DisplayName("过滤条件必须挂在 question_id 之后，且作用在同一张表上")
    void findCommentsKeepsFilterOnCommentTable() {
        String sql = captureFindCommentsSql(10L);

        int fromComment = sql.indexOf("FROM qa_comment");
        int questionFilter = sql.indexOf("question_id = :qid");
        int deletedFilter = sql.indexOf("deleted_at IS NULL");

        assertThat(fromComment).isGreaterThan(-1);
        assertThat(questionFilter).isGreaterThan(fromComment);
        assertThat(deletedFilter).isGreaterThan(questionFilter);
        // 只有一张表参与，不存在 JOIN 把条件挂到别的表上
        assertThat(sql).doesNotContain("JOIN");
    }

    @Test
    @DisplayName("排序稳定：created_at, id，便于前端按时间线渲染")
    void findCommentsOrdersDeterministically() {
        String sql = captureFindCommentsSql(10L);

        assertThat(sql).contains("ORDER BY created_at, id");
    }

    @Test
    @DisplayName("查询参数用命名参数 :qid，不拼字符串")
    void findCommentsUsesNamedParameter() {
        when(jdbc.query(anyString(), any(SqlParameterSource.class), any(RowMapper.class)))
                .thenReturn(List.of());

        readModel.findComments(42L);

        ArgumentCaptor<SqlParameterSource> params = ArgumentCaptor.forClass(SqlParameterSource.class);
        verify(jdbc).query(anyString(), params.capture(), any(RowMapper.class));
        assertThat(params.getValue().getValue("qid")).isEqualTo(42L);
    }
}
