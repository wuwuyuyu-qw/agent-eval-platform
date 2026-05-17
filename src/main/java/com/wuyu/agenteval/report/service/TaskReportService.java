package com.wuyu.agenteval.report.service;

import com.wuyu.agenteval.report.dto.TaskMetricsQueryDTO;
import com.wuyu.agenteval.report.vo.TaskMetricsVO;
import com.wuyu.agenteval.report.vo.TaskReportVO;

public interface TaskReportService {

    TaskReportVO getTaskReport(Long taskId);

    void generateReportForFinishedTask(Long taskId);

    TaskMetricsVO getCurrentUserMetrics(TaskMetricsQueryDTO query);
}
