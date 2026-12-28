# Interview notes

## Spring in a few lines

**Beans.** A bean is an object that Spring creates and keeps for you. Classes marked `@Service`, `@Repository` or `@RestController` become beans, and Spring passes them to each other through constructors. Express has no equivalent; you would `require` a module and wire it up by hand.

**Transactions.** `@Transactional` wraps a method in a database transaction: commit if it returns, roll back if it throws a runtime exception. It works through a proxy around the bean, so it only applies to calls coming from another bean, not to `this.method()`. A transactional method called from another one joins the transaction that is already open.

**JPA vs JDBC.** JPA (Hibernate) tracks loaded objects and decides when to write SQL. Spring Data JDBC has no tracking: `save` runs SQL right away and what you load is a plain object.

## Decisions

**Maven over Gradle.** The build is standard, so Maven's fixed structure is enough and there is no build script to maintain. Gradle is faster on large multi-module projects, which this is not.

**Spring Data JDBC over JPA.** In a ledger I want to know exactly which SQL runs and when. An entry and its lines are saved together and never edited, which fits JDBC's model and lets me use records. JPA would give me lazy loading and dirty checking, and I need neither. The cost is writing a few queries by hand.

**Money as a `long` of cents.** `double` cannot represent 0.10 exactly, so sums drift. `BigDecimal` is correct but needs a scale and rounding rules everywhere. I would need it for interest or currency conversion.

**Entries as lines, not "from" and "to".** The API takes debit and credit lines, so one entry can split a payment into merchant and fee. A from/to pair is easier to read but cannot do that, and "from" is confusing for asset accounts, where a debit is an increase.

**Balanced entries enforced twice.** Java checks first to give a clear error. A PostgreSQL constraint trigger checks again at commit, so a script or a bug cannot get around it. It has to be deferred because an entry is unbalanced until its last line is inserted. A plain CHECK constraint cannot look at other rows.

**Append-only by trigger.** UPDATE, DELETE and TRUNCATE on entries raise an error. Revoking permissions would also work, but the app owns the tables here. A table owner can still disable a trigger, so in production the app should also use a role that does not own them.

**Currency stored on the lines too.** Composite foreign keys tie each line's currency to both its account and its entry. It repeats a column, but the database then rejects mixed currencies without another trigger.

**Cached balances.** Adding up all lines on every read gets slower as history grows. `account_balances` is updated in the same transaction as the lines, and reconciliation compares it to the real sum. The cost is one more thing that can be wrong, which is why it is checked.

**Row locks in a fixed order.** Each transfer runs `SELECT ... FOR UPDATE` on its balance rows, sorted by account id, before checking funds. The second transfer waits and then sees the new balance. Sorting means two transfers can never wait on each other in a circle.

- SERIALIZABLE would also be correct and needs no explicit locks, but transactions fail under contention and the app must retry them. On one busy wallet that is a lot of wasted work.
- Optimistic locking with a version column is good when conflicts are rare. With 50 threads on one wallet most would fail and retry.
- The downside of my choice is that a very busy account, such as one shared fee account, becomes a queue. The usual fix is to split it into several sub-accounts.

**Idempotency key saved in the same transaction.** The key, the entry and the stored response commit together. If the key were saved separately, a crash in between could lose the payment or allow it twice. Two simultaneous requests are handled by the primary key: the second insert waits for the first to commit. Failed requests are rolled back with their key, so a customer can top up and retry.

**Holds are not ledger entries.** An authorization moves no money, so it only raises `held_cents`, and available is balance minus held. The capture posts the entry. Some ledgers post holds to a separate pending account, which gives more history but doubles the entries.

**Reconciliation reads one snapshot.** It runs at REPEATABLE READ so all checks see the same moment even while transfers continue. At READ COMMITTED a transfer landing between two queries could look like a mismatch.

**Paging by id instead of page number.** New entries appear at the top, so with page numbers rows would shift between requests. Passing the last seen id avoids that and stays fast on long histories.

## Ten questions

**1. Why are debits and credits not just minus and plus?**
It depends on the account. A debit increases assets and expenses, and a credit increases liabilities, revenue and equity. A customer wallet is a liability, so a deposit credits it.

**2. Two requests spend the last $10 at the same moment. What happens?**
Both try to lock the wallet's balance row. One gets it, spends the money and commits. The other then reads a balance of zero and gets a 422.

**3. How do you prevent deadlocks?**
Every transfer locks its accounts in id order, so there is no circular wait. A test runs 50 transfers in opposite directions between two wallets.

**4. The client times out and retries. How do you avoid paying twice?**
It sends the same `Idempotency-Key`. The key is a primary key saved with the transfer, so the retry finds it and gets the stored response.

**5. Why return 409 for the same key with a different body?**
It is almost certainly a client bug. Returning the old result would hide it, and running the new request would break the promise that a key runs once. I compare a SHA-256 hash of the request.

**6. What if the server crashes halfway through a transfer?**
PostgreSQL rolls back everything: key, entry, lines and balances. The client retries with the same key and it runs as new. If the crash was after the commit, the retry gets the stored response.

**7. How do you fix a wrong transfer?**
Post a reversal with the sides swapped, linked by `reverses_id`. That column is unique, so an entry can be reversed only once. The original stays for the audit trail.

**8. Why test against real PostgreSQL instead of H2?**
The important parts are PostgreSQL behaviour: `FOR UPDATE`, `ON CONFLICT`, deferred triggers. H2 could pass while the real database fails.

**9. What does reconciliation check if the triggers already protect the data?**
Triggers do not cover the cached balances or held amounts, and someone with admin rights can turn them off. It is a second, independent check that would show a bug the first layer missed.

**10. What would you change for production?**
Add authentication and tie idempotency keys to a client. Expire old keys and stale holds. Run the nightly job on one instance only, use a restricted database role, and split very busy accounts.
