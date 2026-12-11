package org.ikigaidigital.timedeposit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

// No spring.liquibase.contexts override: exercises the real default from application.yml.
@SpringBootTest(webEnvironment = RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class SeedDataIT {

    @Autowired
    TestRestTemplate rest;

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
}
