package com.wuyu.agenteval.report.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.wuyu.agenteval.report.dto.TaskLogStatsDTO;
import com.wuyu.agenteval.report.dto.TaskMetricsLogAggregateDTO;
import com.wuyu.agenteval.report.dto.TaskMetricsTaskAggregateDTO;
import com.wuyu.agenteval.report.entity.TaskReportEntity;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;

public interface TaskReportMapper extends BaseMapper<TaskReportEntity> {

    @Select("SELECT * FROM task_report WHERE task_id = #{taskId} AND deleted = 0 LIMIT 1")
    TaskReportEntity findByTaskId(@Param("taskId") Long taskId);

    @Select("SELECT * FROM task_report WHERE task_id = #{taskId} AND user_id = #{userId} AND deleted = 0 LIMIT 1")
    TaskReportEntity findByTaskIdAndUserId(@Param("taskId") Long taskId, @Param("userId") Long userId);

    @Select({
            "<script>",
            "SELECT",
            "  COALESCE(COUNT(*), 0) AS totalTasks,",
            "  COALESCE(SUM(CASE WHEN status IN ('WAITING_DISPATCH', 'DISPATCHING', 'CREATED') THEN 1 ELSE 0 END), 0) AS waitingDispatchCount,",
            "  COALESCE(SUM(CASE WHEN status = 'QUEUED' THEN 1 ELSE 0 END), 0) AS queuedCount,",
            "  COALESCE(SUM(CASE WHEN status = 'RUNNING' THEN 1 ELSE 0 END), 0) AS runningCount,",
            "  COALESCE(SUM(CASE WHEN status IN ('SUCCESS', 'SUCCEEDED') THEN 1 ELSE 0 END), 0) AS successCount,",
            "  COALESCE(SUM(CASE WHEN status IN ('FAILED', 'DEAD') THEN 1 ELSE 0 END), 0) AS failedCount,",
            "  COALESCE(SUM(CASE WHEN status = 'TIMEOUT' THEN 1 ELSE 0 END), 0) AS timeoutCount,",
            "  COALESCE(SUM(CASE WHEN status IN ('CANCELLED', 'CANCELED') THEN 1 ELSE 0 END), 0) AS cancelledCount,",
            "  COALESCE(ROUND(AVG(CASE",
            "      WHEN started_at IS NOT NULL AND finished_at IS NOT NULL",
            "      THEN TIMESTAMPDIFF(MICROSECOND, started_at, finished_at) / 1000",
            "      ELSE NULL",
            "  END)), 0) AS avgDurationMs,",
            "  COALESCE(MAX(CASE",
            "      WHEN started_at IS NOT NULL AND finished_at IS NOT NULL",
            "      THEN TIMESTAMPDIFF(MICROSECOND, started_at, finished_at) / 1000",
            "      ELSE NULL",
            "  END), 0) AS maxDurationMs,",
            "  COALESCE(MIN(CASE",
            "      WHEN started_at IS NOT NULL AND finished_at IS NOT NULL",
            "      THEN TIMESTAMPDIFF(MICROSECOND, started_at, finished_at) / 1000",
            "      ELSE NULL",
            "  END), 0) AS minDurationMs",
            "FROM agent_task",
            "WHERE deleted = 0 AND user_id = #{userId}",
            "<if test='from != null'>",
            "  AND created_at <![CDATA[>=]]> #{from}",
            "</if>",
            "<if test='to != null'>",
            "  AND created_at <![CDATA[<=]]> #{to}",
            "</if>",
            "</script>"
    })
    TaskMetricsTaskAggregateDTO aggregateTaskMetrics(
            @Param("userId") Long userId,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to
    );

    @Select({
            "<script>",
            "SELECT",
            "  COALESCE(COUNT(l.id), 0) AS totalLogCount,",
            "  COALESCE(SUM(CASE WHEN l.level = 'ERROR' THEN 1 ELSE 0 END), 0) AS errorLogCount,",
            "  COALESCE(SUM(CASE WHEN l.level = 'WARN' THEN 1 ELSE 0 END), 0) AS warnLogCount",
            "FROM agent_task t",
            "LEFT JOIN task_log l ON l.task_id = t.id AND l.deleted = 0",
            "WHERE t.deleted = 0 AND t.user_id = #{userId}",
            "<if test='from != null'>",
            "  AND t.created_at <![CDATA[>=]]> #{from}",
            "</if>",
            "<if test='to != null'>",
            "  AND t.created_at <![CDATA[<=]]> #{to}",
            "</if>",
            "</script>"
    })
    TaskMetricsLogAggregateDTO aggregateTaskLogMetrics(
            @Param("userId") Long userId,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to
    );

    @Select({
            "SELECT",
            "  COALESCE(COUNT(*), 0) AS totalLogCount,",
            "  COALESCE(SUM(CASE WHEN event_type = 'AGENT_STDOUT' THEN 1 ELSE 0 END), 0) AS stdoutCount,",
            "  COALESCE(SUM(CASE WHEN event_type = 'AGENT_STDERR' THEN 1 ELSE 0 END), 0) AS stderrCount,",
            "  COALESCE(SUM(CASE WHEN level = 'ERROR' THEN 1 ELSE 0 END), 0) AS errorCount,",
            "  COALESCE(SUM(CASE WHEN level = 'WARN' THEN 1 ELSE 0 END), 0) AS warnCount",
            "FROM task_log",
            "WHERE task_id = #{taskId} AND deleted = 0"
    })
    TaskLogStatsDTO aggregateTaskLogStats(@Param("taskId") Long taskId);

    @Select({
            "SELECT message",
            "FROM task_log",
            "WHERE task_id = #{taskId} AND deleted = 0 AND level = 'ERROR'",
            "ORDER BY id DESC",
            "LIMIT 1"
    })
    String findLastErrorMessageByTaskId(@Param("taskId") Long taskId);

    @Select({
            "SELECT message",
            "FROM task_log",
            "WHERE task_id = #{taskId} AND deleted = 0 AND event_type = 'AGENT_STARTED'",
            "ORDER BY id DESC",
            "LIMIT 1"
    })
    String findLastAgentStartedMessageByTaskId(@Param("taskId") Long taskId);
}
