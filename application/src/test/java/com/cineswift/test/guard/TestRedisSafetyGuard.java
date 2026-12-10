package com.cineswift.test.guard;

import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.PriorityOrdered;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.stereotype.Component;

/**
 * BeanPostProcessor safety guard enforcing that every RedisConnectionFactory bean in the test
 * ApplicationContext targets isolated Redis DB 1 and never Redis DB 0.
 */
@Component
public class TestRedisSafetyGuard implements BeanPostProcessor, PriorityOrdered {

    static final int REQUIRED_TEST_REDIS_DATABASE = 1;

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }

    @Override
    public Object postProcessBeforeInitialization(Object bean, String beanName) throws BeansException {
        if (bean instanceof RedisConnectionFactory connectionFactory) {
            validateConnectionFactory(connectionFactory, beanName);
        }
        return bean;
    }

    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) throws BeansException {
        if (bean instanceof RedisConnectionFactory connectionFactory) {
            validateConnectionFactory(connectionFactory, beanName);
        }
        return bean;
    }

    public static void validateConnectionFactory(RedisConnectionFactory connectionFactory, String sourceName) {
        if (connectionFactory == null) {
            throw new IllegalStateException(
                    "Refusing test context startup: RedisConnectionFactory '" + sourceName + "' is null."
            );
        }
        if (!(connectionFactory instanceof LettuceConnectionFactory lettuceFactory)) {
            throw new IllegalStateException(
                    "Refusing test context startup: unverified RedisConnectionFactory type '"
                            + connectionFactory.getClass().getName() + "' for bean '" + sourceName
                            + "'. Expected LettuceConnectionFactory targeting Redis DB " + REQUIRED_TEST_REDIS_DATABASE + "."
            );
        }
        int databaseIndex = lettuceFactory.getDatabase();
        if (databaseIndex == 0) {
            throw new IllegalStateException(
                    "Refusing test context startup: RedisConnectionFactory '" + sourceName
                            + "' targets Redis DB 0 (historical baseline DB). Configure spring.data.redis.database="
                            + REQUIRED_TEST_REDIS_DATABASE + "."
            );
        }
        if (databaseIndex != REQUIRED_TEST_REDIS_DATABASE) {
            throw new IllegalStateException(
                    "Refusing test context startup: RedisConnectionFactory '" + sourceName
                            + "' targets Redis DB " + databaseIndex + ", but tests must use isolated Redis DB "
                            + REQUIRED_TEST_REDIS_DATABASE + "."
            );
        }
    }
}
