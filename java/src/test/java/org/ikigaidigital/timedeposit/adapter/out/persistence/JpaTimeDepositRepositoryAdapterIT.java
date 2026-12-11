package org.ikigaidigital.timedeposit.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.ikigaidigital.timedeposit.testsupport.TestDeposits.aDeposit;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.List;
import javax.sql.DataSource;
import org.ikigaidigital.timedeposit.TestcontainersConfiguration;
import org.ikigaidigital.timedeposit.domain.model.Deposit;
import org.ikigaidigital.timedeposit.domain.model.Withdrawal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@DataJpaTest(properties = "spring.liquibase.contexts=test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, JpaTimeDepositRepositoryAdapter.class})
class JpaTimeDepositRepositoryAdapterIT {

    @Autowired
    JpaTimeDepositRepositoryAdapter adapter;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    TestEntityManager entityManager;
    @Autowired
    DataSource dataSource;
    @Autowired
    PlatformTransactionManager txManager;
    @Autowired
    Environment environment;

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

    private static Withdrawal w(int id, String amount, String date) {
        return new Withdrawal(id, new BigDecimal(amount), LocalDate.parse(date));
    }

    private void orderFixture() {
        deposit(3, "gold", "2024-01-01", null, "300.00");
        deposit(1, "basic", "2024-01-01", null, "100.00");
        deposit(2, "student", "2024-01-01", null, "200.00");
        withdrawal(21, 1, "50.00", "2024-03-01");
        withdrawal(22, 1, "10.00", "2024-02-01");
        withdrawal(20, 1, "30.00", "2024-02-01");
        withdrawal(23, 3, "5.00", "2023-12-01");
    }

    private static List<Deposit> orderFixtureExpected() {
        return List.of(
                aDeposit().id(1).planType("basic").balance(new BigDecimal("100.00"))
                .openedDate(LocalDate.parse("2024-01-01"))
                .withdrawals(List.of(w(20, "30.00", "2024-02-01"), w(22, "10.00", "2024-02-01"),
                        w(21, "50.00", "2024-03-01")))
                .build(),
                aDeposit().id(2).planType("student").balance(new BigDecimal("200.00"))
                .openedDate(LocalDate.parse("2024-01-01"))
                .build(),
                aDeposit().id(3).planType("gold").balance(new BigDecimal("300.00"))
                .openedDate(LocalDate.parse("2024-01-01"))
                .withdrawals(List.of(w(23, "5.00", "2023-12-01")))
                .build());
    }

    @Test
    void schemaComesFromLiquibaseAndHibernateValidatesIt() {
        List<String> ids = jdbc.queryForList(
                "SELECT id FROM databasechangelog ORDER BY orderexecuted", String.class);

        assertThat(ids).containsExactly("001-create-time-deposits", "002-create-withdrawals",
                "003-index-withdrawals-time-deposit-id", "004-balance-numeric-without-scale");
        List<String> numericColumns = jdbc.queryForList(
                "SELECT column_name || ':' || coalesce(numeric_precision::text,'-') || ',' "
                        + "|| coalesce(numeric_scale::text,'-') "
                        + "FROM information_schema.columns "
                        + "WHERE table_name IN ('timeDeposits','withdrawals') AND data_type = 'numeric' "
                        + "ORDER BY table_name, column_name", String.class);
        assertThat(numericColumns).containsExactly("balance:-,-", "amount:19,2");
        assertThat(environment.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");
    }

    @Test
    void findAllMapsRowsExactly() {
        deposit(2, "premium", "2023-06-15", "2024-01-31", "1234567.00");
        deposit(1, "basic", "2024-01-01", null, "1000.5");
        withdrawal(10, 1, "100", "2024-01-15");

        assertThat(adapter.findAll()).containsExactly(
                aDeposit().id(1).planType("basic").balance(new BigDecimal("1000.5"))
                .openedDate(LocalDate.parse("2024-01-01"))
                .withdrawals(List.of(w(10, "100.00", "2024-01-15")))
                .build(),
                aDeposit().id(2).planType("premium").balance(new BigDecimal("1234567.00"))
                .openedDate(LocalDate.parse("2023-06-15"))
                .lastInterestAppliedDate(LocalDate.parse("2024-01-31"))
                .build());
    }

    @Test
    void findAllOrdersDepositsByIdAndWithdrawalsByDateThenId() {
        orderFixture();

        assertThat(adapter.findAll()).containsExactlyElementsOf(orderFixtureExpected());
    }

    @Test
    void findAllOnEmptyTablesReturnsEmptyList() {
        assertThat(adapter.findAll()).isEmpty();
    }

    @Test
    void findAllForUpdateReturnsSameContentAndOrderAsFindAll() {
        orderFixture();

        assertThat(adapter.findAllForUpdate()).containsExactlyElementsOf(orderFixtureExpected());
    }

    @Test
    void updateBalancesWritesOnlyBalanceAndLastInterestAppliedDate() {
        deposit(1, "basic", "2024-01-01", null, "1000.00");
        withdrawal(10, 1, "100.00", "2024-01-15");
        deposit(2, "premium", "2024-01-01", "2023-12-01", "2000.00");

        adapter.updateBalances(List.of(aDeposit().id(1).planType("CHANGED").balance(new BigDecimal("1000.83"))
                .openedDate(LocalDate.parse("2020-01-01"))
                .lastInterestAppliedDate(LocalDate.parse("2024-02-01"))
                .build()));
        entityManager.flush();
        entityManager.clear();

        assertThat(adapter.findAll()).containsExactly(
                aDeposit().id(1).planType("basic").balance(new BigDecimal("1000.83"))
                .openedDate(LocalDate.parse("2024-01-01"))
                .lastInterestAppliedDate(LocalDate.parse("2024-02-01"))
                .withdrawals(List.of(w(10, "100.00", "2024-01-15")))
                .build(),
                aDeposit().id(2).planType("premium").balance(new BigDecimal("2000.00"))
                .openedDate(LocalDate.parse("2024-01-01"))
                .lastInterestAppliedDate(LocalDate.parse("2023-12-01"))
                .build());
    }

    @Test
    void updateBalancesStoresTheExactValueAndSkipsValueEqualRows() {
        deposit(1, "basic", "2024-01-01", null, "1000.83");
        deposit(2, "premium", "2024-01-01", "2023-12-01", "2000.00");

        adapter.updateBalances(List.of(
                aDeposit().id(1).planType("basic").balance(new BigDecimal("1001.6600000000001"))
                .openedDate(LocalDate.parse("2024-01-01"))
                .lastInterestAppliedDate(LocalDate.parse("2024-02-01"))
                .build(),
                aDeposit().id(2).planType("premium").balance(new BigDecimal("2000.0"))
                .openedDate(LocalDate.parse("2024-01-01"))
                .lastInterestAppliedDate(LocalDate.parse("2023-12-01"))
                .build()));
        entityManager.flush();
        entityManager.clear();

        assertThat(adapter.findAll()).containsExactly(
                aDeposit().id(1).planType("basic").balance(new BigDecimal("1001.6600000000001"))
                .openedDate(LocalDate.parse("2024-01-01"))
                .lastInterestAppliedDate(LocalDate.parse("2024-02-01"))
                .build(),
                aDeposit().id(2).planType("premium").balance(new BigDecimal("2000.00"))
                .openedDate(LocalDate.parse("2024-01-01"))
                .lastInterestAppliedDate(LocalDate.parse("2023-12-01"))
                .build());
        assertThat(jdbc.queryForList("SELECT \"balance\"::text FROM \"timeDeposits\" ORDER BY \"id\"",
                String.class)).containsExactly("1001.6600000000001", "2000.00");
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void findAllForUpdateLocksDepositRows() {
        deposit(1, "basic", "2024-01-01", null, "1000.00");
        withdrawal(10, 1, "100.00", "2024-01-15");

        new TransactionTemplate(txManager).executeWithoutResult(status -> {
            assertThat(adapter.findAllForUpdate()).hasSize(1);

            assertThatThrownBy(this::selectRowNowaitOnSeparateConnection)
                    .isInstanceOfSatisfying(SQLException.class,
                            e -> assertThat(e.getSQLState()).isEqualTo("55P03"));
        });
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void findAllDoesNotLockRows() {
        deposit(1, "basic", "2024-01-01", null, "1000.00");
        withdrawal(10, 1, "100.00", "2024-01-15");

        new TransactionTemplate(txManager).executeWithoutResult(status -> {
            assertThat(adapter.findAll()).hasSize(1);

            try {
                assertThat(selectRowNowaitOnSeparateConnection()).isEqualTo(1);
            } catch (SQLException e) {
                throw new AssertionError("row unexpectedly locked: " + e.getSQLState(), e);
            }
        });
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void lockingAndWritingRequireCallerTransaction() {
        assertThatThrownBy(() -> adapter.findAllForUpdate())
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThatThrownBy(() -> adapter.updateBalances(List.of()))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    private int selectRowNowaitOnSeparateConnection() throws SQLException {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery(
                     "SELECT \"id\" FROM \"timeDeposits\" WHERE \"id\" = 1 FOR SHARE NOWAIT")) {
            rs.next();
            return rs.getInt(1);
        }
    }
}
