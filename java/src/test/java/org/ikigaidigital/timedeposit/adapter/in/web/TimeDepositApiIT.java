package org.ikigaidigital.timedeposit.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.ikigaidigital.timedeposit.TestcontainersConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest(webEnvironment = RANDOM_PORT, properties = "spring.liquibase.contexts=test")
@Import(TestcontainersConfiguration.class)
class TimeDepositApiIT {

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedClockConfig {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(Instant.parse("2025-06-30T12:00:00Z"), ZoneOffset.UTC);
        }
    }

    private static final String LIST = "/time-deposits";
    private static final String UPDATE = "/time-deposits/balance-updates";

    @Autowired
    TestRestTemplate rest;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    @Qualifier("clock")
    Clock applicationClock;

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM \"withdrawals\"");
        jdbc.update("DELETE FROM \"timeDeposits\"");
    }

    private void deposit(int id, String plan, String opened, String last, String balance) {
        jdbc.update("INSERT INTO \"timeDeposits\" (\"id\",\"planType\",\"openedDate\","
                        + "\"lastInterestAppliedDate\",\"balance\") VALUES (?,?,?,?,?)",
                id, plan, LocalDate.parse(opened), last == null ? null : LocalDate.parse(last),
                new BigDecimal(balance));
    }

    private void withdrawal(int id, int depositId, String amount, String date) {
        jdbc.update("INSERT INTO \"withdrawals\" (\"id\",\"timeDepositId\",\"amount\",\"date\")"
                        + " VALUES (?,?,?,?)",
                id, depositId, new BigDecimal(amount), LocalDate.parse(date));
    }

    private ResponseEntity<String> exchange(HttpMethod method, String url) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE);
        return rest.exchange(url, method, new HttpEntity<>(headers), String.class);
    }

    @Test
    void getReturnsAllDepositsWithExactFieldsInIdOrderAndBalanceRoundedHalfUpToCents() {
        deposit(2, "premium", "2023-06-15", "2024-01-31", "1234567.00");
        deposit(1, "basic", "2024-01-01", null, "1000.8299999999999");
        withdrawal(10, 1, "100.00", "2024-03-01");
        withdrawal(12, 1, "5.00", "2024-02-01");
        withdrawal(11, 1, "10.00", "2024-02-01");

        ResponseEntity<String> response = exchange(HttpMethod.GET, LIST);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_JSON)).isTrue();
        assertThat(response.getBody()).isEqualTo(
                "[{\"id\":1,\"planType\":\"basic\",\"balance\":1000.83,\"openedDate\":\"2024-01-01\",\"lastInterestAppliedDate\":null,\"withdrawals\":[{\"id\":11,\"amount\":10.00,\"date\":\"2024-02-01\"},{\"id\":12,\"amount\":5.00,\"date\":\"2024-02-01\"},{\"id\":10,\"amount\":100.00,\"date\":\"2024-03-01\"}]},"
                        + "{\"id\":2,\"planType\":\"premium\",\"balance\":1234567.00,\"openedDate\":\"2023-06-15\",\"lastInterestAppliedDate\":\"2024-01-31\",\"withdrawals\":[]}]");
    }

    @Test
    void postWithAsOfDateAppliesOneMonthReturnsAndPersists() {
        deposit(1, "basic", "2024-01-01", null, "1234567.00");
        withdrawal(10, 1, "100.00", "2024-01-15");
        deposit(2, "premium", "2024-01-01", null, "1234567.00");
        String expected =
                "[{\"id\":1,\"planType\":\"basic\",\"balance\":1235595.81,\"openedDate\":\"2024-01-01\",\"lastInterestAppliedDate\":\"2024-02-15\",\"withdrawals\":[{\"id\":10,\"amount\":100.00,\"date\":\"2024-01-15\"}]},"
                        + "{\"id\":2,\"planType\":\"premium\",\"balance\":1234567.00,\"openedDate\":\"2024-01-01\",\"lastInterestAppliedDate\":null,\"withdrawals\":[]}]";

        ResponseEntity<String> response = exchange(HttpMethod.POST, UPDATE + "?asOfDate=2024-02-15");

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody()).isEqualTo(expected);
        assertThat(exchange(HttpMethod.GET, LIST).getBody()).isEqualTo(expected);
    }

    @Test
    void chainedPostsCarryTheExactBalanceAndShowCents() {
        deposit(1, "basic", "2024-01-01", null, "17.93");

        String eighth = null;
        for (int run = 0; run < 8; run++) {
            eighth = exchange(HttpMethod.POST, UPDATE + "?asOfDate=2024-02-01").getBody();
        }

        assertThat(eighth).isEqualTo(
                "[{\"id\":1,\"planType\":\"basic\",\"balance\":18.02,\"openedDate\":\"2024-01-01\",\"lastInterestAppliedDate\":\"2024-02-01\",\"withdrawals\":[]}]");
        assertThat(jdbc.queryForObject("SELECT \"balance\"::text FROM \"timeDeposits\" WHERE \"id\" = 1",
                String.class)).isEqualTo("18.02000000000001");
    }

    @Test
    void postWithoutAsOfDateUsesTodayFromClock() {
        deposit(1, "student", "2024-07-01", null, "1000.00");
        deposit(2, "basic", "2025-06-01", null, "1000.00");

        ResponseEntity<String> response = exchange(HttpMethod.POST, UPDATE);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody()).isEqualTo(
                "[{\"id\":1,\"planType\":\"student\",\"balance\":1002.50,\"openedDate\":\"2024-07-01\",\"lastInterestAppliedDate\":\"2025-06-30\",\"withdrawals\":[]},"
                        + "{\"id\":2,\"planType\":\"basic\",\"balance\":1000.00,\"openedDate\":\"2025-06-01\",\"lastInterestAppliedDate\":null,\"withdrawals\":[]}]");
    }

    @Test
    void todayForAPostWithoutDateComesFromAUtcClock() {
        assertThat(applicationClock.getZone()).isEqualTo(ZoneId.of("UTC"));
    }

    @Test
    void postWithMalformedAsOfDateReturns400ProblemDetail() {
        ResponseEntity<String> response = exchange(HttpMethod.POST, UPDATE + "?asOfDate=2024-13-01");

        assertThat(response.getStatusCode().value()).isEqualTo(400);
        assertThat(response.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)).isTrue();
    }


    @Test
    void swaggerUiServesTheStaticContract() {
        assertThat(exchange(HttpMethod.GET, "/swagger-ui/index.html").getStatusCode().value()).isEqualTo(200);

        ResponseEntity<String> config = exchange(HttpMethod.GET, "/v3/api-docs/swagger-config");

        assertThat(config.getStatusCode().value()).isEqualTo(200);
        assertThat((String) JsonPath.read(config.getBody(), "$.url")).isEqualTo("/openapi/time-deposits.yaml");
        ResponseEntity<String> contract = exchange(HttpMethod.GET, "/openapi/time-deposits.yaml");
        assertThat(contract.getStatusCode().value()).isEqualTo(200);
        assertThat(contract.getBody()).contains("operationId: getAllTimeDeposits", "operationId: updateAllBalances");
    }
}
