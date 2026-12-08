package com.indianmealplanner.common.http;

import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;

/**
 * Executes external HTTP calls with bounded exponential backoff on 429 rate limits, 5xx errors, and timeouts.
 */
@Component
public class HttpRetryExecutor {

    private static final Logger log = LoggerFactory.getLogger(HttpRetryExecutor.class);

    public <T> T executeWithRetry(
            String operationName,
            int maxRetries,
            long initialBackoffMs,
            Supplier<T> call) {
        int attempts = Math.max(1, maxRetries + 1);
        long delayMs = Math.max(10L, initialBackoffMs);
        RuntimeException lastException = null;

        for (int attempt = 1; attempt <= attempts; attempt++) {
            try {
                return call.get();
            } catch (HttpClientErrorException ex) {
                if (!isRetryableStatus(ex.getStatusCode()) || attempt == attempts) {
                    throw ex;
                }
                lastException = ex;
            } catch (HttpServerErrorException | ResourceAccessException ex) {
                if (attempt == attempts) {
                    throw ex;
                }
                lastException = ex;
            }

            log.warn(
                    "{} failed (attempt {}/{}), retrying in {} ms: {}",
                    operationName,
                    attempt,
                    attempts,
                    delayMs,
                    lastException.getMessage());
            sleepQuietly(delayMs);
            delayMs = Math.min(delayMs * 2L, 10_000L);
        }

        throw lastException != null ? lastException : new IllegalStateException("Retry loop exhausted");
    }

    private static boolean isRetryableStatus(HttpStatusCode status) {
        return status.value() == 429 || status.is5xxServerError();
    }

    protected void sleepQuietly(long delayMs) {
        try {
            Thread.sleep(delayMs);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Retry backoff interrupted", ex);
        }
    }
}

