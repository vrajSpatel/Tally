package com.vrajpatel.tally.account;

public enum AccountType {
    ASSET(Direction.DEBIT),
    EXPENSE(Direction.DEBIT),
    LIABILITY(Direction.CREDIT),
    REVENUE(Direction.CREDIT),
    EQUITY(Direction.CREDIT);

    private final Direction increasesOn;

    AccountType(Direction increasesOn) {
        this.increasesOn = increasesOn;
    }

    /** How much a line changes the balance of an account of this type. */
    public long balanceChange(Direction direction, long amountCents) {
        return direction == increasesOn ? amountCents : -amountCents;
    }
}
