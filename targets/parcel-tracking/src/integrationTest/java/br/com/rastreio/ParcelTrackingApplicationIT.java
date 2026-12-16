package br.com.rastreio;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class ParcelTrackingApplicationIT {

    @Autowired
    private JdbcClient jdbc;

    @Test
    void applicationStartsWithDatabase() {
        assertThat(jdbc.sql("select 1").query(Integer.class).single()).isEqualTo(1);
    }
}
