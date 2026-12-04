package com.datamask.service;

import com.datamask.domain.vo.resp.SyncTaskVO;
import com.datamask.dto.SyncTaskDTO;

import java.util.List;

/**
 * 实时同步任务 CRUD 与启停。
 */
public interface SyncTaskService {

    List<SyncTaskVO> list();

    SyncTaskVO create(SyncTaskDTO dto);

    SyncTaskVO update(String id, SyncTaskDTO dto);

    void delete(String id);

    SyncTaskVO start(String id);

    SyncTaskVO stop(String id);
}