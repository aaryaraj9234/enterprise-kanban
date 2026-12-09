package com.kanban.server;

import com.kanban.common.enums.Role;
import com.kanban.server.model.UserEntity;
import com.kanban.server.repository.UserRepository;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
class DatabaseMigrationIntegrationTest {

    @Autowired
    private Flyway flyway;

    @Autowired
    private UserRepository userRepository;

    @Test
    void flywayAppliesV1MigrationAndPersistsUsersWithOptimisticLocking() {
        assertTrue(flyway.info().applied().length >= 1, "Flyway V1 migration must be applied");

        UserEntity user = new UserEntity();
        user.setUsername("arch_tester");
        user.setEmail("arch_tester@example.com");
        user.setPasswordHash("$argon2id$v=19$m=16384,t=2,p=1$dummy$hash");
        user.setFullName("Architecture Tester");
        user.setSystemRole(Role.PROJECT_MANAGER);

        UserEntity saved = userRepository.saveAndFlush(user);
        assertNotNull(saved.getId());
        assertEquals(0L, saved.getVersion());

        saved.setFullName("Updated Tester");
        UserEntity updated = userRepository.saveAndFlush(saved);
        assertEquals(1L, updated.getVersion());
        assertTrue(userRepository.existsByUsernameIgnoreCase("ARCH_TESTER"));
    }
}
