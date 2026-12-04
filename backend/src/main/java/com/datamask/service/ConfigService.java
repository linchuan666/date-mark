package com.datamask.service;

import com.datamask.domain.vo.resp.PerformanceConfigVO;
import com.datamask.dto.PerformanceConfigDTO;

/**
 * 系统配置读取与更新。
 * <p>配置存放在 sys_config 表；任务执行时实时读取，修改后对下一次任务生效。</p>
 */
public interface ConfigService {

    String KEY_PARALLELISM = "mask.target-parallelism";
    String KEY_BATCH_SIZE = "mask.batch-size";
    String KEY_INDEX_MODE = "mask.target-index-mode";

    int getInt(String key, int defaultValue);

    String getString(String key, String defaultValue);

    PerformanceConfigVO getPerformance();

    PerformanceConfigVO updatePerformance(PerformanceConfigDTO dto);
}