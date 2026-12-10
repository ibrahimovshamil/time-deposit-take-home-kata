--liquibase formatted sql

--changeset time-deposit:100-seed-time-deposits context:seed
INSERT INTO "timeDeposits" ("id", "planType", "openedDate", "lastInterestAppliedDate", "balance") VALUES
    (1, 'basic',   DATE '2024-01-01', NULL,              1234567.00),
    (2, 'student', DATE '2024-01-01', NULL,              1234567.00),
    (3, 'premium', DATE '2023-06-15', DATE '2024-01-15', 1234567.00),
    (4, 'student', DATE '2022-06-01', NULL,              5000.00),
    (5, 'basic',   DATE '2024-02-01', NULL,              1000.00),
    (6, 'gold',    DATE '2023-01-01', NULL,              1000.00);
INSERT INTO "withdrawals" ("id", "timeDepositId", "amount", "date") VALUES
    (1, 1, 100.00,  DATE '2024-01-15'),
    (2, 1, 250.50,  DATE '2024-02-01'),
    (3, 2, 1000.00, DATE '2024-01-20'),
    (4, 6, 50.00,   DATE '2023-06-01');
ALTER TABLE "timeDeposits" ALTER COLUMN "id" RESTART WITH 7;
ALTER TABLE "withdrawals" ALTER COLUMN "id" RESTART WITH 5;
--rollback DELETE FROM "withdrawals" WHERE "id" IN (1, 2, 3, 4);
--rollback DELETE FROM "timeDeposits" WHERE "id" IN (1, 2, 3, 4, 5, 6);
