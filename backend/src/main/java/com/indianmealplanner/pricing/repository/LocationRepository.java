package com.indianmealplanner.pricing.repository;

import com.indianmealplanner.pricing.model.Location;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Persistence access for {@link Location} records.
 */
public interface LocationRepository extends JpaRepository<Location, Long> {

    Optional<Location> findByStateIgnoreCaseAndDistrictIgnoreCaseAndMarketIgnoreCase(
            String state, String district, String market);

    @Query("""
            SELECT l FROM Location l
            WHERE LOWER(l.district) = LOWER(:query)
               OR LOWER(l.market) = LOWER(:query)
               OR LOWER(l.state) = LOWER(:query)
            ORDER BY
                CASE
                    WHEN LOWER(l.market) = LOWER(:query) THEN 0
                    WHEN LOWER(l.district) = LOWER(:query) THEN 1
                    ELSE 2
                END,
                l.id ASC
            """)
    List<Location> findBestMatchingLocations(@Param("query") String query);
}

