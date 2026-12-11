--liquibase formatted sql

--changeset time-deposit:004-balance-numeric-without-scale
ALTER TABLE "timeDeposits" ALTER COLUMN "balance" TYPE NUMERIC;
--rollback ALTER TABLE "timeDeposits" ALTER COLUMN "balance" TYPE NUMERIC(19,2);
