

package com.surgedynamic.surgedynamic_backend.repository;
import java.util.List;
import com.surgedynamic.surgedynamic_backend.model.PriceLockQuote;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.Optional;

public interface PriceLockQuoteRepository extends JpaRepository<PriceLockQuote, Long> {
    Optional<PriceLockQuote> findByQuoteId(String quoteId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE PriceLockQuote q SET q.status = 'REDEEMED', q.redeemedAt = :now " +
           "WHERE q.quoteId = :quoteId AND q.tenantOrg = :tenantOrg " +
           "AND q.status = 'ACTIVE' AND q.expiresAt > :now")
    int atomicRedeem(@Param("quoteId") String quoteId,
                     @Param("tenantOrg") String tenantOrg,
                     @Param("now") Instant now);

                     @Modifying(clearAutomatically = true, flushAutomatically = true)
                     @Query("UPDATE PriceLockQuote q SET q.status = 'CANCELLED' " +
                   "WHERE q.quoteId = :quoteId AND q.tenantOrg = :tenantOrg " +
                   "AND q.status = 'ACTIVE' AND q.expiresAt > :now")
                    int atomicCancel(@Param("quoteId") String quoteId,
                     @Param("tenantOrg") String tenantOrg,
                     @Param("now") Instant now);
                     List<PriceLockQuote> findTop30ByTenantOrgOrderByCreatedAtDesc(String tenantOrg);
                     List<PriceLockQuote> findTop30ByTenantOrgAndStatusOrderByCreatedAtDesc(String tenantOrg, String status);


}
