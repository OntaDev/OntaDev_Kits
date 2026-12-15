package com.ontadev.kits.storage;

import com.ontadev.libs.ioc.annotation.stereotype.Service;
import org.jdbi.v3.core.Handle;
import org.jdbi.v3.core.Jdbi;

import java.sql.SQLException;

@Service
public class ClaimLedger {

    private final Jdbi database;

    public ClaimLedger(Jdbi database) {
        this.database = database;
    }

    public boolean reserve(KitClaim next, Long previous) {
        try {
            return database.withHandle(handle -> write(handle, next, previous));
        } catch (RuntimeException failure) {
            if (isDuplicate(failure)) {
                return false;
            }
            throw failure;
        }
    }

    public Outcome reserveLimited(KitClaim next, Long previous, int limit) {
        String usageId = usageId(next);
        try {
            return database.inTransaction(handle -> {
                if (!write(handle, next, previous)) {
                    return Outcome.CONFLICT;
                }

                int incremented = handle.createUpdate("UPDATE kits_claims SET claimed_at = claimed_at + 1"
                                + " WHERE claim_key = ? AND claimed_at < ?")
                        .bind(0, usageId)
                        .bind(1, limit)
                        .execute();
                if (incremented == 1) {
                    return Outcome.RESERVED;
                }
                boolean existed = handle.createQuery("SELECT claimed_at FROM kits_claims WHERE claim_key = ?")
                        .bind(0, usageId)
                        .mapTo(Long.class)
                        .findOne()
                        .isPresent();
                if (existed) {
                    throw new LimitReached();
                }
                KitClaim counter = new KitClaim(next.getScope(), next.getPlayerUuid(),
                        counterKitId(next.getKitId()), 1);
                write(handle, counter, null);
                return Outcome.RESERVED;
            });
        } catch (LimitReached failure) {
            return Outcome.LIMIT;
        } catch (RuntimeException failure) {
            if (isDuplicate(failure)) {
                return Outcome.CONFLICT;
            }
            throw failure;
        }
    }

    public boolean release(KitClaim reservation, Long previous) {
        return release(reservation, previous, false);
    }

    public boolean release(KitClaim reservation, Long previous, boolean limited) {
        return database.inTransaction(handle -> {
            boolean released;
            if (previous == null) {
                released = handle.createUpdate("DELETE FROM kits_claims WHERE claim_key = ? AND claimed_at = ?")
                        .bind(0, reservation.getKey())
                        .bind(1, reservation.getClaimedAt())
                        .execute() == 1;
            } else {
                KitClaim restored = new KitClaim(reservation.getScope(), reservation.getPlayerUuid(),
                        reservation.getKitId(), previous);
                released = write(handle, restored, reservation.getClaimedAt());
            }
            if (released && limited) {
                handle.createUpdate("UPDATE kits_claims SET claimed_at = claimed_at - 1 WHERE claim_key = ? AND claimed_at > 0")
                        .bind(0, usageId(reservation))
                        .execute();
            }
            return released;
        });
    }

    public static String counterKitId(String kitId) {
        return "@uses:" + kitId;
    }

    private static String usageId(KitClaim claim) {
        return KitClaim.keyOf(claim.getScope(), claim.getPlayerUuid(), counterKitId(claim.getKitId()));
    }

    private static boolean write(Handle handle, KitClaim next, Long previous) {
        if (previous != null) {
            return handle.createUpdate("UPDATE kits_claims SET claimed_at = ? WHERE claim_key = ? AND claimed_at = ?")
                    .bind(0, next.getClaimedAt())
                    .bind(1, next.getKey())
                    .bind(2, previous)
                    .execute() == 1;
        }

        return handle.createUpdate("INSERT INTO kits_claims (claim_key, scope, player_uuid, kit_id, claimed_at) VALUES (?, ?, ?, ?, ?)")
                .bind(0, next.getKey())
                .bind(1, next.getScope())
                .bind(2, next.getPlayerUuid())
                .bind(3, next.getKitId())
                .bind(4, next.getClaimedAt())
                .execute() == 1;
    }

    public enum Outcome {
        RESERVED,
        CONFLICT,
        LIMIT
    }

    private static final class LimitReached extends RuntimeException {
    }

    private static boolean isDuplicate(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException) {
                SQLException sql = (SQLException) cause;
                if ("23505".equals(sql.getSQLState()) || ("23000".equals(sql.getSQLState()) && sql.getErrorCode() == 1062)) {
                    return true;
                }
            }
        }
        return false;
    }
}
