package com.datamask.service;

/**
 * 实时同步 CDC 管理器。
 * <p>当前唯一实现为 {@link CanalClientManager}，由 Canal Server 消费 MySQL binlog。</p>
 */
public interface CdcManager {

    /** 重新加载运行中的同步任务并更新订阅。 */
    void reload();
}