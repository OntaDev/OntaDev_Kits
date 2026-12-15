package com.ontadev.kits.storage;

import org.jdbi.v3.core.Jdbi;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;

class ClaimLedgerTest {

    private Jdbi db;
    private ClaimLedger first;
    private ClaimLedger second;
    private UUID player;

    @BeforeEach
    void prepareDatabase() {
        String url = "jdbc:h2:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1";
        db = Jdbi.create(url);
        first = new ClaimLedger(db);
        second = new ClaimLedger(Jdbi.create(url));
        player = UUID.randomUUID();
        db.useHandle(handle -> handle.execute("CREATE TABLE kits_claims (claim_key VARCHAR(200) PRIMARY KEY,"
                + " scope VARCHAR(100), player_uuid UUID, kit_id VARCHAR(64), claimed_at BIGINT)"));
    }

    @Test
    void twoConnectionsCannotBothReserveFirstClaim() throws Exception {
        KitClaim left = row(100);
        KitClaim right = row(101);

        assertOneWinner(() -> first.reserve(left, null), () -> second.reserve(right, null));
        assertEquals(1, count());
    }

    @Test
    void twoConnectionsCannotBothReplaceTheSameCooldown() throws Exception {
        assertTrue(first.reserve(row(100), null));

        assertOneWinner(() -> first.reserve(row(200), 100L), () -> second.reserve(row(201), 100L));
        assertEquals(1, count());
    }

    @Test
    void releaseOnlyAffectsTheMatchingReservation() {
        assertTrue(first.reserve(row(100), null));
        assertTrue(second.reserve(row(200), 100L));

        assertFalse(first.release(row(100), null));
        assertTrue(second.release(row(200), 100L));
        assertEquals(1, count());
        assertTrue(first.release(row(100), null));
        assertEquals(0, count());
    }

    @Test
    void reachingLimitLeavesThePreviousClaimUnmodified() throws Exception {
        assertEquals(ClaimLedger.Outcome.RESERVED, first.reserveLimited(row(100), null, 2));

        assertOneWinner(() -> first.reserveLimited(row(200), 100L, 2) == ClaimLedger.Outcome.RESERVED,
                () -> second.reserveLimited(row(200), 100L, 2) == ClaimLedger.Outcome.RESERVED);
        assertEquals(ClaimLedger.Outcome.LIMIT, first.reserveLimited(row(300), 200L, 2));
        assertTrue(second.release(row(200), 100L, true));
        assertEquals(ClaimLedger.Outcome.RESERVED, first.reserveLimited(row(400), 100L, 2));
    }

    private KitClaim row(long milliseconds) {
        return new KitClaim("global", player, "starter", milliseconds);
    }

    private int count() {
        return db.withHandle(handle -> handle.createQuery("SELECT COUNT(*) FROM kits_claims").mapTo(Integer.class).one());
    }

    private void assertOneWinner(BooleanSupplier left, BooleanSupplier right) throws Exception {
        ExecutorService threads = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<Boolean> a = threads.submit(() -> {
                start.await();
                return left.getAsBoolean();
            });
            Future<Boolean> b = threads.submit(() -> {
                start.await();
                return right.getAsBoolean();
            });

            start.countDown();
            assertNotEquals(a.get(5, TimeUnit.SECONDS), b.get(5, TimeUnit.SECONDS));
        } finally {
            threads.shutdownNow();
        }
    }
}
