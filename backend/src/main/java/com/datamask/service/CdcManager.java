package com.datamask.service;

/**
 * CDC provider 抽象：embedded binlog 客户端或 Canal 客户端。
 * <p>由 datamask.cdc.provider=embedded|canal 选择具体实现。</p>
 */
public interface CdcManager {

    /** 重新加载运行中的同步任务并更新订阅。 */
    void reload();
}