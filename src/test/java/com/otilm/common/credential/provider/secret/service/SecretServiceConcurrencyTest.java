package com.otilm.common.credential.provider.secret.service;

import com.otilm.api.exception.NotFoundException;
import com.otilm.api.model.connector.secrets.CreateSecretRequestDto;
import com.otilm.api.model.connector.secrets.SecretRequestDto;
import com.otilm.api.model.connector.secrets.SecretResponseDto;
import com.otilm.api.model.connector.secrets.SecretType;
import com.otilm.api.model.connector.secrets.UpdateSecretRequestDto;
import com.otilm.api.model.connector.secrets.content.JwtTokenSecretContent;
import com.otilm.api.model.connector.secrets.content.SecretContent;
import com.otilm.common.credential.provider.BuildInfoTestConfig;
import com.otilm.common.credential.provider.secret.dao.repository.SecretRepository;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Runs on PostgreSQL because the in-memory test database does not take row locks. */
@SpringBootTest(properties = {
        "spring.datasource.driver-class-name=org.postgresql.Driver",
        "spring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(BuildInfoTestConfig.class)
@Testcontainers(disabledWithoutDocker = true)
class SecretServiceConcurrencyTest {

    private static final String SECRET_NAME = "concurrentSecret";
    private static final int UPDATES = 8;

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18-alpine");

    @Autowired
    private SecretService secretService;

    @Autowired
    private SecretRepository secretRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void concurrentUpdatesKeepEveryVersion() throws Exception {
        createSecret();

        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(UPDATES);
        try {
            List<Future<SecretResponseDto>> results = new ArrayList<>();
            for (int i = 1; i <= UPDATES; i++) {
                UpdateSecretRequestDto updateRequest = updateRequest("token" + i);
                results.add(executor.submit(() -> {
                    start.await();
                    return secretService.updateSecret(updateRequest);
                }));
            }
            start.countDown();
            for (Future<SecretResponseDto> result : results) {
                result.get(30, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }

        SecretRequestDto contentRequest = secretRequest();
        Set<SecretContent> contents = new HashSet<>();
        for (int version = 1; version <= UPDATES + 1; version++) {
            contents.add(secretService.getSecretContent(contentRequest, String.valueOf(version)).getContent());
        }
        Assertions.assertEquals(UPDATES + 1, contents.size(), "every update must create its own version");
    }

    @Test
    void deleteWaitingForUpdateRemovesTheNewVersion() throws Exception {
        createSecret();
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<?> update = executor
                    .submit(() -> holdInTransaction(() -> secretService.updateSecret(updateRequest("token1")), locked,
                            release));
            Assertions.assertTrue(locked.await(30, TimeUnit.SECONDS), "update must take the lock");

            Future<?> delete = executor.submit(() -> {
                secretService.deleteSecret(secretRequest());
                return null;
            });
            Assertions
                    .assertThrows(TimeoutException.class, () -> delete.get(1, TimeUnit.SECONDS),
                            "delete must wait for the update");

            release.countDown();
            update.get(30, TimeUnit.SECONDS);
            delete.get(30, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }

        Assertions.assertEquals(0, secretRepository.count(), "delete must remove the version the update added");
    }

    @Test
    void updateWaitingForDeleteIsNotFound() throws Exception {
        createSecret();
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<?> delete = executor
                    .submit(() -> holdInTransaction(() -> secretService.deleteSecret(secretRequest()), locked,
                            release));
            Assertions.assertTrue(locked.await(30, TimeUnit.SECONDS), "delete must take the lock");

            Future<SecretResponseDto> update = executor
                    .submit(() -> secretService.updateSecret(updateRequest("token1")));
            Assertions
                    .assertThrows(TimeoutException.class, () -> update.get(1, TimeUnit.SECONDS),
                            "update must wait for the delete");

            release.countDown();
            delete.get(30, TimeUnit.SECONDS);
            ExecutionException failure = Assertions
                    .assertThrows(ExecutionException.class, () -> update.get(30, TimeUnit.SECONDS));
            Assertions.assertInstanceOf(NotFoundException.class, failure.getCause());
        } finally {
            executor.shutdownNow();
        }

        Assertions.assertEquals(0, secretRepository.count(), "the update must not recreate the deleted secret");
    }

    private void createSecret() throws Exception {
        secretRepository.deleteAll();
        CreateSecretRequestDto createRequest = new CreateSecretRequestDto();
        createRequest.setName(SECRET_NAME);
        createRequest.setSecret(new JwtTokenSecretContent("token0"));
        secretService.createSecret(createRequest);
    }

    private static UpdateSecretRequestDto updateRequest(String token) {
        UpdateSecretRequestDto request = new UpdateSecretRequestDto();
        request.setName(SECRET_NAME);
        request.setSecret(new JwtTokenSecretContent(token));
        return request;
    }

    private static SecretRequestDto secretRequest() {
        SecretRequestDto request = new SecretRequestDto();
        request.setName(SECRET_NAME);
        request.setType(SecretType.JWT_TOKEN);
        return request;
    }

    /** Runs the step in a transaction and keeps the transaction, with its row lock, open until released. */
    private Void holdInTransaction(TransactionStep step, CountDownLatch locked, CountDownLatch release) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            try {
                step.run();
                locked.countDown();
                if (!release.await(30, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("The transaction was not released");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        return null;
    }

    @FunctionalInterface
    private interface TransactionStep {
        void run() throws Exception;
    }
}
