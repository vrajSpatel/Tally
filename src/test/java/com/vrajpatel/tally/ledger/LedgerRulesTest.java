package com.vrajpatel.tally.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.vrajpatel.tally.account.AccountType;
import com.vrajpatel.tally.account.Balance;
import com.vrajpatel.tally.account.Currency;
import com.vrajpatel.tally.account.Direction;
import com.vrajpatel.tally.error.LedgerException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class LedgerRulesTest {

    @ParameterizedTest
    @CsvSource({
        "ASSET, DEBIT, 100",
        "ASSET, CREDIT, -100",
        "EXPENSE, DEBIT, 100",
        "LIABILITY, CREDIT, 100",
        "LIABILITY, DEBIT, -100",
        "REVENUE, CREDIT, 100",
        "EQUITY, CREDIT, 100"
    })
    void accountTypeDecidesWhichSideIncreasesTheBalance(
            AccountType type, Direction direction, long expected) {
        assertThat(type.balanceChange(direction, 100)).isEqualTo(expected);
    }

    @Test
    void acceptsSeveralLinesThatAddUp() {
        List<Line> lines =
                List.of(
                        new Line(1L, Direction.DEBIT, 1050),
                        new Line(2L, Direction.CREDIT, 1000),
                        new Line(3L, Direction.CREDIT, 50));

        assertThatCode(() -> LedgerService.requireBalanced(lines)).doesNotThrowAnyException();
    }

    @Test
    void rejectsAnEntryThatIsOneCentOff() {
        List<Line> lines =
                List.of(new Line(1L, Direction.DEBIT, 1000), new Line(2L, Direction.CREDIT, 999));

        assertThatThrownBy(() -> LedgerService.requireBalanced(lines))
                .isInstanceOf(LedgerException.class)
                .hasMessage("Debits (1000) must equal credits (999)");
    }

    @Test
    void netsLinesOnTheSameAccount() {
        List<Line> lines =
                List.of(
                        new Line(1L, Direction.DEBIT, 700),
                        new Line(1L, Direction.CREDIT, 200),
                        new Line(2L, Direction.CREDIT, 500));

        assertThat(LedgerService.balanceChanges(lines, Map.of(1L, wallet(0, 0), 2L, wallet(0, 0))))
                .isEqualTo(Map.of(1L, -500L, 2L, 500L));
    }

    @Test
    void walletCanSpendExactlyWhatIsAvailable() {
        assertThatCode(() -> LedgerService.requireFunds(wallet(1000, 300), -700))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> LedgerService.requireFunds(wallet(1000, 300), -701))
                .hasMessageContaining("700 cents available");
    }

    @Test
    void onlyWalletsAreStoppedAtZero() {
        Balance bank = new Balance(1, AccountType.ASSET, Currency.CAD, false, 0, 0);

        assertThatCode(() -> LedgerService.requireFunds(bank, -500)).doesNotThrowAnyException();
    }

    private static Balance wallet(long balance, long held) {
        return new Balance(1, AccountType.LIABILITY, Currency.CAD, true, balance, held);
    }
}
