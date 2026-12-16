package com.otilm.common.credential.provider.secret.dao.repository;

import com.otilm.api.model.connector.secrets.SecretType;
import com.otilm.common.credential.provider.secret.dao.entity.Secret;
import com.otilm.common.credential.provider.secret.dao.entity.SecretCompositeId;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface SecretRepository extends JpaRepository<Secret, SecretCompositeId> {

    // Every lookup is scoped by namespace (part of the id; "" is the root scope) so scopes stay isolated.

    @Query("SELECT s FROM Secret s WHERE s.id.namespace = :namespace AND s.id.name = :name AND s.id.secretType = :secretType ORDER BY s.id.version DESC")
    List<Secret> findByNamespaceAndNameAndSecretTypeOrderByVersionDesc(@Param("namespace") String namespace,
            @Param("name") String name, @Param("secretType") SecretType secretType);

    @Query("SELECT s FROM Secret s WHERE s.id.namespace = :namespace AND s.id.name = :name AND s.id.secretType = :secretType AND s.id.version = :version")
    Optional<Secret> findByNamespaceAndNameAndSecretTypeAndVersion(@Param("namespace") String namespace,
            @Param("name") String name, @Param("secretType") SecretType secretType, @Param("version") int version);

    /**
     * Locks the first version of a secret (SELECT FOR UPDATE) and returns its version number. Every update and delete
     * of the secret locks this same row, so they run one after another. Only the version is selected, so the encrypted
     * content is not read. Call with {@code PageRequest.of(0, 1)}.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s.id.version FROM Secret s WHERE s.id.namespace = :namespace AND s.id.name = :name AND s.id.secretType = :secretType ORDER BY s.id.version ASC")
    List<Integer> lockFirstVersion(@Param("namespace") String namespace, @Param("name") String name,
            @Param("secretType") SecretType secretType, Pageable pageable);

    @Query("SELECT MAX(s.id.version) FROM Secret s WHERE s.id.namespace = :namespace AND s.id.name = :name AND s.id.secretType = :secretType")
    Optional<Integer> findLatestVersion(@Param("namespace") String namespace, @Param("name") String name,
            @Param("secretType") SecretType secretType);

    @Modifying(clearAutomatically = true)
    @Query("DELETE FROM Secret s WHERE s.id.namespace = :namespace AND s.id.name = :name AND s.id.secretType = :secretType")
    long deleteByNamespaceAndNameAndSecretType(@Param("namespace") String namespace, @Param("name") String name,
            @Param("secretType") SecretType secretType);

    /** Distinct named namespaces in use (excludes the root scope ""), offered as options on the namespace attribute. */
    @Query("SELECT DISTINCT s.id.namespace FROM Secret s WHERE s.id.namespace <> '' ORDER BY s.id.namespace")
    List<String> findDistinctNamespaces();
}
