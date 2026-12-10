package org.ikigaidigital.timedeposit.config;

import java.time.Clock;
import java.time.ZoneId;
import org.ikigaidigital.TimeDepositCalculator;
import org.ikigaidigital.timedeposit.application.port.in.UpdateAllBalancesUseCase;
import org.ikigaidigital.timedeposit.application.port.out.TimeDepositRepository;
import org.ikigaidigital.timedeposit.application.service.TimeDepositService;
import org.ikigaidigital.timedeposit.domain.interest.InterestCalculator;
import org.ikigaidigital.timedeposit.domain.interest.LegacyInterestCalculator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration(proxyBeanMethods = false)
public class BeanConfig {

    @Bean
    Clock clock(@Value("${app.time-zone:UTC}") String zone) {
        return Clock.system(ZoneId.of(zone));
    }

    @Bean
    InterestCalculator interestCalculator() {
        return new LegacyInterestCalculator(new TimeDepositCalculator());
    }

    @Bean
    TimeDepositService timeDepositService(TimeDepositRepository repository, InterestCalculator calculator) {
        return new TimeDepositService(repository, calculator);
    }

    @Bean
    @Primary
    UpdateAllBalancesUseCase updateAllBalancesUseCase(TimeDepositService service, PlatformTransactionManager tm) {
        return new TransactionalUpdateAllBalances(service, new TransactionTemplate(tm));
    }
}
