package com.cineswift.test.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class TestFixtureRegistryPrototypeScopeIntegrationTest {

    @Autowired
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    @Test
    @DisplayName("ObjectProvider produces distinct prototype instances with independent collections and state")
    void prototypeScopeProducesDistinctInstances() {
        TestFixtureRegistry instance1 = registryProvider.getObject();
        TestFixtureRegistry instance2 = registryProvider.getObject();

        assertThat(instance1).isNotNull();
        assertThat(instance2).isNotNull();
        assertThat(instance1).isNotSameAs(instance2);

        // Mutating instance 1 does not affect instance 2
        instance1.registerUser(101L);
        instance1.registerTheatre(202L);
        instance1.registerRedisKey("cache:test:1");

        assertThat(instance1.hasRegisteredFixtures()).isTrue();
        assertThat(instance1.getUserIds()).containsExactly(101L);
        assertThat(instance1.getTheatreIds()).containsExactly(202L);
        assertThat(instance1.getRedisKeys()).containsExactly("cache:test:1");

        assertThat(instance2.hasRegisteredFixtures()).isFalse();
        assertThat(instance2.getUserIds()).isEmpty();
        assertThat(instance2.getTheatreIds()).isEmpty();
        assertThat(instance2.getRedisKeys()).isEmpty();

        // Teardown / completion on instance 2 does not affect instance 1
        instance2.cleanUp();
        assertThat(instance2.getState()).isEqualTo(TestFixtureRegistry.RegistryState.COMPLETED);
        assertThat(instance1.getState()).isEqualTo(TestFixtureRegistry.RegistryState.OPEN);

        // Instance 3 retrieved after cleanup is fresh and OPEN
        TestFixtureRegistry instance3 = registryProvider.getObject();
        assertThat(instance3.getState()).isEqualTo(TestFixtureRegistry.RegistryState.OPEN);
        assertThat(instance3.hasRegisteredFixtures()).isFalse();
    }
}
