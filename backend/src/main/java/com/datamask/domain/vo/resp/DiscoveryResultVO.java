package com.datamask.domain.vo.resp;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 发现任务执行结果（items + summary），与前端 getDiscoveryResult 的返回结构对齐。
 */
@Data
public class DiscoveryResultVO {

    private List<DiscoveryHitVO> items = new ArrayList<>();

    private DiscoverySummaryVO summary;
}
