package com.cineswift;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class ApplicationTest {

    @Test
    @DisplayName("Application context loads cleanly with all bean dependencies wired")
    void contextLoads() {
        assertThat(true).isTrue();
    }
}

