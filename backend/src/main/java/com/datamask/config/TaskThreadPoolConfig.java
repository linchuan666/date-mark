package com.datamask.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * 线程池配置。
 *
 * <p>供脱敏/发现等异步任务使用。注意：不要用 {@code Executors.newFixedThreadPool} 之类工厂方法，
 * 它们内部使用无界队列，任务堆积会导致 OOM；这里显式指定有界队列 + 拒绝策略。</p>
 */
@Configuration
public class TaskThreadPoolConfig {

    /**
     * 脱敏任务专用线程池。
     * <ul>
     *   <li>核心线程 5，最大 10；</li>
     *   <li>有界队列 200，防止任务无限堆积；</li>
     *   <li>队列满时由提交线程自己执行（CallerRunsPolicy），不丢任务、不抛异常；</li>
     *   <li>线程统一命名 mask- 前缀，便于日志排查。</li>
     * </ul>
     */
    @Bean("maskExecutor")
    public ThreadPoolTaskExecutor maskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(5);
        executor.setMaxPoolSize(10);
        executor.setQueueCapacity(200);
        executor.setKeepAliveSeconds(60);
        executor.setThreadNamePrefix("mask-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.initialize();
        return executor;
    }

    /**
     * 精确行数统计专用线程池。
     * <p>与脱敏线程池隔离，避免 COUNT(*) 阻塞脱敏任务；队列满时直接拒绝，
     * 由调用方提示“统计任务过多”，而不是把长查询压到 HTTP 线程上执行。</p>
     */
    @Bean("countExecutor")
    public ThreadPoolTaskExecutor countExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(20);
        executor.setKeepAliveSeconds(60);
        executor.setThreadNamePrefix("count-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.initialize();
        return executor;
    }

    /**
     * target 模式并行 worker 的全局许可。
     * <p>多个脱敏任务同时运行时，所有任务的 worker 总数也不会超过该值，
     * 避免把数据库连接数/CPU 打满。默认 4。</p>
     */
    @Bean("maskParallelSemaphore")
    public Semaphore maskParallelSemaphore(
            @Value("${datamask.mask.target-parallelism-max:4}") int max) {
        return new Semaphore(Math.max(1, max), true);
    }
}
