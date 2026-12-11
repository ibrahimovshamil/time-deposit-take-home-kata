package org.ikigaidigital.timedeposit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

// No spring.liquibase.contexts override: exercises the real default from application.yml.
@SpringBootTest(webEnvironment = RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class SeedDataIT {

    @Autowired
    TestRestTemplate rest;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    Environment environment;

    @AfterEach
    void removeNonSeedRows() {
        jdbc.update("DELETE FROM \"withdrawals\" WHERE \"id\" > 4");
        jdbc.update("DELETE FROM \"timeDeposits\" WHERE \"id\" > 6");
    }

    private ResponseEntity<String> get(String url) {
        HttpHeaders headers = new HttpHeaders();
        headers.setAccept(List.of(MediaType.APPLICATION_JSON));
        return rest.exchange(url, HttpMethod.GET, new HttpEntity<>(headers), String.class);
    }

    @Test
    void getReturnsTheSeededDepositsAndWithdrawals() {
        ResponseEntity<String> response = get("/time-deposits");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isEqualTo(
                "[{\"id\":1,\"planType\":\"basic\",\"balance\":1234567.00,\"openedDate\":\"2024-01-01\",\"lastInterestAppliedDate\":null,\"withdrawals\":[{\"id\":1,\"amount\":100.00,\"date\":\"2024-01-15\"},{\"id\":2,\"amount\":250.50,\"date\":\"2024-02-01\"}]},{\"id\":2,\"planType\":\"student\",\"balance\":1234567.00,\"openedDate\":\"2024-01-01\",\"lastInterestAppliedDate\":null,\"withdrawals\":[{\"id\":3,\"amount\":1000.00,\"date\":\"2024-01-20\"}]},{\"id\":3,\"planType\":\"premium\",\"balance\":1234567.00,\"openedDate\":\"2023-06-15\",\"lastInterestAppliedDate\":\"2024-01-15\",\"withdrawals\":[]},{\"id\":4,\"planType\":\"student\",\"balance\":5000.00,\"openedDate\":\"2022-06-01\",\"lastInterestAppliedDate\":null,\"withdrawals\":[]},{\"id\":5,\"planType\":\"basic\",\"balance\":1000.00,\"openedDate\":\"2024-02-01\",\"lastInterestAppliedDate\":null,\"withdrawals\":[]},{\"id\":6,\"planType\":\"gold\",\"balance\":1000.00,\"openedDate\":\"2023-01-01\",\"lastInterestAppliedDate\":null,\"withdrawals\":[{\"id\":4,\"amount\":50.00,\"date\":\"2023-06-01\"}]}]");
    }

    @Test
    void liquibaseRunsSchemaThenSeedWithSeedContextByDefault() {
        assertThat(environment.getProperty("spring.liquibase.contexts")).isEqualTo("seed");
        assertThat(jdbc.queryForList(
                "SELECT id FROM databasechangelog ORDER BY orderexecuted", String.class))
                .containsExactly("001-create-time-deposits", "002-create-withdrawals",
                        "003-index-withdrawals-time-deposit-id", "004-balance-numeric-without-scale",
                        "100-seed-time-deposits");
    }

    @Test
    void identitySequencesContinueAfterSeededIds() {
        Integer depositId = jdbc.queryForObject(
                "INSERT INTO \"timeDeposits\" (\"planType\",\"openedDate\",\"balance\") "
                        + "VALUES ('basic', DATE '2024-01-01', 1.00) RETURNING \"id\"",
                Integer.class);
        assertThat(depositId).isEqualTo(7);

        Integer withdrawalId = jdbc.queryForObject(
                "INSERT INTO \"withdrawals\" (\"timeDepositId\",\"amount\",\"date\") "
                        + "VALUES (7, 1.00, DATE '2024-01-02') RETURNING \"id\"",
                Integer.class);
        assertThat(withdrawalId).isEqualTo(5);
    }
}
