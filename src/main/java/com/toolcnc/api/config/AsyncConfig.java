package com.toolcnc.api.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.RejectedExecutionHandler;
import java.util.concurrent.ThreadPoolExecutor;

@Configuration
@EnableAsync
@Slf4j
public class AsyncConfig {

    public static final String PASSWORD_RESET_EXECUTOR = "passwordResetExecutor";

    private static final int CORE_POOL_SIZE = 2;
    private static final int MAX_POOL_SIZE = 4;
    private static final int QUEUE_CAPACITY = 50;
    private static final String THREAD_NAME_PREFIX = "password-reset-";

    /**
     * Bounded on purpose: the endpoint is public, so an attacker must not be able to grow
     * threads or the queue without limit (and every task makes one outbound HTTP call).
     */
    @Bean(name = PASSWORD_RESET_EXECUTOR)
    public ThreadPoolTaskExecutor passwordResetExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(CORE_POOL_SIZE);
        executor.setMaxPoolSize(MAX_POOL_SIZE);
        executor.setQueueCapacity(QUEUE_CAPACITY);
        executor.setThreadNamePrefix(THREAD_NAME_PREFIX);
        executor.setRejectedExecutionHandler(new DropAndLogPolicy());
        return executor;
    }

    /**
     * When the queue is full the request is dropped, not thrown back to the caller: the HTTP
     * response must stay identical so it cannot be used to probe the system.
     */
    static class DropAndLogPolicy implements RejectedExecutionHandler {
        @Override
        public void rejectedExecution(Runnable task, ThreadPoolExecutor executor) {
            log.warn("password-reset queue full, request dropped");
        }
    }
}
