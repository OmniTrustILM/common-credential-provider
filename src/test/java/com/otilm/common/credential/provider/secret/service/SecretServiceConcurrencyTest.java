package com.otilm.common.credential.provider.secret.service;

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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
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

    @Test
    void concurrentUpdatesKeepEveryVersion() throws Exception {
        secretRepository.deleteAll();
        CreateSecretRequestDto createRequest = new CreateSecretRequestDto();
        createRequest.setName(SECRET_NAME);
        createRequest.setSecret(new JwtTokenSecretContent("token0"));
        secretService.createSecret(createRequest);

        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(UPDATES);
        try {
            List<Future<SecretResponseDto>> results = new ArrayList<>();
            for (int i = 1; i <= UPDATES; i++) {
                UpdateSecretRequestDto updateRequest = new UpdateSecretRequestDto();
                updateRequest.setName(SECRET_NAME);
                updateRequest.setSecret(new JwtTokenSecretContent("token" + i));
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

        SecretRequestDto contentRequest = new SecretRequestDto();
        contentRequest.setName(SECRET_NAME);
        contentRequest.setType(SecretType.JWT_TOKEN);
        Set<SecretContent> contents = new HashSet<>();
        for (int version = 1; version <= UPDATES + 1; version++) {
            contents.add(secretService.getSecretContent(contentRequest, String.valueOf(version)).getContent());
        }
        Assertions.assertEquals(UPDATES + 1, contents.size(), "every update must create its own version");
    }
}
